package com.example.videoplus.core.engine

import android.content.Context
import android.webkit.MimeTypeMap
import com.example.videoplus.VideoPlusApplication
import com.example.videoplus.core.cookies.CookieStoreManager
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Wrapper limpio sobre `youtubedl-android` (`yt-dlp` + `FFmpeg`) con soporte automático de cookies
 * locales en formato Netscape, prioridad TikTok sin marca de agua y cancelación por `processId`.
 */
class VideoPlusEngine(context: Context) {

    private val appContext = context.applicationContext
    private val videoPlusApp = appContext as VideoPlusApplication
    private val cookieStore = CookieStoreManager.getInstance(appContext)

    suspend fun downloadToCache(
        metadata: MediaMetadata,
        format: DownloadFormat,
        quality: DownloadQuality,
        outputDir: File,
        processId: String,
        onProgress: (DownloadProgress) -> Unit
    ): EngineDownloadResult = withContext(Dispatchers.IO) {
        if (!videoPlusApp.awaitEngineReady()) {
            return@withContext EngineDownloadResult.Error(
                message = "El motor yt-dlp no está inicializado.",
                fullLog = "EngineInitState != Ready"
            )
        }

        if (!outputDir.exists()) {
            outputDir.mkdirs()
        }

        val parser = ProgressParser()
        val outputTemplate = File(outputDir, "%(title).80s [%(id)s].%(ext)s").absolutePath
        val request = buildDownloadRequest(
            url = metadata.sourceUrl,
            platform = metadata.platform,
            format = format,
            quality = quality,
            outputTemplate = outputTemplate
        )

        val startMs = android.os.SystemClock.elapsedRealtime()
        var firstByteLogged = false
        var firstByteLatencyMs = 0L

        return@withContext try {
            val response = YoutubeDL.getInstance().execute(request, processId) { progress, eta, line ->
                val parsed = parser.onLine(progress, eta, line)
                if (!firstByteLogged && (parsed.progressPercent > 0f || line.contains("[download]"))) {
                    firstByteLogged = true
                    firstByteLatencyMs = android.os.SystemClock.elapsedRealtime() - startMs
                    android.util.Log.i(
                        "VideoPlusEngine",
                        "[Engine=yt-dlp | Platform=${metadata.platform} | FirstByte=${firstByteLatencyMs}ms]"
                    )
                }
                onProgress(parsed)
            }
            parser.appendExternalLog(response.err)
            parser.appendExternalLog("[Engine=yt-dlp | FirstByte=${firstByteLatencyMs}ms]")

            val downloadedFile = findOutputFile(outputDir)
                ?: return@withContext EngineDownloadResult.Error(
                    message = "La descarga terminó, pero no se encontró el archivo generado.",
                    fullLog = buildCombinedLog(parser.getFullLog(), response.out, response.err)
                )

            val mimeType = resolveMimeType(downloadedFile, format)
            EngineDownloadResult.Success(
                file = downloadedFile,
                mimeType = mimeType,
                fileSizeBytes = downloadedFile.length(),
                fullLog = parser.getFullLog()
            )
        } catch (_: YoutubeDL.CanceledException) {
            EngineDownloadResult.Cancelled
        } catch (_: InterruptedException) {
            EngineDownloadResult.Cancelled
        } catch (e: YoutubeDLException) {
            val rawError = e.localizedMessage ?: e.message.orEmpty()
            val rescuedFiles = findAllOutputFiles(outputDir)
            if (rescuedFiles.isNotEmpty() &&
                (rawError.contains("No video formats found", ignoreCase = true) ||
                    metadata.platform == MediaPlatform.INSTAGRAM)
            ) {
                android.util.Log.w(
                    "VideoPlusEngine",
                    "yt-dlp lanzó error parcial ('$rawError'), rescatando ${rescuedFiles.size} archivo(s) válido(s) en caché."
                )
                parser.appendExternalLog(rawError)
                val first = rescuedFiles.first()
                return@withContext EngineDownloadResult.Success(
                    file = first,
                    mimeType = resolveMimeType(first, format),
                    fileSizeBytes = rescuedFiles.sumOf { it.length() },
                    fullLog = parser.getFullLog(),
                    extraFiles = rescuedFiles.drop(1),
                    statusNotice = "Los videos del post se guardaron correctamente"
                )
            }
            val friendlyMessage = translateFriendlyError(rawError, metadata.platform)
            val combined = buildCombinedLog(parser.getFullLog(), rawError, e.stackTraceToString())
            EngineDownloadResult.Error(message = friendlyMessage, fullLog = combined)
        } catch (t: Throwable) {
            val rawError = t.localizedMessage ?: t.message.orEmpty()
            val friendlyMessage = translateFriendlyError(rawError, metadata.platform)
            val combined = buildCombinedLog(parser.getFullLog(), rawError, t.stackTraceToString())
            EngineDownloadResult.Error(message = friendlyMessage, fullLog = combined)
        }
    }

    fun cancelDownload(processId: String): Boolean {
        return runCatching {
            YoutubeDL.getInstance().destroyProcessById(processId)
        }.getOrDefault(false)
    }

