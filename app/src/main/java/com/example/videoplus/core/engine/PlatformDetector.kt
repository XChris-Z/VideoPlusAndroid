package com.example.videoplus.core.engine

import java.net.URI
import java.util.Locale

object PlatformDetector {

    private val urlRegex = Regex(
        pattern = """https?://[^\s<>"{}|\\^`\[\]]+""",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    /**
     * Extrae la primera URL HTTP/HTTPS válida de un texto compartido (p. ej. hojas de compartir
     * de TikTok o X que incluyen título + enlace).
     */
    fun extractUrl(rawInput: String): String? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null
        val match = urlRegex.find(trimmed)?.value ?: return null
        return match.trimEnd('.', ',', ';', ')', ']', '!')
    }

    /**
     * Detecta la plataforma de origen a partir del host de la URL.
     */
    fun detectPlatform(rawInput: String): MediaPlatform {
        val url = extractUrl(rawInput) ?: rawInput
        val host = runCatching { URI(url).host?.lowercase(Locale.ROOT) }.getOrNull().orEmpty()
        return when {
            host.contains("tiktok.com") -> MediaPlatform.TIKTOK
            host.contains("youtube.com") || host.contains("youtu.be") -> MediaPlatform.YOUTUBE
            host.contains("instagram.com") || host.contains("instagr.am") -> MediaPlatform.INSTAGRAM
            host.contains("x.com") ||
                host.contains("twitter.com") ||
                host.contains("t.co") ||
                host.contains("fxtwitter.com") ||
                host.contains("vxtwitter.com") -> MediaPlatform.X_TWITTER
            else -> MediaPlatform.OTHER
        }
    }

    fun formatDuration(totalSeconds: Int): String {
        if (totalSeconds <= 0) return "00:00"
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatEta(etaSeconds: Long): String {
        if (etaSeconds < 0L) return "--:--"
        val hours = etaSeconds / 3600L
        val minutes = (etaSeconds % 3600L) / 60L
        val seconds = etaSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "--"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    private val youtubeIdRegex = Regex(
        pattern = """(?:youtube\.com/(?:watch\?(?:.*&)?v=|shorts/|live/|embed/|v/)|youtu\.be/)([A-Za-z0-9_-]{11})""",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val trailingIdSuffixRegex = Regex("""\s*\[[^\[\]]{4,}]\s*$""")
    private val trailingFormatIdRegex = Regex("""\.f\d{2,4}$""", RegexOption.IGNORE_CASE)
    private val knownMediaExtRegex = Regex(
        pattern = """\.(mp4|mkv|webm|mov|avi|3gp|m4a|mp3|aac|opus|ogg|wav|flac|jpg|jpeg|png|webp|gif)$""",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    fun extractYouTubeVideoId(url: String): String? {
        return youtubeIdRegex.find(url)?.groupValues?.getOrNull(1)
    }

    fun isGenericTitle(title: String?, platform: MediaPlatform): Boolean {
        val trimmed = title?.trim().orEmpty()
        if (trimmed.isEmpty()) return true
        val lower = trimmed.lowercase(Locale.ROOT)
        if (lower == platform.displayName.lowercase(Locale.ROOT) ||
            lower == platform.shortTag.lowercase(Locale.ROOT)
        ) {
            return true
        }
        return lower.endsWith("· media") ||
            lower == "media" ||
            lower == "video" ||
            lower == "audio" ||
            lower == "imagen" ||
            lower == "foto" ||
            lower == "video de ${platform.displayName.lowercase(Locale.ROOT)}" ||
            lower == "video ${platform.displayName.lowercase(Locale.ROOT)}"
    }

    fun cleanTitleFromFileName(rawFileName: String): String {
        var name = rawFileName.substringAfterLast('/').substringAfterLast('\\').trim()
        if (name.isEmpty()) return ""
        name = knownMediaExtRegex.replace(name, "")
        name = trailingFormatIdRegex.replace(name, "")
        name = trailingIdSuffixRegex.replace(name, "")
        return name
            .replace('_', ' ')
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    fun resolveExplicitFormatBadge(
        fileName: String?,
        mimeType: String?,
        formatLabel: String?,
        isAudio: Boolean,
        isImage: Boolean = false
    ): String {
        val ext = fileName
            ?.substringAfterLast('.', missingDelimiterValue = "")
            ?.trim()
            ?.lowercase(Locale.ROOT)
            .orEmpty()

        return when {
            ext == "jpg" || ext == "jpeg" -> "JPG"
            ext in setOf("png", "webp", "gif") -> ext.uppercase(Locale.ROOT)
            ext == "mp3" -> "MP3"
            ext == "m4a" -> "M4A"
            ext == "mp4" -> "MP4"
            ext in setOf("mkv", "webm", "mov", "3gp") -> ext.uppercase(Locale.ROOT)
            ext in setOf("aac", "opus", "ogg", "wav", "flac") -> ext.uppercase(Locale.ROOT)
            mimeType?.contains("jpeg", ignoreCase = true) == true -> "JPG"
            mimeType?.contains("png", ignoreCase = true) == true -> "PNG"
            mimeType?.contains("webp", ignoreCase = true) == true -> "WEBP"
            mimeType?.contains("gif", ignoreCase = true) == true -> "GIF"
            mimeType?.startsWith("image/", ignoreCase = true) == true || isImage -> "JPG"
            mimeType?.contains("mpeg", ignoreCase = true) == true -> "MP3"
            mimeType?.contains("opus", ignoreCase = true) == true -> "OPUS"
            mimeType?.contains("mp4", ignoreCase = true) == true && isAudio -> "M4A"
            formatLabel?.contains("JPG", ignoreCase = true) == true -> "JPG"
            formatLabel?.contains("PNG", ignoreCase = true) == true -> "PNG"
            formatLabel?.contains("WEBP", ignoreCase = true) == true -> "WEBP"
            formatLabel?.contains("GIF", ignoreCase = true) == true -> "GIF"
            formatLabel?.contains("MP3", ignoreCase = true) == true -> "MP3"
            formatLabel?.contains("M4A", ignoreCase = true) == true -> "M4A"
            isAudio -> "M4A"
            else -> "MP4"
        }
    }
}
