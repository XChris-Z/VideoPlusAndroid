package com.example.videoplus.core.engine

import java.util.Locale

/**
 * Parsea la salida en tiempo real de `yt-dlp` / `FFmpeg` directamente desde la línea de consola
 * (compatible con porcentajes enteros/decimales, KiB/s, MiB/s, GiB/s y ETA de 2 o 3 segmentos)
 * además del float recibido del callback, evitando que el progreso quede congelado en 0.0%.
 */
class ProgressParser(private val maxLogChars: Int = 32_768) {

    private val logBuilder = StringBuilder()
    private var lastProgressPercent = 0f
    private var lastSpeedText = "-- MB/s"
    private var lastEtaText = "--:--"
    private var currentStage = DownloadStage.DOWNLOADING

    fun onLine(progressFromLib: Float, etaSeconds: Long, rawLine: String): DownloadProgress {
        val line = rawLine.trim()
        if (line.isNotEmpty()) {
            appendLog(line)
        }

        currentStage = detectStage(line, currentStage)

        val parsedPercent = extractPercent(line)
        val effectivePercent = when {
            parsedPercent != null -> parsedPercent
            progressFromLib in 0f..100f -> progressFromLib
            else -> null
        }

        if (effectivePercent != null) {
            lastProgressPercent = when (currentStage) {
                DownloadStage.PROCESSING -> maxOf(lastProgressPercent, effectivePercent.coerceAtLeast(95f))
                else -> effectivePercent
            }
        } else if (currentStage == DownloadStage.PROCESSING && lastProgressPercent < 95f) {
            lastProgressPercent = 96f
        }

        val parsedSpeed = extractSpeed(line)
        if (parsedSpeed != null) {
            lastSpeedText = parsedSpeed
        }

        val parsedEta = extractEta(line)
        if (parsedEta != null) {
            lastEtaText = parsedEta
        } else if (etaSeconds >= 0L) {
            lastEtaText = PlatformDetector.formatEta(etaSeconds)
        }

        return DownloadProgress(
            stage = currentStage,
            progressPercent = lastProgressPercent.coerceIn(0f, 100f),
            speedText = if (currentStage == DownloadStage.PROCESSING) "FFmpeg" else lastSpeedText,
            etaText = if (currentStage == DownloadStage.PROCESSING) "Finalizando" else lastEtaText,
            statusDetail = line,
            engineLabel = "yt-dlp"
        )
    }

    fun appendExternalLog(line: String) {
        if (line.isNotBlank()) appendLog(line.trim())
    }

    fun getFullLog(): String = logBuilder.toString()

    private fun appendLog(line: String) {
        if (logBuilder.length + line.length + 1 > maxLogChars) {
            val overflow = (logBuilder.length + line.length + 1) - maxLogChars
            logBuilder.delete(0, overflow.coerceAtMost(logBuilder.length))
        }
        logBuilder.append(line).append('\n')
    }

    private fun detectStage(line: String, previous: DownloadStage): DownloadStage {
        val lower = line.lowercase(Locale.ROOT)
        return when {
            lower.contains("[merger]") ||
                lower.contains("[extractaudio]") ||
                lower.contains("[ffmpeg]") ||
                lower.contains("[fixup") ||
                lower.startsWith("size=") -> DownloadStage.PROCESSING
            lower.contains("[download]") -> DownloadStage.DOWNLOADING
            else -> previous
        }
    }

    private fun extractPercent(line: String): Float? {
        if (!line.contains('%')) return null
        val match = PERCENT_REGEX.find(line) ?: return null
        return match.groupValues[1].toFloatOrNull()?.coerceIn(0f, 100f)
    }

    private fun extractSpeed(line: String): String? {
        val match = SPEED_REGEX.find(line) ?: return null
        val value = match.groupValues[1].toDoubleOrNull() ?: return null
        val unit = match.groupValues[2].lowercase(Locale.ROOT)
        val mbPerSec = when {
            unit.startsWith("g") -> value * 1024.0
            unit.startsWith("m") -> value
            unit.startsWith("k") -> value / 1024.0
            else -> value / (1024.0 * 1024.0)
        }
        return if (mbPerSec >= 1.0) {
            String.format(Locale.US, "%.1f MB/s", mbPerSec)
        } else {
            String.format(Locale.US, "%.0f KB/s", mbPerSec * 1024.0)
        }
    }

    private fun extractEta(line: String): String? {
        val match = ETA_REGEX.find(line) ?: return null
        return match.groupValues[1]
    }

    companion object {
        private val PERCENT_REGEX = Regex("""(\d+(?:\.\d+)?)%""")
        private val SPEED_REGEX = Regex(
            pattern = """(\d+(?:\.\d+)?)\s*([KMG]?i?B/s)""",
            options = setOf(RegexOption.IGNORE_CASE)
        )
        private val ETA_REGEX = Regex(
            pattern = """ETA\s+(\d+:\d+(?::\d+)?)""",
            options = setOf(RegexOption.IGNORE_CASE)
        )
    }
}