    suspend fun updateEngine(): EngineUpdateResult = withContext(Dispatchers.IO) {
        if (!videoPlusApp.awaitEngineReady()) {
            return@withContext EngineUpdateResult.Error("El motor aún no está listo.")
        }
        return@withContext try {
            val status = YoutubeDL.getInstance().updateYoutubeDL(
                appContext,
                YoutubeDL.UpdateChannel.STABLE
            )
            val version = getEngineVersion()
            when (status) {
                YoutubeDL.UpdateStatus.DONE -> EngineUpdateResult.Updated(version)
                YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE, null -> EngineUpdateResult.AlreadyUpToDate(version)
            }
        } catch (t: Throwable) {
            EngineUpdateResult.Error(
                t.localizedMessage ?: "No se pudo actualizar yt-dlp. Verifica tu conexión."
            )
        }
    }

    fun getEngineVersion(): String? {
        return runCatching { YoutubeDL.getInstance().version(appContext) }.getOrNull()
    }

    private fun buildDownloadRequest(
        url: String,
        platform: MediaPlatform,
        format: DownloadFormat,
        quality: DownloadQuality,
        outputTemplate: String
    ): YoutubeDLRequest {
        return YoutubeDLRequest(url).apply {
            addOption("--no-playlist")
            addOption("--no-update")
            addOption("--force-ipv4")
            addOption("--no-part")
            addOption("--concurrent-fragments", "4")
            addOption("--socket-timeout", "15")
            addOption("--progress")
            addOption("--newline")
            addOption("--no-mtime")
            addOption("--restrict-filenames")
            if (platform == MediaPlatform.YOUTUBE) {
                addOption("--extractor-args", "youtube:player_client=android_vr,android,ios")
            }
            addOption("-o", outputTemplate)

            cookieStore.getCookieFileIfValid(platform)?.let { cookieFile ->
                addOption("--cookies", cookieFile.absolutePath)
            }

            when (format) {
                DownloadFormat.AUDIO -> {
                    val audioExt = quality.audioExt ?: "m4a"
                    addOption("-f", "bestaudio/best")
                    addOption("-x")
                    addOption("--audio-format", audioExt)
                    addOption("--audio-quality", "0")
                }

                DownloadFormat.VIDEO -> {
                    val formatSelector = buildVideoFormatSelector(platform, quality)
                    addOption("-f", formatSelector)
                    addOption("--merge-output-format", "mp4")
                    if (platform == MediaPlatform.TIKTOK) {
                        addOption("-S", "res,vcodec:h264,ext:mp4:m4a")
                    }
                }
            }
        }
    }

    private fun buildVideoFormatSelector(
        platform: MediaPlatform,
        quality: DownloadQuality
    ): String {
        val heightFilter = quality.maxHeight?.let { "[height<=$it]" }.orEmpty()
        return if (platform == MediaPlatform.TIKTOK) {
            "bv*$heightFilter[format_id!*=watermark]+ba/b$heightFilter[format_id!*=watermark]/bv*$heightFilter+ba/b$heightFilter/b"
        } else {
            "bv*$heightFilter[ext=mp4]+ba[ext=m4a]/bv*$heightFilter+ba/b$heightFilter[ext=mp4]/b$heightFilter/b"
        }
    }

    private fun findOutputFile(dir: File): File? {
        return findAllOutputFiles(dir).maxByOrNull { it.length() }
    }

    private fun findAllOutputFiles(dir: File): List<File> {
        return dir.listFiles()
            ?.filter { file ->
                file.isFile &&
                    !file.name.endsWith(".part", ignoreCase = true) &&
                    !file.name.endsWith(".ytdl", ignoreCase = true) &&
                    !file.name.endsWith(".tmp", ignoreCase = true) &&
                    file.length() > 0L
            }
            ?.sortedByDescending { it.length() }
            ?: emptyList()
    }

    private fun resolveMimeType(file: File, format: DownloadFormat): String {
        val ext = file.extension.lowercase(Locale.ROOT)
        val detected = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        if (!detected.isNullOrBlank()) return detected
        return when (format) {
            DownloadFormat.AUDIO -> if (ext == "mp3") "audio/mpeg" else "audio/mp4"
            DownloadFormat.VIDEO -> "video/mp4"
        }
    }

    private fun translateFriendlyError(raw: String, platform: MediaPlatform): String {
        val lower = raw.lowercase(Locale.ROOT)
        return when {
            lower.contains("login") ||
                lower.contains("sign in") ||
                lower.contains("cookies") ||
                lower.contains("private") ||
                lower.contains("nsfw") ||
                lower.contains("403") -> {
                if (platform in setOf(MediaPlatform.X_TWITTER, MediaPlatform.INSTAGRAM, MediaPlatform.YOUTUBE)) {
                    "Este contenido requiere sesión o es privado. Inicia sesión en Ajustes → Cuentas y Cookies."
                } else {
                    "Este contenido es privado o requiere verificación."
                }
            }

            lower.contains("unable to resolve host") ||
                lower.contains("timed out") ||
                lower.contains("network") ||
                lower.contains("connection") ->
                "Error de conexión. Verifica tu acceso a internet e inténtalo de nuevo."

            lower.contains("unable to extract") ||
                lower.contains("unsupported url") ->
                "No se pudo extraer el video. Prueba actualizar yt-dlp desde Ajustes o verifica el enlace."

            lower.contains("http error 404") ||
                lower.contains("not found") ||
                lower.contains("removed") ||
                lower.contains("unavailable") ->
                "El video no existe, fue eliminado o no está disponible."

            else -> "No se pudo completar la descarga. Abre «Ver detalles técnicos» para más información."
        }
    }

    private fun buildCombinedLog(vararg parts: String): String {
        return parts.filter { it.isNotBlank() }.joinToString(separator = "\n---\n")
    }
}
