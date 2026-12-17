package com.example.videoplus.core.engine.fast

import android.os.SystemClock
import android.util.Log
import com.example.videoplus.core.engine.DownloadFormat
import com.example.videoplus.core.engine.DownloadProgress
import com.example.videoplus.core.engine.DownloadQuality
import com.example.videoplus.core.engine.DownloadStage
import com.example.videoplus.core.engine.EngineDownloadResult
import com.example.videoplus.core.engine.MediaMetadata
import com.example.videoplus.core.engine.MediaPlatform
import com.example.videoplus.core.engine.PlatformDetector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Extractor nativo ultrarrápido de YouTube basado en `NewPipeExtractor` + `OkHttp`
 * con caché en memoria de `StreamInfo` (TTL 3 min) y multiplexado nativo `MediaMuxer`.
 */
class FastYouTubeExtractor(
    private val downloader: NativeStreamDownloader
) {

    private data class CachedStreamInfo(
        val info: StreamInfo,
        val cachedAtElapsedMs: Long
    )

    private class NewPipeOkHttpDownloader(
        private val client: OkHttpClient
    ) : Downloader() {

        override fun execute(request: Request): Response {
            val method = request.httpMethod()
            val bodyBytes = request.dataToSend()
            val builder = okhttp3.Request.Builder()
                .url(request.url())
                .header("User-Agent", USER_AGENT)

            var contentTypeHeader: String? = null
            request.headers().forEach { (key, values) ->
                if (key.equals("Content-Type", ignoreCase = true)) {
                    contentTypeHeader = values.firstOrNull()
                }
                if (values.size == 1) {
                    builder.header(key, values.first())
                } else {
                    builder.removeHeader(key)
                    values.forEach { value -> builder.addHeader(key, value) }
                }
            }

            val requestBody = when {
                bodyBytes != null -> bodyBytes.toRequestBody(contentTypeHeader?.toMediaTypeOrNull())
                method.equals("POST", ignoreCase = true) || method.equals("PUT", ignoreCase = true) ->
                    ByteArray(0).toRequestBody(contentTypeHeader?.toMediaTypeOrNull())
                else -> null
            }
            builder.method(method, requestBody)

            client.newCall(builder.build()).execute().use { res ->
                if (res.code == 429) {
                    throw ReCaptchaException("reCaptcha Challenge requested", request.url())
                }
                val responseBody = res.body.string()
                return Response(
                    res.code,
                    res.message,
                    res.headers.toMultimap(),
                    responseBody,
                    res.request.url.toString()
                )
            }
        }
    }

    private val streamCache = ConcurrentHashMap<String, CachedStreamInfo>()

    private fun ensureInitialized() {
        if (initialized) return
        synchronized(initLock) {
            if (!initialized) {
                // Timeouts cortos (5-6 s) para extraer metadatos/streams rápido sin colgar el arranque
                val fastExtractorClient = downloader.okHttpClient.newBuilder()
                    .connectTimeout(5, TimeUnit.SECONDS)
                    .readTimeout(6, TimeUnit.SECONDS)
                    .writeTimeout(6, TimeUnit.SECONDS)
                    .callTimeout(10, TimeUnit.SECONDS)
                    .build()
                NewPipe.init(NewPipeOkHttpDownloader(fastExtractorClient))
                initialized = true
            }
        }
    }

    suspend fun extractPreview(url: String): Result<MediaMetadata> = withContext(Dispatchers.IO) {
        runCatching {
            val (info, _) = getOrExtractStreamInfo(url)
            mapToMediaMetadata(url, info)
        }
    }

    /**
     * Intenta descargar por la vía rápida nativa (`NewPipeExtractor` + `OkHttp` + `MediaMuxer`).
     * Devuelve `null` si requiere fallback transparente a `yt-dlp` (MP3, live stream o incompatibilidad).
     */
    suspend fun download(
        url: String,
        format: DownloadFormat,
        quality: DownloadQuality,
        outputDir: File,
        processId: String,
        onProgress: (DownloadProgress) -> Unit
    ): EngineDownloadResult? = withContext(Dispatchers.IO) {
        if (format == DownloadFormat.AUDIO && quality == DownloadQuality.AUDIO_MP3) {
            return@withContext null
        }

        val startMs = SystemClock.elapsedRealtime()
        val log = StringBuilder()
        return@withContext try {
            if (!outputDir.exists()) outputDir.mkdirs()

            val extractStartMs = SystemClock.elapsedRealtime()
            val (info, cacheHit) = getOrExtractStreamInfo(url)
            val extractDurationMs = SystemClock.elapsedRealtime() - extractStartMs

            if (info.streamType == StreamType.LIVE_STREAM ||
                info.streamType == StreamType.AUDIO_LIVE_STREAM
            ) {
                Log.w(TAG, "[Engine=Nativo/YouTube] Stream en vivo -> fallback yt-dlp")
                return@withContext null
            }

            val meta = mapToMediaMetadata(url, info)
            val safeBaseName = sanitizeBaseFileName(meta.title)
            log.appendLine("[Engine=Nativo | Cache=$cacheHit | Extract=${extractDurationMs}ms]")

            when (format) {
                DownloadFormat.AUDIO -> downloadAudioM4a(
                    info = info,
                    meta = meta,
                    safeBaseName = safeBaseName,
                    outputDir = outputDir,
                    processId = processId,
                    startMs = startMs,
                    log = log,
                    onProgress = onProgress
                )

                DownloadFormat.VIDEO -> downloadVideoMp4(
                    info = info,
                    meta = meta,
                    quality = quality,
                    safeBaseName = safeBaseName,
                    outputDir = outputDir,
                    processId = processId,
                    startMs = startMs,
                    log = log,
                    onProgress = onProgress
                )
            }
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            if (downloader.isCancelled(processId)) {
                EngineDownloadResult.Cancelled
            } else {
                invalidateCacheFor(url)
                val failMs = SystemClock.elapsedRealtime() - startMs
                Log.w(
                    TAG,
                    "[Engine=Nativo/YouTube] Falló tras ${failMs}ms (${t.javaClass.simpleName}: ${t.message}); fallback yt-dlp"
                )
                null
            }
        }
    }

    private fun getOrExtractStreamInfo(url: String): Pair<StreamInfo, Boolean> {
        ensureInitialized()
        val key = cacheKeyFor(url)
        val now = SystemClock.elapsedRealtime()
        val cached = streamCache[key]
        if (cached != null && now - cached.cachedAtElapsedMs <= STREAM_CACHE_TTL_MS) {
            Log.d(TAG, "[Engine=Nativo/YouTube] Hit caché StreamInfo (0ms) para $key")
            return cached.info to true
        }

        val info = StreamInfo.getInfo(ServiceList.YouTube, url)
        if (streamCache.size >= MAX_CACHE_ENTRIES) {
            streamCache.entries.removeIf { now - it.value.cachedAtElapsedMs > STREAM_CACHE_TTL_MS }
        }
        streamCache[key] = CachedStreamInfo(info = info, cachedAtElapsedMs = SystemClock.elapsedRealtime())
        return info to false
    }

    private fun invalidateCacheFor(url: String) {
        streamCache.remove(cacheKeyFor(url))
    }

    private fun cacheKeyFor(url: String): String {
        return PlatformDetector.extractYouTubeVideoId(url) ?: url.trim()
    }

    private suspend fun downloadAudioM4a(
        info: StreamInfo,
        meta: MediaMetadata,
        safeBaseName: String,
        outputDir: File,
        processId: String,
        startMs: Long,
        log: StringBuilder,
        onProgress: (DownloadProgress) -> Unit
    ): EngineDownloadResult? {
        val m4aStream = pickBestM4aAudio(info.audioStreams) ?: return null
        val targetFile = File(outputDir, "$safeBaseName.m4a")
        log.appendLine("[NewPipeExtractor] Descargando audio M4A (${m4aStream.averageBitrate} kbps)")

        var firstByteRecorded = false
        val sizeBytes = downloader.downloadToFile(
            url = m4aStream.content,
            outputFile = targetFile,
            processId = processId
        ) { read, total, speedBps ->
            if (!firstByteRecorded && read > 0L) {
                firstByteRecorded = true
                val firstByteMs = SystemClock.elapsedRealtime() - startMs
                Log.i(TAG, "[Engine=Nativo | Audio M4A | FirstByte=${firstByteMs}ms]")
                log.appendLine("[Telemetry] FirstByte=${firstByteMs}ms")
            }
            onProgress(buildProgress(DownloadStage.DOWNLOADING, read, total, speedBps, "M4A directo"))
        }

        return EngineDownloadResult.Success(
            file = targetFile,
            mimeType = "audio/mp4",
            fileSizeBytes = sizeBytes,
            fullLog = log.toString(),
            resolvedTitle = meta.title,
            resolvedAuthor = meta.author,
            resolvedThumbnailUrl = meta.thumbnailUrl
        )
    }

    private suspend fun downloadVideoMp4(
        info: StreamInfo,
        meta: MediaMetadata,
        quality: DownloadQuality,
        safeBaseName: String,
        outputDir: File,
        processId: String,
        startMs: Long,
        log: StringBuilder,
        onProgress: (DownloadProgress) -> Unit
    ): EngineDownloadResult? {
        val maxHeight = quality.maxHeight ?: Int.MAX_VALUE
        val bestVideoOnly = pickBestH264VideoStream(info.videoOnlyStreams, maxHeight)
        val bestAudio = pickBestM4aAudio(info.audioStreams)
        val muxedFallback = pickBestH264VideoStream(info.videoStreams, maxHeight)

        if (bestVideoOnly != null &&
            bestAudio != null &&
            (muxedFallback == null || bestVideoOnly.height > muxedFallback.height)
        ) {
            val videoTemp = File(outputDir, "${safeBaseName}_video.part.mp4")
            val audioTemp = File(outputDir, "${safeBaseName}_audio.part.m4a")
            val finalFile = File(outputDir, "$safeBaseName.mp4")

            log.appendLine("[NewPipeExtractor] Descarga paralela ${bestVideoOnly.height}p + M4A")
            var firstByteRecorded = false
            try {
                downloader.downloadPairParallel(
                    firstUrl = bestVideoOnly.content,
                    firstFile = videoTemp,
                    secondUrl = bestAudio.content,
                    secondFile = audioTemp,
                    processId = processId
                ) { read, total, speedBps ->
                    if (!firstByteRecorded && read > 0L) {
                        firstByteRecorded = true
                        val firstByteMs = SystemClock.elapsedRealtime() - startMs
                        Log.i(TAG, "[Engine=Nativo | Video ${bestVideoOnly.height}p+M4A | FirstByte=${firstByteMs}ms]")
                        log.appendLine("[Telemetry] FirstByte=${firstByteMs}ms")
                    }
                    onProgress(
                        buildProgress(
                            stage = DownloadStage.DOWNLOADING,
                            readBytes = read,
                            totalBytes = total,
                            speedBps = speedBps,
                            detail = "${bestVideoOnly.height}p · Nativo",
                            maxPercent = 94f
                        )
                    )
                }

                onProgress(
                    DownloadProgress(
                        stage = DownloadStage.PROCESSING,
                        progressPercent = 96f,
                        speedText = "MediaMuxer",
                        etaText = "Muxing",
                        statusDetail = "Uniendo video y audio en MP4",
                        engineLabel = "Motor rápido"
                    )
                )

                val muxOk = Mp4MediaMuxer.muxVideoAndAudio(videoTemp, audioTemp, finalFile)
                if (!muxOk) {
                    runCatching { finalFile.delete() }
                    return null
                }

                return EngineDownloadResult.Success(
                    file = finalFile,
                    mimeType = "video/mp4",
                    fileSizeBytes = finalFile.length(),
                    fullLog = log.toString(),
                    resolvedTitle = meta.title,
                    resolvedAuthor = meta.author,
                    resolvedThumbnailUrl = meta.thumbnailUrl
                )
            } finally {
                runCatching { videoTemp.delete() }
                runCatching { audioTemp.delete() }
            }
        }

        if (muxedFallback != null) {
            val finalFile = File(outputDir, "$safeBaseName.mp4")
            log.appendLine("[NewPipeExtractor] Descarga directa progresiva ${muxedFallback.height}p")
            var firstByteRecorded = false
            val sizeBytes = downloader.downloadToFile(
                url = muxedFallback.content,
                outputFile = finalFile,
                processId = processId
            ) { read, total, speedBps ->
                if (!firstByteRecorded && read > 0L) {
                    firstByteRecorded = true
                    val firstByteMs = SystemClock.elapsedRealtime() - startMs
                    Log.i(TAG, "[Engine=Nativo | Video ${muxedFallback.height}p MP4 | FirstByte=${firstByteMs}ms]")
                    log.appendLine("[Telemetry] FirstByte=${firstByteMs}ms")
                }
                onProgress(
                    buildProgress(
                        stage = DownloadStage.DOWNLOADING,
                        readBytes = read,
                        totalBytes = total,
                        speedBps = speedBps,
                        detail = "${muxedFallback.height}p · Directo"
                    )
                )
            }
            return EngineDownloadResult.Success(
                file = finalFile,
                mimeType = "video/mp4",
                fileSizeBytes = sizeBytes,
                fullLog = log.toString(),
                resolvedTitle = meta.title,
                resolvedAuthor = meta.author,
                resolvedThumbnailUrl = meta.thumbnailUrl
            )
        }

        return null
    }

    private fun pickBestH264VideoStream(
        streams: List<VideoStream>,
        maxHeight: Int
    ): VideoStream? {
        return streams
            .asSequence()
            .filter { s ->
                s.isUrl &&
                    s.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP &&
                    s.content.isNotBlank() &&
                    s.height in 1..maxHeight &&
                    s.format == MediaFormat.MPEG_4 &&
                    isMediaMuxerFriendlyVideoCodec(s.codec)
            }
            .sortedWith(compareByDescending<VideoStream> { it.height }.thenByDescending { it.bitrate })
            .firstOrNull()
    }

    private fun isMediaMuxerFriendlyVideoCodec(codec: String?): Boolean {
        if (codec.isNullOrBlank()) return true
        val lower = codec.lowercase(Locale.ROOT)
        return lower.contains("avc") || lower.contains("h264") || lower.contains("mp4v")
    }

    private fun pickBestM4aAudio(streams: List<AudioStream>): AudioStream? {
        return streams
            .asSequence()
            .filter { s ->
                s.isUrl &&
                    s.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP &&
                    s.content.isNotBlank() &&
                    (s.format == MediaFormat.M4A ||
                        s.codec.orEmpty().contains("mp4a", ignoreCase = true))
            }
            .sortedByDescending { maxOf(it.averageBitrate, it.bitrate) }
            .firstOrNull()
    }

    private fun mapToMediaMetadata(sourceUrl: String, info: StreamInfo): MediaMetadata {
        val durationSec = info.duration.toInt().coerceAtLeast(0)
        val videoId = PlatformDetector.extractYouTubeVideoId(sourceUrl)
        val bestThumb = info.thumbnails
            .maxByOrNull { it.width.coerceAtLeast(0) * it.height.coerceAtLeast(0) }
            ?.url
            ?.takeIf { it.isNotBlank() }
            ?: videoId?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }

        val maxHeight = (info.videoOnlyStreams + info.videoStreams)
            .maxOfOrNull { it.height }
            ?.takeIf { it > 0 }

        return MediaMetadata(
            sourceUrl = sourceUrl,
            title = info.name.trim().ifEmpty { "Video de YouTube" },
            author = info.uploaderName.trim().ifEmpty { "YouTube" },
            thumbnailUrl = bestThumb,
            durationSeconds = durationSec,
            durationFormatted = if (durationSec > 0) {
                PlatformDetector.formatDuration(durationSec)
            } else {
                "--:--"
            },
            platform = MediaPlatform.YOUTUBE,
            isWatermarkFree = false,
            resolutionLabel = maxHeight?.let { "${it}p" }
        )
    }

    private fun buildProgress(
        stage: DownloadStage,
        readBytes: Long,
        totalBytes: Long,
        speedBps: Long,
        detail: String,
        maxPercent: Float = 99f
    ): DownloadProgress {
        val percent = if (totalBytes > 0L) {
            ((readBytes.toDouble() / totalBytes.toDouble()) * maxPercent.toDouble())
                .toFloat()
                .coerceIn(0f, maxPercent)
        } else {
            0f
        }
        val etaSec = if (totalBytes > readBytes && speedBps > 0L) {
            (totalBytes - readBytes) / speedBps
        } else {
            -1L
        }
        return DownloadProgress(
            stage = stage,
            progressPercent = percent,
            speedText = formatSpeed(speedBps),
            etaText = PlatformDetector.formatEta(etaSec),
            statusDetail = detail,
            engineLabel = "Motor rápido"
        )
    }

    private fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "Conectando"
        val mbPerSec = bytesPerSec / (1024.0 * 1024.0)
        return if (mbPerSec >= 1.0) {
            String.format(Locale.US, "%.1f MB/s", mbPerSec)
        } else {
            String.format(Locale.US, "%.0f KB/s", bytesPerSec / 1024.0)
        }
    }

    private fun sanitizeBaseFileName(rawTitle: String): String {
        val sanitized = rawTitle
            .replace(Regex("""[\\/:*?"<>|]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(80)
        return sanitized.ifEmpty { "video_${System.currentTimeMillis()}" }
    }

    companion object {
        private const val TAG = "FastYouTubeExtractor"
        private const val STREAM_CACHE_TTL_MS = 180_000L
        private const val MAX_CACHE_ENTRIES = 24
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
        private val initLock = Any()

        @Volatile
        private var initialized = false
    }
}
