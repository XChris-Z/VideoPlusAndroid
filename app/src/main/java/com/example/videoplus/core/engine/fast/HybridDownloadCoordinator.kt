package com.example.videoplus.core.engine.fast

import android.content.Context
import android.util.Log
import com.example.videoplus.core.cookies.CookieStoreManager
import com.example.videoplus.core.engine.DownloadFormat
import com.example.videoplus.core.engine.DownloadProgress
import com.example.videoplus.core.engine.DownloadQuality
import com.example.videoplus.core.engine.DownloadStage
import com.example.videoplus.core.engine.EngineDownloadResult
import com.example.videoplus.core.engine.EngineUpdateResult
import com.example.videoplus.core.engine.FastMetadataFetcher
import com.example.videoplus.core.engine.MediaItemType
import com.example.videoplus.core.engine.MediaMetadata
import com.example.videoplus.core.engine.MediaPlatform
import com.example.videoplus.core.engine.MultiMediaOutcome
import com.example.videoplus.core.engine.PlatformDetector
import com.example.videoplus.core.engine.SelectableMediaItem
import com.example.videoplus.core.engine.VideoPlusEngine
import kotlinx.coroutines.CancellationException
import java.io.File
import java.util.Locale

/**
 * Coordinador híbrido 100% local de extracción y descarga:
 * - YouTube: intenta SIEMPRE primero `NewPipeExtractor` + `OkHttp` + `MediaMuxer` (incluso con cookies
 *   guardadas); cae a `yt-dlp` únicamente si el stream es privado/restringido o si el usuario elige MP3.
 * - TikTok: intenta primero `FastTikTokExtractor` nativo sin marca de agua, con respaldo `yt-dlp`.
 * - Fotos / Carruseles (X, Instagram, TikTok fotos, URL directa): usa `MultiMediaExtractor` puro en
 *   Kotlin + `OkHttp` sin enviar fotos jamás a `yt-dlp`.
 */
class HybridDownloadCoordinator(context: Context) {

    private val appContext = context.applicationContext
    private val cookieStore = CookieStoreManager.getInstance(appContext)
    private val universalEngine = VideoPlusEngine(appContext)
    private val fastMetadataFetcher = FastMetadataFetcher()
    private val nativeDownloader = NativeStreamDownloader()
    private val fastYouTubeExtractor = FastYouTubeExtractor(appContext, nativeDownloader)
    private val fastTikTokExtractor = FastTikTokExtractor(nativeDownloader)
    private val multiMediaExtractor = MultiMediaExtractor(nativeDownloader, cookieStore)

    suspend fun fetchFastPreview(url: String): Result<MediaMetadata> {
        val platform = PlatformDetector.detectPlatform(url)
        if (platform == MediaPlatform.YOUTUBE && !isPlaylistUrl(url)) {
            val nativePreview = fastYouTubeExtractor.extractPreview(url)
            if (nativePreview.isSuccess) {
                return nativePreview
            }
        }
        return fastMetadataFetcher.fetch(url)
    }

    suspend fun inspectMultiMedia(url: String): MultiMediaOutcome {
        return multiMediaExtractor.extract(url)
    }

