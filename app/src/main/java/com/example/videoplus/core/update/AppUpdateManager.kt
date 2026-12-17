package com.example.videoplus.core.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.example.videoplus.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

data class AppUpdateRelease(
    val versionName: String,
    val tagName: String,
    val releaseNotes: String,
    val assetName: String,
    val assetSizeBytes: Long,
    val downloadUrl: String
)

sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data object Checking : AppUpdateState
    data class UpToDate(val currentVersion: String) : AppUpdateState
    data class Available(val release: AppUpdateRelease) : AppUpdateState
    data class Downloading(
        val release: AppUpdateRelease,
        val bytesDownloaded: Long,
        val totalBytes: Long,
        val progressPercent: Float
    ) : AppUpdateState

    data class ReadyToInstall(
        val release: AppUpdateRelease,
        val apkFile: File,
        val permissionRequired: Boolean = false
    ) : AppUpdateState

    data class Error(val message: String) : AppUpdateState
}

enum class InstallLaunchOutcome {
    LAUNCHED,
    PERMISSION_REQUIRED,
    FILE_MISSING,
    ERROR
}

/**
 * Gestor nativo de actualizaciones conectado a GitHub Releases (XChris-Z/VideoPlusAndroid).
 * Usa OkHttpClient y FileProvider sin dependencias adicionales pesadas.
 */
