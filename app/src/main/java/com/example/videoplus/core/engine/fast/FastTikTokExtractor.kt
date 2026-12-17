package com.example.videoplus.core.engine.fast

import android.util.Log
import com.example.videoplus.core.engine.DownloadProgress
import com.example.videoplus.core.engine.DownloadStage
import com.example.videoplus.core.engine.EngineDownloadResult
import com.example.videoplus.core.engine.PlatformDetector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Ruta rápida nativa 100% en dispositivo para videos de TikTok sin marca de agua:
 * resuelve redirecciones cortas (`vm.tiktok.com` / `vt.tiktok.com`), lee los metadatos públicos
 * embebidos del documento oficial de TikTok y descarga el stream MP4 directo con `OkHttp`.
 */
class FastTikTokExtractor(
    private val downloader: NativeStreamDownloader
) {

    private class InMemoryCookieJar : CookieJar {
        private val store = mutableListOf<Cookie>()

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            cookies.forEach { cookie ->
                store.removeAll { it.name == cookie.name && it.domain == cookie.domain }
                store.add(cookie)
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            return store.filter { it.matches(url) }
        }

        fun cookieHeader(): String? {
            if (store.isEmpty()) return null
            return store.joinToString("; ") { "${it.name}=${it.value}" }
                .takeIf { it.isNotBlank() }
        }
    }

    suspend fun downloadVideo(
        url: String,
        fallbackTitle: String?,
        fallbackThumbnail: String?,
        outputDir: File,
        processId: String,
        onProgress: (DownloadProgress) -> Unit
    ): EngineDownloadResult? = withContext(Dispatchers.IO) {
        val cookieJar = InMemoryCookieJar()
        val sessionClient = downloader.okHttpClient.newBuilder()
            .cookieJar(cookieJar)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        return@withContext try {
            if (!outputDir.exists()) outputDir.mkdirs()

            val pageReq = Request.Builder()
                .url(url)
                .get()
                .header("User-Agent", MOBILE_USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
                .build()

            var resolvedUrl = url
            var html = ""
            sessionClient.newCall(pageReq).execute().use { res ->
                resolvedUrl = res.request.url.toString()
                if (!res.isSuccessful) {
                    Log.w(TAG, "TikTok HTTP ${res.code} al abrir $resolvedUrl")
                    return@withContext null
                }
                html = res.body.string()
            }

            if (html.isBlank()) return@withContext null

            val parsed = parseTikTokJsonPayload(html) ?: run {
                Log.w(TAG, "TikTok sin payload JSON público (posible captcha/verificación); usando yt-dlp")
                return@withContext null
            }

            val videoUrl = parsed.playUrl ?: return@withContext null
            val finalTitle = parsed.title
                ?.takeIf { it.isNotBlank() }
                ?: fallbackTitle?.takeIf { it.isNotBlank() }
                ?: "TikTok ${System.currentTimeMillis()}"
            val finalThumb = parsed.thumbnailUrl ?: fallbackThumbnail

            val safeName = finalTitle
                .replace(Regex("""[\\/:*?"<>|]"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
                .take(80)
                .ifEmpty { "tiktok_${System.currentTimeMillis()}" }

            val targetFile = File(outputDir, "$safeName.mp4")
            val headers = buildMap {
                put("User-Agent", MOBILE_USER_AGENT)
                put("Referer", "https://www.tiktok.com/")
                cookieJar.cookieHeader()?.let { put("Cookie", it) }
            }

            val sizeBytes = downloader.downloadToFile(
                url = videoUrl,
                outputFile = targetFile,
                processId = processId,
                headers = headers
            ) { read, total, speedBps ->
                val percent = if (total > 0L) {
                    ((read.toDouble() / total.toDouble()) * 99.0).toFloat().coerceIn(0f, 99f)
                } else {
                    0f
                }
                val eta = if (total > read && speedBps > 0L) (total - read) / speedBps else -1L
                onProgress(
                    DownloadProgress(
                        stage = DownloadStage.DOWNLOADING,
                        progressPercent = percent,
                        speedText = formatSpeed(speedBps),
                        etaText = PlatformDetector.formatEta(eta),
                        statusDetail = "TikTok directo sin marca de agua",
                        engineLabel = "Motor rápido"
                    )
                )
            }

            if (!looksLikeMp4File(targetFile)) {
                Log.w(TAG, "El archivo descargado de TikTok CDN no parece un MP4 válido; usando yt-dlp")
                runCatching { targetFile.delete() }
                return@withContext null
            }

            EngineDownloadResult.Success(
                file = targetFile,
                mimeType = "video/mp4",
                fileSizeBytes = sizeBytes,
                fullLog = "[FastTikTokExtractor] Descarga nativa directa desde $resolvedUrl",
                resolvedTitle = finalTitle,
                resolvedAuthor = parsed.author,
                resolvedThumbnailUrl = finalThumb
            )
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            if (downloader.isCancelled(processId)) {
                EngineDownloadResult.Cancelled
            } else {
                Log.w(TAG, "Ruta rápida TikTok falló (${t.message}); usando respaldo yt-dlp", t)
                null
            }
        }
    }

    private data class ParsedTikTokVideo(
        val title: String?,
        val author: String?,
        val thumbnailUrl: String?,
        val playUrl: String?
    )

    private fun parseTikTokJsonPayload(html: String): ParsedTikTokVideo? {
        val universalJson = UNIVERSAL_DATA_REGEX.find(html)?.groupValues?.getOrNull(1)
        if (!universalJson.isNullOrBlank()) {
            runCatching {
                val root = JSONObject(universalJson)
                val scope = root.optJSONObject("__DEFAULT_SCOPE__")
                val videoDetail = scope?.optJSONObject("webapp.video-detail")
                val itemStruct = videoDetail
                    ?.optJSONObject("itemInfo")
                    ?.optJSONObject("itemStruct")
                if (itemStruct != null) {
                    return extractFromItemStruct(itemStruct)
                }
            }
        }

        val sigiJson = SIGI_STATE_REGEX.find(html)?.groupValues?.getOrNull(1)
        if (!sigiJson.isNullOrBlank()) {
            runCatching {
                val root = JSONObject(sigiJson)
                val itemModule = root.optJSONObject("ItemModule")
                val firstKey = itemModule?.keys()?.asSequence()?.firstOrNull()
                val itemStruct = firstKey?.let { itemModule.optJSONObject(it) }
                if (itemStruct != null) {
                    return extractFromItemStruct(itemStruct)
                }
            }
        }

        return null
    }

    private fun extractFromItemStruct(itemStruct: JSONObject): ParsedTikTokVideo? {
        val videoObj = itemStruct.optJSONObject("video") ?: return null
        val desc = itemStruct.optString("desc").trim().ifEmpty { null }
        val authorObj = itemStruct.optJSONObject("author")
        val author = authorObj?.optString("nickname")?.trim()?.ifEmpty { null }
            ?: authorObj?.optString("uniqueId")?.trim()?.ifEmpty { null }

        val thumb = videoObj.optString("originCover").trim().ifEmpty {
            videoObj.optString("cover").trim().ifEmpty {
                videoObj.optString("dynamicCover").trim().ifEmpty { null }
            }
        }

        // Priorizar streams H.264 sin marca de agua desde bitrateInfo -> playAddr
        var bestPlayUrl: String? = null
        val bitrateArray = videoObj.optJSONArray("bitrateInfo")
        if (bitrateArray != null) {
            var bestScore = -1
            for (i in 0 until bitrateArray.length()) {
                val entry = bitrateArray.optJSONObject(i) ?: continue
                val codecType = entry.optString("CodecType").lowercase(Locale.ROOT)
                val bitrate = entry.optInt("Bitrate", 0)
                val playAddrObj = entry.optJSONObject("PlayAddr") ?: continue
                val urlList = playAddrObj.optJSONArray("UrlList") ?: continue
                val candidateUrl = (0 until urlList.length())
                    .mapNotNull { urlList.optString(it).takeIf { u -> u.startsWith("http") } }
                    .firstOrNull() ?: continue

                val isH264Bonus = if (!codecType.contains("bytevc")) 10_000_000 else 0
                val score = bitrate + isH264Bonus
                if (score > bestScore) {
                    bestScore = score
                    bestPlayUrl = candidateUrl
                }
            }
        }

        if (bestPlayUrl.isNullOrBlank()) {
            val directPlay = videoObj.optString("playAddr").trim()
            if (directPlay.startsWith("http")) {
                bestPlayUrl = directPlay
            }
        }

        if (bestPlayUrl.isNullOrBlank()) return null

        return ParsedTikTokVideo(
            title = desc,
            author = author,
            thumbnailUrl = thumb,
            playUrl = bestPlayUrl
        )
    }

    private fun looksLikeMp4File(file: File): Boolean {
        if (!file.exists() || file.length() < 8_192L) return false
        return runCatching {
            file.inputStream().use { input ->
                val header = ByteArray(16)
                val read = input.read(header)
                read >= 8 &&
                    header[4] == 'f'.code.toByte() &&
                    header[5] == 't'.code.toByte() &&
                    header[6] == 'y'.code.toByte() &&
                    header[7] == 'p'.code.toByte()
            }
        }.getOrDefault(false)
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

    companion object {
        private const val TAG = "FastTikTokExtractor"
        private const val MOBILE_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Redmi Note 12S) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

        private val UNIVERSAL_DATA_REGEX = Regex(
            """<script[^>]+id=["']__UNIVERSAL_DATA_FOR_REHYDRATION__["'][^>]*>(.*?)</script>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        private val SIGI_STATE_REGEX = Regex(
            """<script[^>]+id=["']SIGI_STATE["'][^>]*>(.*?)</script>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
    }
}
