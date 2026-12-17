package com.example.videoplus.core.engine

import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.webkit.MimeTypeMap
import com.example.videoplus.VideoPlusApplication
import com.example.videoplus.core.cookies.CookieStoreManager
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Wrapper limpio sobre `youtubedl-android` (`yt-dlp` + `FFmpeg`) con ejecución anónima primero
 * en YouTube (sin `--cookies`), reintento autenticado opcional solo ante errores reales de acceso,
 * prioridad TikTok sin marca de agua y cancelación por `processId`.
 */
class VideoPlusEngine(context: Context) {

    private val appContext = context.applicationContext
    private val videoPlusApp = appContext as VideoPlusApplication
    private val cookieStore = CookieStoreManager.getInstance(appContext)
    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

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

        // Intento 1: para YouTube es SIEMPRE anónimo (sin --cookies aunque existan guardadas)
        val nonYouTubeCookiePath = if (metadata.platform != MediaPlatform.YOUTUBE) {
            cookieStore.getCookieFileIfValid(metadata.platform)?.absolutePath
        } else {
            null
        }

        val firstAttempt = executeYtDlpAttempt(
            metadata = metadata,
            format = format,
            quality = quality,
            outputDir = outputDir,
            processId = processId,
            cookieFilePath = nonYouTubeCookiePath,
            authenticatedYouTube = false,
            onProgress = onProgress
        )

