package com.example.videoplus.core.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import kotlin.math.min

/**
 * Extractor HTTP ligero en Kotlin para vistas previas instantáneas (<0.5 s en YouTube/TikTok)
 * sin arrancar Python ni `yt-dlp`, evitando competir con la CPU/red de la descarga real.
 */
class FastMetadataFetcher {

    suspend fun fetch(rawUrl: String): Result<MediaMetadata> = withContext(Dispatchers.IO) {
        val url = PlatformDetector.extractUrl(rawUrl)
            ?: return@withContext Result.failure(IllegalArgumentException("URL inválida"))
        val platform = PlatformDetector.detectPlatform(url)

        val metadata = when (platform) {
            MediaPlatform.YOUTUBE -> fetchYouTube(url)
            MediaPlatform.TIKTOK -> fetchTikTok(url)
            MediaPlatform.X_TWITTER -> fetchXTwitter(url) ?: fetchOpenGraph(url, platform)
            MediaPlatform.INSTAGRAM, MediaPlatform.OTHER -> fetchOpenGraph(url, platform)
        }

        if (metadata != null) {
            Result.success(metadata)
        } else {
            Result.failure(IllegalStateException("Sin metadatos ligeros disponibles"))
        }
    }

    private fun fetchYouTube(sourceUrl: String): MediaMetadata? {
        val videoId = PlatformDetector.extractYouTubeVideoId(sourceUrl)
        val fallbackThumb = videoId?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
        val oembedTarget = videoId?.let { "https://www.youtube.com/watch?v=$it" } ?: sourceUrl
        val encoded = URLEncoder.encode(oembedTarget, "UTF-8")
        val oembedUrl = "https://www.youtube.com/oembed?url=$encoded&format=json"

        val body = httpGetText(oembedUrl, maxBytes = 32_768)
        if (!body.isNullOrBlank()) {
            val parsed = runCatching { JSONObject(body) }.getOrNull()
            if (parsed != null) {
                val title = parsed.optString("title").trim()
                val author = parsed.optString("author_name").trim().ifEmpty { "YouTube" }
                val thumb = parsed.optString("thumbnail_url").trim().ifEmpty { fallbackThumb.orEmpty() }
                if (title.isNotEmpty() || thumb.isNotEmpty()) {
                    return MediaMetadata(
                        sourceUrl = sourceUrl,
                        title = title.ifEmpty { "Video de YouTube" },
                        author = author,
                        thumbnailUrl = thumb.ifEmpty { null },
                        durationSeconds = 0,
                        durationFormatted = "--:--",
                        platform = MediaPlatform.YOUTUBE,
                        isWatermarkFree = false
                    )
                }
            }
        }

        return if (fallbackThumb != null) {
            MediaMetadata(
                sourceUrl = sourceUrl,
                title = "Video de YouTube",
                author = "YouTube",
                thumbnailUrl = fallbackThumb,
                durationSeconds = 0,
                durationFormatted = "--:--",
                platform = MediaPlatform.YOUTUBE,
                isWatermarkFree = false
            )
        } else {
            null
        }
    }

    private fun fetchTikTok(sourceUrl: String): MediaMetadata? {
        val encoded = URLEncoder.encode(sourceUrl, "UTF-8")
        val oembedUrl = "https://www.tiktok.com/oembed?url=$encoded"
        val body = httpGetText(oembedUrl, maxBytes = 32_768) ?: return null
        val parsed = runCatching { JSONObject(body) }.getOrNull() ?: return null

        val title = parsed.optString("title").trim()
        val author = parsed.optString("author_name").trim().ifEmpty { "TikTok" }
        val thumb = parsed.optString("thumbnail_url").trim().ifEmpty { null }
        if (title.isEmpty() && thumb == null) return null

        return MediaMetadata(
            sourceUrl = sourceUrl,
            title = title.ifEmpty { "Video de TikTok" },
            author = author,
            thumbnailUrl = thumb,
            durationSeconds = 0,
            durationFormatted = "--:--",
            platform = MediaPlatform.TIKTOK,
            isWatermarkFree = true
        )
    }