class AppUpdateManager(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val apiClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val downloadClient = apiClient.newBuilder()
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val _updateState = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val updateState: StateFlow<AppUpdateState> = _updateState.asStateFlow()

    private val _hasAvailableUpdate = MutableStateFlow(false)
    val hasAvailableUpdate: StateFlow<Boolean> = _hasAvailableUpdate.asStateFlow()

    private var downloadJob: Job? = null
    @Volatile
    private var activeCall: Call? = null
    @Volatile
    private var activeReleaseForDownload: AppUpdateRelease? = null
    @Volatile
    private var pendingApkFile: File? = null
    @Volatile
    private var pendingRelease: AppUpdateRelease? = null
    @Volatile
    private var silentCheckedOnce = false

    suspend fun checkForUpdates(silent: Boolean = false): AppUpdateState = withContext(Dispatchers.IO) {
        val current = _updateState.value
        if (current is AppUpdateState.Downloading) {
            return@withContext current
        }
        if (silent && silentCheckedOnce) {
            return@withContext current
        }
        if (silent) {
            silentCheckedOnce = true
        } else {
            _updateState.value = AppUpdateState.Checking
        }

        val request = Request.Builder()
            .url(GITHUB_LATEST_RELEASE_URL)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        val resultState: AppUpdateState = try {
            apiClient.newCall(request).execute().use { response ->
                val code = response.code
                val body = response.body.string()
                when {
                    code == 404 -> AppUpdateState.Error("Aún no hay versiones publicadas en GitHub Releases.")
                    code == 403 || code == 429 ->
                        AppUpdateState.Error("Límite temporal de consultas a GitHub. Intenta en unos minutos.")
                    !response.isSuccessful ->
                        AppUpdateState.Error("No se pudo comprobar actualizaciones (HTTP $code).")
                    else -> {
                        val parsed = parseReleaseJson(body)
                        if (parsed == null) {
                            AppUpdateState.Error("No se encontró un archivo APK válido en la última release.")
                        } else {
                            val installed = BuildConfig.VERSION_NAME
                            if (isRemoteNewer(parsed.versionName, installed)) {
                                _hasAvailableUpdate.value = true
                                AppUpdateState.Available(parsed)
                            } else {
                                _hasAvailableUpdate.value = false
                                AppUpdateState.UpToDate(installed)
                            }
                        }
                    }
                }
            }
        } catch (_: IOException) {
            AppUpdateState.Error("Sin conexión para buscar actualizaciones.")
        } catch (_: Exception) {
            AppUpdateState.Error("No se pudo comprobar actualizaciones en este momento.")
        }

        if (silent) {
            if (resultState is AppUpdateState.Available) {
                _updateState.value = resultState
            }
            return@withContext _updateState.value
        }

        _updateState.value = resultState
        return@withContext resultState
    }

    fun startDownload(release: AppUpdateRelease) {
        if (downloadJob?.isActive == true) return
        activeReleaseForDownload = release

        downloadJob = scope.launch {
            val updatesDir = File(appContext.cacheDir, "updates").apply { mkdirs() }
            cleanOldUpdateApks(updatesDir)

            val versionSafeName = "VideoPlus-v${release.versionName}-update.apk"
            val tempFile = File(updatesDir, "$versionSafeName.part")
            val finalFile = File(updatesDir, versionSafeName)

            _updateState.value = AppUpdateState.Downloading(
                release = release,
                bytesDownloaded = 0L,
                totalBytes = release.assetSizeBytes.coerceAtLeast(0L),
                progressPercent = 0f
            )

            try {
                val request = Request.Builder()
                    .url(release.downloadUrl)
                    .cacheControl(CacheControl.FORCE_NETWORK)
                    .header("User-Agent", USER_AGENT)
                    .get()
                    .build()

                val call = downloadClient.newCall(request)
                activeCall = call

                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        _updateState.value = AppUpdateState.Error(
                            "No se pudo descargar el APK (HTTP ${response.code})."
                        )
                        return@launch
                    }

                    val body = response.body
                    val expectedBytes = body.contentLength()
                        .takeIf { it > 0L }
                        ?: release.assetSizeBytes.coerceAtLeast(0L)

                    var downloaded = 0L
                    var lastEmitMs = 0L
                    val buffer = ByteArray(32 * 1024)

                    body.byteStream().use { input ->
                        FileOutputStream(tempFile).use { output ->
                            while (true) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                downloaded += read

                                val now = SystemClock.elapsedRealtime()
                                if (now - lastEmitMs >= PROGRESS_THROTTLE_MS) {
                                    lastEmitMs = now
                                    val percent = if (expectedBytes > 0L) {
                                        (downloaded * 100f / expectedBytes).coerceIn(0f, 100f)
                                    } else {
                                        0f
                                    }
                                    _updateState.value = AppUpdateState.Downloading(
                                        release = release,
                                        bytesDownloaded = downloaded,
                                        totalBytes = expectedBytes,
                                        progressPercent = percent
                                    )
                                }
                            }
                            output.flush()
                        }
                    }

                    if (finalFile.exists()) {
                        finalFile.delete()
                    }
                    if (!tempFile.renameTo(finalFile)) {
                        tempFile.copyTo(finalFile, overwrite = true)
                        tempFile.delete()
                    }

                    _updateState.value = AppUpdateState.Downloading(
                        release = release,
                        bytesDownloaded = downloaded,
                        totalBytes = downloaded.coerceAtLeast(expectedBytes),
                        progressPercent = 100f
                    )
                }

                withContext(Dispatchers.Main) {
                    launchInstaller(finalFile, release)
                }
            } catch (_: CancellationException) {
                tempFile.delete()
                _updateState.value = AppUpdateState.Available(release)
            } catch (_: IOException) {
                tempFile.delete()
                if (activeCall?.isCanceled() == true) {
                    _updateState.value = AppUpdateState.Available(release)
                } else {
                    _updateState.value = AppUpdateState.Error(
                        "Error de conexión al descargar la actualización."
                    )
                }
            } catch (err: Exception) {
                tempFile.delete()
                _updateState.value = AppUpdateState.Error(
                    err.localizedMessage ?: "No se pudo completar la descarga del APK."
                )
            } finally {
                activeCall = null
            }
        }
    }

    fun cancelDownload() {
        val release = activeReleaseForDownload
        activeCall?.cancel()
        downloadJob?.cancel()
        downloadJob = null
        if (release != null) {
            _updateState.value = AppUpdateState.Available(release)
        } else {
            _updateState.value = AppUpdateState.Idle
        }
    }

    fun launchInstaller(apkFile: File, release: AppUpdateRelease): InstallLaunchOutcome {
        if (!apkFile.exists()) {
            _updateState.value = AppUpdateState.Error("El archivo APK descargado ya no existe.")
            return InstallLaunchOutcome.FILE_MISSING
        }

        val archiveInfo = readPackageArchiveInfo(apkFile)
        if (archiveInfo == null) {
            _updateState.value = AppUpdateState.Error("El archivo APK descargado no es válido o está dañado.")
            return InstallLaunchOutcome.ERROR
        }
        val apkVersionName = archiveInfo.versionName?.trim().orEmpty()
        if (apkVersionName.isNotEmpty() && !isRemoteNewer(apkVersionName, BuildConfig.VERSION_NAME)) {
            runCatching { apkFile.delete() }
            pendingApkFile = null
            pendingRelease = null
            _updateState.value = AppUpdateState.Error(
                "El APK publicado en esta Release aún contiene la versión v$apkVersionName."
            )
            return InstallLaunchOutcome.ERROR
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !appContext.packageManager.canRequestPackageInstalls()
        ) {
            pendingApkFile = apkFile
            pendingRelease = release
            _updateState.value = AppUpdateState.ReadyToInstall(
                release = release,
                apkFile = apkFile,
                permissionRequired = true
            )
            openUnknownSourcesSettings()
            return InstallLaunchOutcome.PERMISSION_REQUIRED
        }

        pendingApkFile = null
        pendingRelease = null
        _updateState.value = AppUpdateState.ReadyToInstall(
            release = release,
            apkFile = apkFile,
            permissionRequired = false
        )

        return try {
            val apkUri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, APK_MIME_TYPE)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(installIntent)
            InstallLaunchOutcome.LAUNCHED
        } catch (err: Exception) {
            _updateState.value = AppUpdateState.Error(
                err.localizedMessage ?: "No se pudo abrir el instalador de paquetes de Android."
            )
            InstallLaunchOutcome.ERROR
        }
    }

    fun retryPendingInstallIfPermitted(): Boolean {
        val file = pendingApkFile ?: return false
        val release = pendingRelease ?: return false
        if (!file.exists()) {
            pendingApkFile = null
            pendingRelease = null
            return false
        }
        val canInstall = Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            appContext.packageManager.canRequestPackageInstalls()
        if (!canInstall) return false

        launchInstaller(file, release)
        return true
    }

    fun openUnknownSourcesSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            "package:${appContext.packageName}".toUri()
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { appContext.startActivity(intent) }
    }

    private fun readPackageArchiveInfo(apkFile: File): PackageInfo? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.packageManager.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                appContext.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)
            }
        }.getOrNull()
    }

    private fun cleanOldUpdateApks(updatesDir: File) {
        updatesDir.listFiles()?.forEach { child ->
            if (child.isFile && (child.name.endsWith(".apk", ignoreCase = true) ||
                    child.name.endsWith(".part", ignoreCase = true))
            ) {
                runCatching { child.delete() }
            }
        }
    }

    companion object {
        const val GITHUB_LATEST_RELEASE_URL =
            "https://api.github.com/repos/XChris-Z/VideoPlusAndroid/releases/latest"
        private const val USER_AGENT = "VideoPlus-Android"
        private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        private const val PROGRESS_THROTTLE_MS = 150L

        data class SemVer(
            val major: Int,
            val minor: Int,
            val patch: Int
        ) : Comparable<SemVer> {
            override fun compareTo(other: SemVer): Int {
                if (major != other.major) return major.compareTo(other.major)
                if (minor != other.minor) return minor.compareTo(other.minor)
                return patch.compareTo(other.patch)
            }
        }

        fun normalizeVersion(raw: String): String {
            return raw.trim()
                .removePrefix("v")
                .removePrefix("V")
                .substringBefore('-')
                .substringBefore('+')
                .trim()
        }

        fun parseSemVer(raw: String): SemVer? {
            val clean = normalizeVersion(raw)
            if (clean.isEmpty()) return null
            val parts = clean.split('.')
            if (parts.isEmpty() || parts.size > 3) return null
            val major = parts[0].toIntOrNull() ?: return null
            val minor = parts.getOrNull(1)?.toIntOrNull() ?: if (parts.size >= 2) return null else 0
            val patch = parts.getOrNull(2)?.toIntOrNull() ?: if (parts.size >= 3) return null else 0
            if (major < 0 || minor < 0 || patch < 0) return null
            return SemVer(major, minor, patch)
        }

        fun compareSemVer(remoteVersion: String, installedVersion: String): Int {
            val remote = parseSemVer(remoteVersion) ?: return -1
            val installed = parseSemVer(installedVersion) ?: return 1
            return remote.compareTo(installed)
        }

        fun isRemoteNewer(remoteVersion: String, installedVersion: String): Boolean {
            return compareSemVer(remoteVersion, installedVersion) > 0
        }

        fun parseReleaseJson(rawJson: String): AppUpdateRelease? {
            val json = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
            val tagName = json.optString("tag_name").trim()
            if (tagName.isEmpty()) return null
            val normalized = normalizeVersion(tagName)
            if (parseSemVer(normalized) == null) return null

            val assets = json.optJSONArray("assets") ?: return null
            var fallbackUrl: String? = null
            var fallbackName: String? = null
            var fallbackSize = 0L

            var versionMatchUrl: String? = null
            var versionMatchName: String? = null
            var versionMatchSize = 0L

            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name").trim()
                val downloadUrl = asset.optString("browser_download_url").trim()
                if (name.endsWith(".apk", ignoreCase = true) && downloadUrl.startsWith("http")) {
                    val size = asset.optLong("size", 0L)
                    if (fallbackUrl == null) {
                        fallbackName = name
                        fallbackUrl = downloadUrl
                        fallbackSize = size
                    }
                    if (name.contains(normalized, ignoreCase = true)) {
                        versionMatchName = name
                        versionMatchUrl = downloadUrl
                        versionMatchSize = size
                        break
                    }
                }
            }

            val chosenUrl = versionMatchUrl ?: fallbackUrl
            val chosenName = versionMatchName ?: fallbackName
            val chosenSize = if (versionMatchUrl != null) versionMatchSize else fallbackSize

            if (chosenUrl == null || chosenName == null) return null
            val body = json.optString("body").trim()
                .ifEmpty { "Mejoras de rendimiento y correcciones generales en VideoPlus v$normalized." }

            return AppUpdateRelease(
                versionName = normalized,
                tagName = tagName,
                releaseNotes = body,
                assetName = chosenName,
                assetSizeBytes = chosenSize,
                downloadUrl = chosenUrl
            )
        }
    }
}