        when (firstAttempt) {
            is AttemptOutcome.Success -> return@withContext firstAttempt.result
            AttemptOutcome.Cancelled -> return@withContext EngineDownloadResult.Cancelled
            is AttemptOutcome.Failure -> {
                val combinedFailureText = buildCombinedLog(firstAttempt.parserLog, firstAttempt.rawError)

                // Intento 2 para YouTube: SOLO si falló por restricción real de acceso y hay sesión real
                if (metadata.platform == MediaPlatform.YOUTUBE &&
                    isAccessOrAuthError(combinedFailureText)
                ) {
                    val ytCookieFile = cookieStore.getCookieFileIfValid(MediaPlatform.YOUTUBE)
                    if (ytCookieFile != null) {
                        Log.i(
                            TAG,
                            "YouTube anónimo falló por control de acceso; reintentando con cookies locales (clientes web/tv)."
                        )
                        cleanDirForRetry(outputDir)
                        val authAttempt = executeYtDlpAttempt(
                            metadata = metadata,
                            format = format,
                            quality = quality,
                            outputDir = outputDir,
                            processId = processId,
                            cookieFilePath = ytCookieFile.absolutePath,
                            authenticatedYouTube = true,
                            onProgress = onProgress
                        )
                        return@withContext when (authAttempt) {
                            is AttemptOutcome.Success -> authAttempt.result
                            AttemptOutcome.Cancelled -> EngineDownloadResult.Cancelled
                            is AttemptOutcome.Failure -> {
                                val fullAuthLog = buildCombinedLog(
                                    firstAttempt.fullLog,
                                    "--- REINTENTO AUTENTICADO YOUTUBE ---",
                                    authAttempt.fullLog
                                )
                                val authCombined = buildCombinedLog(authAttempt.parserLog, authAttempt.rawError)
                                EngineDownloadResult.Error(
                                    message = translateFriendlyError(authCombined, metadata.platform),
                                    fullLog = fullAuthLog
                                )
                            }
                        }
                    }
                }

                if (metadata.platform == MediaPlatform.YOUTUBE &&
                    isFormatUnavailableError(combinedFailureText)
                ) {
                    triggerSilentUpdateOnFormatError()
                }

                return@withContext EngineDownloadResult.Error(
                    message = translateFriendlyError(combinedFailureText, metadata.platform),
                    fullLog = firstAttempt.fullLog
                )
            }
        }
    }

    private sealed interface AttemptOutcome {
        data class Success(val result: EngineDownloadResult) : AttemptOutcome
        data object Cancelled : AttemptOutcome
        data class Failure(
            val rawError: String,
            val parserLog: String,
            val fullLog: String
        ) : AttemptOutcome
    }

    private fun executeYtDlpAttempt(
        metadata: MediaMetadata,
        format: DownloadFormat,
        quality: DownloadQuality,
        outputDir: File,
        processId: String,
        cookieFilePath: String?,
        authenticatedYouTube: Boolean,
        onProgress: (DownloadProgress) -> Unit
    ): AttemptOutcome {
        val parser = ProgressParser()
        val outputTemplate = File(outputDir, "%(title).80s [%(id)s].%(ext)s").absolutePath
        val request = buildDownloadRequest(
            url = metadata.sourceUrl,
            platform = metadata.platform,
            format = format,
            quality = quality,
            outputTemplate = outputTemplate,
            cookieFilePath = cookieFilePath,
            authenticatedYouTube = authenticatedYouTube
        )

        val startMs = SystemClock.elapsedRealtime()
        var firstByteLogged = false
        var firstByteLatencyMs = 0L

        return try {
            val response = YoutubeDL.getInstance().execute(request, processId) { progress, eta, line ->
                val parsed = parser.onLine(progress, eta, line)
                if (!firstByteLogged && (parsed.progressPercent > 0f || line.contains("[download]"))) {
                    firstByteLogged = true
                    firstByteLatencyMs = SystemClock.elapsedRealtime() - startMs
                    Log.i(
                        TAG,
                        "[Engine=yt-dlp | Platform=${metadata.platform} | AuthYT=$authenticatedYouTube | FirstByte=${firstByteLatencyMs}ms]"
                    )
                }
                onProgress(parsed)
            }
            parser.appendExternalLog(response.err)
            parser.appendExternalLog("[Engine=yt-dlp | AuthYT=$authenticatedYouTube | FirstByte=${firstByteLatencyMs}ms]")

            val downloadedFile = findOutputFile(outputDir)
                ?: return AttemptOutcome.Failure(
                    rawError = "La descarga terminó, pero no se encontró el archivo generado.",
                    parserLog = parser.getFullLog(),
                    fullLog = buildCombinedLog(parser.getFullLog(), response.out, response.err)
                )

            val mimeType = resolveMimeType(downloadedFile, format)
            AttemptOutcome.Success(
                EngineDownloadResult.Success(
                    file = downloadedFile,
                    mimeType = mimeType,
                    fileSizeBytes = downloadedFile.length(),
                    fullLog = parser.getFullLog()
                )
            )
        } catch (_: YoutubeDL.CanceledException) {
            AttemptOutcome.Cancelled
        } catch (_: InterruptedException) {
            AttemptOutcome.Cancelled
        } catch (e: YoutubeDLException) {
            val rawError = e.localizedMessage ?: e.message.orEmpty()
            val rescuedFiles = findAllOutputFiles(outputDir)
            if (rescuedFiles.isNotEmpty() &&
                (rawError.contains("No video formats found", ignoreCase = true) ||
                    metadata.platform == MediaPlatform.INSTAGRAM)
            ) {
                Log.w(
                    TAG,
                    "yt-dlp lanzó error parcial ('$rawError'), rescatando ${rescuedFiles.size} archivo(s) válido(s) en caché."
                )
                parser.appendExternalLog(rawError)
                val first = rescuedFiles.first()
                return AttemptOutcome.Success(
                    EngineDownloadResult.Success(
                        file = first,
                        mimeType = resolveMimeType(first, format),
                        fileSizeBytes = rescuedFiles.sumOf { it.length() },
                        fullLog = parser.getFullLog(),
                        extraFiles = rescuedFiles.drop(1),
                        statusNotice = "Los videos del post se guardaron correctamente"
                    )
                )
            }
            val parserLog = parser.getFullLog()
            AttemptOutcome.Failure(
                rawError = rawError,
                parserLog = parserLog,
                fullLog = buildCombinedLog(parserLog, rawError, e.stackTraceToString())
            )
        } catch (t: Throwable) {
            val rawError = t.localizedMessage ?: t.message.orEmpty()
            val parserLog = parser.getFullLog()
            AttemptOutcome.Failure(
                rawError = rawError,
                parserLog = parserLog,
                fullLog = buildCombinedLog(parserLog, rawError, t.stackTraceToString())
            )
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

    private fun triggerSilentUpdateOnFormatError() {
        if (!silentFormatUpdateAttempted.compareAndSet(false, true)) return
        backgroundScope.launch {
            runCatching {
                val res = YoutubeDL.getInstance().updateYoutubeDL(
                    appContext,
                    YoutubeDL.UpdateChannel.STABLE
                )
                Log.i(TAG, "Actualización silenciosa de yt-dlp tras error de formato: $res")
            }.onFailure { err ->
                Log.w(TAG, "No se pudo actualizar yt-dlp en segundo plano: ${err.message}")
            }
        }
    }

    private fun buildDownloadRequest(
        url: String,
        platform: MediaPlatform,
        format: DownloadFormat,
        quality: DownloadQuality,
        outputTemplate: String,
        cookieFilePath: String?,
        authenticatedYouTube: Boolean
    ): YoutubeDLRequest {
        val args = buildArgumentsForRequest(
            platform = platform,
            format = format,
            quality = quality,
            outputTemplate = outputTemplate,
            cookieFilePath = cookieFilePath,
            authenticatedYouTube = authenticatedYouTube
        )
        return YoutubeDLRequest(url).apply {
            args.forEach { (option, value) ->
                if (value != null) {
                    addOption(option, value)
                } else {
                    addOption(option)
                }
            }
        }
    }

    private fun cleanDirForRetry(dir: File) {
        if (!dir.exists()) return
        dir.listFiles()?.forEach { child ->
            if (child.isFile) runCatching { child.delete() }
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

    private fun buildCombinedLog(vararg parts: String): String {
        return parts.filter { it.isNotBlank() }.joinToString(separator = "\n---\n")
    }

    companion object {
        private const val TAG = "VideoPlusEngine"
        private val silentFormatUpdateAttempted = AtomicBoolean(false)

        fun buildArgumentsForRequest(
            platform: MediaPlatform,
            format: DownloadFormat,
            quality: DownloadQuality,
            outputTemplate: String,
            cookieFilePath: String? = null,
            authenticatedYouTube: Boolean = false
        ): List<Pair<String, String?>> {
            val args = mutableListOf<Pair<String, String?>>()
            args.add("--no-playlist" to null)
            args.add("--no-update" to null)
            args.add("--force-ipv4" to null)
            args.add("--no-part" to null)
            args.add("--concurrent-fragments" to "4")
            args.add("--socket-timeout" to "15")
            args.add("--progress" to null)
            args.add("--newline" to null)
            args.add("--no-mtime" to null)
            args.add("--restrict-filenames" to null)

            if (platform == MediaPlatform.YOUTUBE) {
                if (authenticatedYouTube && !cookieFilePath.isNullOrBlank()) {
                    // Cuando sí se envían cookies en YouTube, usar clientes compatibles (NUNCA android_vr/android/ios)
                    args.add("--extractor-args" to "youtube:player_client=tv,web_safari,web")
                    args.add("--cookies" to cookieFilePath)
                } else {
                    // Intento anónimo para YouTube: sin --cookies y con clientes móviles compatibles sin cookies
                    args.add("--extractor-args" to "youtube:player_client=android_vr,android")
                }
            } else if (!cookieFilePath.isNullOrBlank()) {
                args.add("--cookies" to cookieFilePath)
            }

            args.add("-o" to outputTemplate)

            when (format) {
                DownloadFormat.AUDIO -> {
                    val audioExt = quality.audioExt ?: "m4a"
                    args.add("-f" to "bestaudio/best")
                    args.add("-x" to null)
                    args.add("--audio-format" to audioExt)
                    args.add("--audio-quality" to "0")
                }

                DownloadFormat.VIDEO -> {
                    args.add("-f" to buildVideoFormatSelector(platform, quality))
                    args.add("--merge-output-format" to "mp4")
                    if (platform == MediaPlatform.TIKTOK) {
                        args.add("-S" to "res,vcodec:h264,ext:mp4:m4a")
                    }
                }
            }

            return args
        }

        fun buildVideoFormatSelector(
            platform: MediaPlatform,
            quality: DownloadQuality
        ): String {
            val heightFilter = quality.maxHeight?.let { "[height<=$it]" }.orEmpty()
            return if (platform == MediaPlatform.TIKTOK) {
                "bv*$heightFilter[format_id!*=watermark]+ba/b$heightFilter[format_id!*=watermark]/bv*$heightFilter+ba/b$heightFilter/b"
            } else {
                "bestvideo$heightFilter[ext=mp4]+bestaudio[ext=m4a]/bestvideo$heightFilter+bestaudio/best$heightFilter[ext=mp4]/best$heightFilter/best"
            }
        }

        /**
         * Extrae únicamente líneas `ERROR:` (o si no hay prefijo `ERROR:`, descarta las líneas `WARNING:`)
         * para evitar que advertencias sobre cookies disparen falsos errores de sesión requerida.
         */
        fun extractErrorLines(raw: String): String {
            val lines = raw.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toList()
            val explicitErrors = lines.filter { it.startsWith("ERROR:", ignoreCase = true) }
            if (explicitErrors.isNotEmpty()) {
                return explicitErrors.joinToString("\n")
            }
            return lines.filterNot { it.startsWith("WARNING:", ignoreCase = true) }
                .joinToString("\n")
        }

        fun isFormatUnavailableError(raw: String): Boolean {
            val lower = extractErrorLines(raw).lowercase(Locale.ROOT)
            return lower.contains("requested format is not available") ||
                lower.contains("only images are available")
        }

        fun isAccessOrAuthError(raw: String): Boolean {
            val lower = extractErrorLines(raw).lowercase(Locale.ROOT)
            if (lower.isBlank()) return false
            return lower.contains("private video") ||
                lower.contains("members-only") ||
                lower.contains("join this channel") ||
                lower.contains("sign in to confirm your age") ||
                lower.contains("sign in to confirm you're not a bot") ||
                lower.contains("sign in to confirm") ||
                lower.contains("login required") ||
                lower.contains("http error 401") ||
                lower.contains("http error 403") ||
                lower.contains("age-restricted")
        }

        fun translateFriendlyError(raw: String, platform: MediaPlatform): String {
            val errorLines = extractErrorLines(raw)
            val lower = errorLines.lowercase(Locale.ROOT)

            return when {
                isFormatUnavailableError(raw) ->
                    "No se encontró el formato solicitado o el motor yt-dlp necesita actualizarse."

                isAccessOrAuthError(raw) -> {
                    when (platform) {
                        MediaPlatform.YOUTUBE ->
                            "Este video requiere sesión o es privado (miembros/+18). Puedes iniciar sesión opcionalmente en Ajustes → Cuentas y Cookies."
                        MediaPlatform.X_TWITTER, MediaPlatform.INSTAGRAM ->
                            "Este contenido requiere sesión o es privado. Inicia sesión en Ajustes → Cuentas y Cookies."
                        else ->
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
    }
}