    suspend fun downloadSelectableItem(
        item: SelectableMediaItem,
        fallbackTitle: String,
        quality: DownloadQuality,
        outputDir: File,
        processId: String,
        onProgress: (DownloadProgress) -> Unit
    ): EngineDownloadResult {
        nativeDownloader.clearCancellation(processId)
        return try {
            when (item.type) {
                MediaItemType.IMAGE -> multiMediaExtractor.downloadImageItem(
                    item = item,
                    fallbackTitle = fallbackTitle,
                    outputDir = outputDir,
                    processId = processId,
                    onProgress = onProgress
                )

                MediaItemType.VIDEO -> {
                    if (item.isAudioTrack) {
                        val safeName = (item.title ?: fallbackTitle)
                            .replace(Regex("""[\\/:*?"<>|]"""), " ")
                            .replace(Regex("""\s+"""), " ")
                            .trim()
                            .take(72)
                            .ifEmpty { "audio_${item.id}" }
                        val audioExt = quality.audioExt ?: "mp3"
                        val meta = MediaMetadata(
                            sourceUrl = item.downloadUrl,
                            title = item.title ?: fallbackTitle,
                            author = item.author ?: item.platform.displayName,
                            thumbnailUrl = item.thumbnailUrl,
                            durationSeconds = 0,
                            durationFormatted = "--:--",
                            platform = item.platform,
                            isWatermarkFree = false
                        )
                        val directAudio = if (audioExt == "mp3" && item.downloadUrl.contains("http")) {
                            runCatching {
                                val file = File(outputDir, "${safeName}_audio.mp3")
                                val size = nativeDownloader.downloadToFile(
                                    url = item.downloadUrl,
                                    outputFile = file,
                                    processId = processId,
                                    headers = buildMap {
                                        item.cookieHeader?.let { put("Cookie", it) }
                                        put("Referer", "https://www.tiktok.com/")
                                    }
                                ) { read, total, speedBps ->
                                    val pct = if (total > 0L) {
                                        ((read.toDouble() / total.toDouble()) * 98.0).toFloat().coerceIn(0f, 98f)
                                    } else 0f
                                    onProgress(
                                        DownloadProgress(
                                            stage = DownloadStage.DOWNLOADING,
                                            progressPercent = pct,
                                            speedText = if (speedBps >= 1024 * 1024) {
                                                String.format(Locale.US, "%.1f MB/s", speedBps / (1024.0 * 1024.0))
                                            } else {
                                                String.format(Locale.US, "%.0f KB/s", (speedBps / 1024.0).coerceAtLeast(1.0))
                                            },
                                            etaText = PlatformDetector.formatEta(
                                                if (total > read && speedBps > 0L) (total - read) / speedBps else -1L
                                            ),
                                            statusDetail = "Audio MP3 directo",
                                            engineLabel = "Motor rápido"
                                        )
                                    )
                                }
                                EngineDownloadResult.Success(
                                    file = file,
                                    mimeType = "audio/mpeg",
                                    fileSizeBytes = size,
                                    fullLog = "[Engine=Nativo | TikTok Slideshow Audio] ${file.name}",
                                    resolvedTitle = item.title ?: fallbackTitle,
                                    resolvedAuthor = item.author,
                                    resolvedThumbnailUrl = item.thumbnailUrl
                                )
                            }.getOrNull()
                        } else {
                            null
                        }
                        return directAudio ?: download(
                            metadata = meta,
                            format = DownloadFormat.AUDIO,
                            quality = quality,
                            outputDir = outputDir,
                            processId = processId,
                            onProgress = onProgress
                        )
                    }

                    val targetUrl = item.downloadUrl
                    val meta = MediaMetadata(
                        sourceUrl = targetUrl,
                        title = item.title ?: fallbackTitle,
                        author = item.author ?: item.platform.displayName,
                        thumbnailUrl = item.thumbnailUrl,
                        durationSeconds = 0,
                        durationFormatted = item.durationLabel ?: "--:--",
                        platform = item.platform,
                        isWatermarkFree = item.platform == MediaPlatform.TIKTOK
                    )
                    val isDirectStreamUrl = targetUrl.contains(".mp4", ignoreCase = true) ||
                        targetUrl.contains("video.twimg.com", ignoreCase = true) ||
                        targetUrl.contains("cdninstagram.com", ignoreCase = true) ||
                        targetUrl.contains("fbcdn.net", ignoreCase = true) ||
                        (!targetUrl.contains("instagram.com/") && !targetUrl.contains("x.com/") &&
                            !targetUrl.contains("twitter.com/") && item.mimeType.startsWith("video/", ignoreCase = true))

                    if (isDirectStreamUrl) {
                        runCatching {
                            val safeName = (item.title ?: fallbackTitle)
                                .replace(Regex("""[\\/:*?"<>|]"""), " ")
                                .replace(Regex("""\s+"""), " ")
                                .trim()
                                .take(72)
                                .ifEmpty { "video_${item.id}" }
                            val file = File(outputDir, "${safeName}_${item.id}.mp4")
                            val headers = buildMap {
                                item.cookieHeader?.let { put("Cookie", it) }
                                when (item.platform) {
                                    MediaPlatform.INSTAGRAM -> put("Referer", "https://www.instagram.com/")
                                    MediaPlatform.X_TWITTER -> put("Referer", "https://x.com/")
                                    MediaPlatform.TIKTOK -> put("Referer", "https://www.tiktok.com/")
                                    else -> Unit
                                }
                            }
                            val size = nativeDownloader.downloadToFile(
                                url = targetUrl,
                                outputFile = file,
                                processId = processId,
                                headers = headers
                            ) { read, total, speedBps ->
                                val pct = if (total > 0L) {
                                    ((read.toDouble() / total.toDouble()) * 98.0).toFloat().coerceIn(0f, 98f)
                                } else 0f
                                onProgress(
                                    DownloadProgress(
                                        stage = DownloadStage.DOWNLOADING,
                                        progressPercent = pct,
                                        speedText = if (speedBps >= 1024 * 1024) {
                                            String.format(Locale.US, "%.1f MB/s", speedBps / (1024.0 * 1024.0))
                                        } else {
                                            String.format(Locale.US, "%.0f KB/s", (speedBps / 1024.0).coerceAtLeast(1.0))
                                        },
                                        etaText = PlatformDetector.formatEta(
                                            if (total > read && speedBps > 0L) (total - read) / speedBps else -1L
                                        ),
                                        statusDetail = "Video directo",
                                        engineLabel = "Motor rápido"
                                    )
                                )
                            }
                            EngineDownloadResult.Success(
                                file = file,
                                mimeType = "video/mp4",
                                fileSizeBytes = size,
                                fullLog = "[Engine=Nativo | MultiMedia] Video descargado directo: ${file.name}",
                                resolvedTitle = item.title ?: fallbackTitle,
                                resolvedAuthor = item.author,
                                resolvedThumbnailUrl = item.thumbnailUrl
                            )
                        }.onFailure { err ->
                            Log.w(TAG, "Descarga directa de video falló (${err.message}); usando respaldo yt-dlp")
                        }.getOrNull()
                    } else {
                        null
                    } ?: download(
                        metadata = meta,
                        format = DownloadFormat.VIDEO,
                        quality = quality,
                        outputDir = outputDir,
                        processId = processId,
                        onProgress = onProgress
                    )
                }
            }
        } catch (_: CancellationException) {
            EngineDownloadResult.Cancelled
        } finally {
            nativeDownloader.clearCancellation(processId)
        }
    }