    private fun fetchXTwitter(sourceUrl: String): MediaMetadata? {
        val normalizedUrl = sourceUrl
            .replace("://x.com/", "://twitter.com/")
            .replace("://mobile.x.com/", "://twitter.com/")
        val encoded = URLEncoder.encode(normalizedUrl, "UTF-8")
        val oembedUrl = "https://publish.twitter.com/oembed?url=$encoded&omit_script=true"
        val body = httpGetText(oembedUrl, maxBytes = 32_768) ?: return null
        val parsed = runCatching { JSONObject(body) }.getOrNull() ?: return null

        val author = parsed.optString("author_name").trim().ifEmpty { "X / Twitter" }
        val html = parsed.optString("html")
        val tweetText = html
            .substringAfter("<p", missingDelimiterValue = "")
            .substringAfter(">", missingDelimiterValue = "")
            .substringBefore("</p>", missingDelimiterValue = "")
            .replace(Regex("<[^>]+>"), " ")
            .let(::unescapeHtml)
            .replace(Regex("\\s+"), " ")
            .trim()

        if (tweetText.isEmpty() && author == "X / Twitter") return null

        return MediaMetadata(
            sourceUrl = sourceUrl,
            title = tweetText.ifEmpty { "Publicación de $author" },
            author = author,
            thumbnailUrl = null,
            durationSeconds = 0,
            durationFormatted = "--:--",
            platform = MediaPlatform.X_TWITTER,
            isWatermarkFree = false
        )
    }

    private fun fetchOpenGraph(sourceUrl: String, platform: MediaPlatform): MediaMetadata? {
        val html = httpGetText(sourceUrl, maxBytes = 65_536) ?: return null
        val ogTitle = extractMetaContent(html, "og:title")
            ?: extractMetaContent(html, "twitter:title")
        val ogImage = extractMetaContent(html, "og:image")
            ?: extractMetaContent(html, "twitter:image")

        val cleanTitle = ogTitle?.let(::unescapeHtml)?.trim()?.takeIf { it.isNotEmpty() }
        val cleanImage = ogImage?.let(::unescapeHtml)?.trim()?.takeIf { it.startsWith("http") }

        if (cleanTitle == null && cleanImage == null) return null

        return MediaMetadata(
            sourceUrl = sourceUrl,
            title = cleanTitle ?: "${platform.displayName} · Media",
            author = platform.displayName,
            thumbnailUrl = cleanImage,
            durationSeconds = 0,
            durationFormatted = "--:--",
            platform = platform,
            isWatermarkFree = (platform == MediaPlatform.TIKTOK)
        )
    }

    private fun extractMetaContent(html: String, key: String): String? {
        val escaped = Regex.escape(key)
        val patternA = Regex(
            """<meta[^>]+(?:property|name)\s*=\s*["']$escaped["'][^>]+content\s*=\s*["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        )
        val patternB = Regex(
            """<meta[^>]+content\s*=\s*["']([^"']+)["'][^>]+(?:property|name)\s*=\s*["']$escaped["']""",
            RegexOption.IGNORE_CASE
        )
        return patternA.find(html)?.groupValues?.getOrNull(1)
            ?: patternB.find(html)?.groupValues?.getOrNull(1)
    }

    private fun unescapeHtml(raw: String): String {
        return raw
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
    }

    private fun httpGetText(url: String, maxBytes: Int): String? {
        return runCatching {
            val connection = (URI.create(url).toURL().openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = true
                requestMethod = "GET"
                setRequestProperty("User-Agent", STANDARD_USER_AGENT)
                setRequestProperty("Accept", "application/json, text/html;q=0.9, */*;q=0.8")
            }
            try {
                if (connection.responseCode !in 200..299) return@runCatching null
                connection.inputStream.use { stream ->
                    val buffer = ByteArray(4096)
                    val out = java.io.ByteArrayOutputStream()
                    var total = 0
                    while (total < maxBytes) {
                        val toRead = min(buffer.size, maxBytes - total)
                        val read = stream.read(buffer, 0, toRead)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        total += read
                    }
                    out.toString(Charsets.UTF_8.name())
                }
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }

    companion object {
        private const val TIMEOUT_MS = 4_000
        private const val STANDARD_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    }
}