    suspend fun download(
        metadata: MediaMetadata,
        format: DownloadFormat,
        quality: DownloadQuality,
        outputDir: File,
        processId: String,
        onProgress: (DownloadProgress) -> Unit
    ): EngineDownloadResult {
        nativeDownloader.clearCancellation(processId)

        val hasCookies = cookieStore.getCookieFileIfValid(metadata.platform) != null
        val playlist = isPlaylistUrl(metadata.sourceUrl)

        try {
            if (!playlist) {
                when (metadata.platform) {
                    MediaPlatform.YOUTUBE -> {
                        // Siempre intentar primero NewPipeExtractor para enlaces YouTube (incluso si hay cookies guardadas)
                        val fastResult = fastYouTubeExtractor.download(
                            url = metadata.sourceUrl,
                            format = format,
                            quality = quality,
                            outputDir = outputDir,
                            processId = processId,
                            onProgress = onProgress
                        )
                        if (fastResult != null) {
                            return fastResult
                        }
                        Log.i(
                            TAG,
                            "YouTube usando respaldo yt-dlp (cookies=$hasCookies, format=$format, quality=$quality)"
                        )
                    }

                    MediaPlatform.TIKTOK -> {
                        if (!hasCookies && format == DownloadFormat.VIDEO) {
                            val fastResult = fastTikTokExtractor.downloadVideo(
                                url = metadata.sourceUrl,
                                fallbackTitle = metadata.title.takeUnless {
                                    PlatformDetector.isGenericTitle(it, MediaPlatform.TIKTOK)
                                },
                                fallbackThumbnail = metadata.thumbnailUrl,
                                outputDir = outputDir,
                                processId = processId,
                                onProgress = onProgress
                            )
                            if (fastResult != null) {
                                return fastResult
                            }
                            Log.i(TAG, "TikTok usando respaldo yt-dlp")
                        }
                    }

                    else -> Unit
                }
            } else {
                Log.i(TAG, "[Engine=yt-dlp] Playlist detectada (${metadata.platform})")
            }

            if (nativeDownloader.isCancelled(processId)) {
                return EngineDownloadResult.Cancelled
            }

            cleanTempArtifacts(outputDir)
            onProgress(
                DownloadProgress(
                    stage = DownloadStage.DOWNLOADING,
                    progressPercent = 0f,
                    speedText = "Conectando...",
                    etaText = "--:--",
                    statusDetail = "Conectando con yt-dlp...",
                    engineLabel = "yt-dlp"
                )
            )
            return universalEngine.downloadToCache(
                metadata = metadata,
                format = format,
                quality = quality,
                outputDir = outputDir,
                processId = processId,
                onProgress = onProgress
            )
        } catch (_: CancellationException) {
            return EngineDownloadResult.Cancelled
        } finally {
            nativeDownloader.clearCancellation(processId)
        }
    }

    fun cancelDownload(processId: String): Boolean {
        nativeDownloader.cancel(processId)
        return universalEngine.cancelDownload(processId)
    }

    suspend fun updateEngine(): EngineUpdateResult = universalEngine.updateEngine()

    fun getEngineVersion(): String? = universalEngine.getEngineVersion()

    private fun isPlaylistUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("/playlist?") ||
            (lower.contains("list=") && !lower.contains("v=") && !lower.contains("youtu.be/"))
    }

    private fun cleanTempArtifacts(dir: File) {
        if (!dir.exists()) return
        dir.listFiles()?.forEach { file ->
            if (file.isFile && (file.name.endsWith(".part.mp4") || file.name.endsWith(".part.m4a"))) {
                runCatching { file.delete() }
            }
        }
    }

    companion object {
        private const val TAG = "HybridDownloadCoordinator"
    }
}
