package com.example.videoplus.core.cookies

import android.content.Context
import android.webkit.CookieManager
import com.example.videoplus.core.engine.MediaPlatform
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URI

data class CookiePlatformConfig(
    val platform: MediaPlatform,
    val displayName: String,
    val loginUrl: String,
    val cookieUrls: List<String>,
    val fileName: String,
    val authCookieHints: Set<String>
)

/**
 * Gestor 100% local y privado de sesiones WebView en formato Netscape (`# Netscape HTTP Cookie File`).
 * Las cookies se almacenan exclusivamente en `context.filesDir/cookies/` y nunca salen del dispositivo.
 */
class CookieStoreManager private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cookiesDir: File
        get() = File(appContext.filesDir, "cookies")

    private val _sessionMap = MutableStateFlow(
        supportedConfigs.associate { it.platform to false }
    )
    val sessionMap: StateFlow<Map<MediaPlatform, Boolean>> = _sessionMap.asStateFlow()

    init {
        managerScope.launch {
            if (!cookiesDir.exists()) {
                cookiesDir.mkdirs()
            }
            refreshSessionStates()
        }
    }

    fun getConfig(platform: MediaPlatform): CookiePlatformConfig? =
        supportedConfigs.firstOrNull { it.platform == platform }

    fun hasSession(platform: MediaPlatform): Boolean {
        val file = getCookieFile(platform) ?: return false
        if (!file.exists() || file.length() == 0L) return false
        return runCatching {
            file.useLines { lines ->
                hasValidSessionInNetscapeLines(platform, lines)
            }
        }.getOrDefault(false)
    }

    fun getCookieFileIfValid(platform: MediaPlatform): File? {
        if (!hasSession(platform)) return null
        return getCookieFile(platform)
    }

    /**
     * Construye la cabecera HTTP `Cookie: k=v; ...` combinando el archivo Netscape local
     * (incluyendo cookies `#HttpOnly_` como `sessionid` y `auth_token`) y las cookies activas
     * de `CookieManager` para garantizar que `OkHttp` envíe la sesión completa a Instagram y X.
     */
    fun getHttpCookieHeader(platform: MediaPlatform): String? {
        val config = getConfig(platform) ?: return null
        val merged = linkedMapOf<String, String>()

        getCookieFile(platform)?.takeIf { it.exists() && it.length() > 0L }?.let { file ->
            runCatching {
                file.useLines { lines ->
                    merged.putAll(parseNetscapeCookieLines(lines))
                }
            }
        }

        runCatching {
            val cookieManager = CookieManager.getInstance()
            config.cookieUrls.forEach { url ->
                val raw = cookieManager.getCookie(url).orEmpty()
                raw.split(';')
                    .map { it.trim() }
                    .forEach { pair ->
                        val eqIdx = pair.indexOf('=')
                        if (eqIdx > 0) {
                            val name = pair.substring(0, eqIdx).trim()
                            val value = pair.substring(eqIdx + 1).trim()
                            if (name.isNotEmpty() && value.isNotEmpty()) {
                                merged[name] = value
                            }
                        }
                    }
            }
        }

        if (merged.isEmpty()) return null
        return merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    /**
     * Verifica con `CookieManager.getInstance()` si existen las cookies de autenticación reales
     * de la plataforma (YouTube/Google, X/Twitter o Instagram).
     */
    fun hasAuthCookiesInWebView(platform: MediaPlatform): Boolean {
        val config = getConfig(platform) ?: return false
        val cookieManager = CookieManager.getInstance()
        val allCookies = config.cookieUrls
            .mapNotNull { url -> cookieManager.getCookie(url) }
            .joinToString("; ")
        if (allCookies.isBlank()) return false

        val cookieNames = allCookies.split(';')
            .map { it.trim().substringBefore('=') }
            .filter { it.isNotEmpty() }
            .toSet()

        return when (platform) {
            MediaPlatform.X_TWITTER -> "auth_token" in cookieNames
            MediaPlatform.INSTAGRAM -> "sessionid" in cookieNames
            MediaPlatform.YOUTUBE -> YOUTUBE_AUTH_COOKIES.any { it in cookieNames }
            else -> config.authCookieHints.any { it in cookieNames }
        }
    }

    /**
     * Extrae las cookies actuales de `CookieManager` para los dominios oficiales de la plataforma
     * y las guarda localmente en formato Netscape estándar compatible con `yt-dlp --cookies`.
     */
    suspend fun saveNetscapeCookies(platform: MediaPlatform): Result<File> = withContext(Dispatchers.IO) {
        val config = getConfig(platform)
            ?: return@withContext Result.failure(IllegalArgumentException("Plataforma no compatible con cookies."))

        val cookieManager = CookieManager.getInstance()
        cookieManager.flush()

        val entries = linkedMapOf<Pair<String, String>, String>()
        config.cookieUrls.forEach { url ->
            val host = runCatching { URI(url).host }.getOrNull().orEmpty()
            if (host.isBlank()) return@forEach
            val baseHost = host
                .removePrefix("www.")
                .removePrefix("m.")
                .removePrefix("mobile.")
                .removePrefix("accounts.")
            val netscapeDomain = ".$baseHost"

            val rawHeader = cookieManager.getCookie(url).orEmpty()
            rawHeader.split(';')
                .map { it.trim() }
                .filter { it.contains('=') }
                .forEach { pair ->
                    val eqIdx = pair.indexOf('=')
                    if (eqIdx <= 0) return@forEach
                    val name = pair.substring(0, eqIdx).trim()
                    val value = pair.substring(eqIdx + 1).trim()
                    if (name.isNotEmpty() && value.isNotEmpty()) {
                        entries[netscapeDomain to name] = value
                    }
                }
        }

        if (entries.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException("No se detectaron cookies de sesión activas. Inicia sesión primero.")
            )
        }

        if (!cookiesDir.exists()) {
            cookiesDir.mkdirs()
        }
        val targetFile = File(cookiesDir, config.fileName)
        val content = buildString {
            appendLine("# Netscape HTTP Cookie File")
            appendLine("# Generated locally by VideoPlus (100% private on-device storage)")
            appendLine()
            entries.forEach { (domainAndName, value) ->
                val (domain, name) = domainAndName
                append(domain)
                append('\t')
                append("TRUE")
                append('\t')
                append('/')
                append('\t')
                append("TRUE")
                append('\t')
                append(COOKIE_EXPIRY_EPOCH)
                append('\t')
                append(name)
                append('\t')
                appendLine(value)
            }
        }

        return@withContext runCatching {
            targetFile.writeText(content, Charsets.UTF_8)
            refreshSessionStates()
            targetFile
        }
    }

    /**
     * Elimina el archivo de cookies local y limpia las cookies de la plataforma en `CookieManager`.
     */
    suspend fun clearSession(platform: MediaPlatform) = withContext(Dispatchers.Main) {
        val config = getConfig(platform) ?: return@withContext
        withContext(Dispatchers.IO) {
            getCookieFile(platform)?.let { file ->
                if (file.exists()) file.delete()
            }
        }

        val cookieManager = CookieManager.getInstance()
        config.cookieUrls.forEach { url ->
            val raw = cookieManager.getCookie(url).orEmpty()
            val host = runCatching { URI(url).host }.getOrNull().orEmpty()
            val baseHost = host
                .removePrefix("www.")
                .removePrefix("m.")
                .removePrefix("mobile.")
                .removePrefix("accounts.")
            raw.split(';')
                .map { it.trim() }
                .filter { it.contains('=') }
                .forEach { pair ->
                    val name = pair.substringBefore('=').trim()
                    if (name.isNotEmpty()) {
                        cookieManager.setCookie(
                            url,
                            "$name=; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/"
                        )
                        if (baseHost.isNotEmpty()) {
                            cookieManager.setCookie(
                                url,
                                "$name=; Domain=.$baseHost; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/"
                            )
                        }
                    }
                }
        }
        cookieManager.flush()
        withContext(Dispatchers.IO) {
            refreshSessionStates()
        }
    }

    private fun refreshSessionStates() {
        _sessionMap.value = buildSessionMap()
    }

    private fun buildSessionMap(): Map<MediaPlatform, Boolean> {
        return supportedConfigs.associateBy({ it.platform }, { hasSession(it.platform) })
    }

    private fun getCookieFile(platform: MediaPlatform): File? {
        val config = getConfig(platform) ?: return null
        return File(cookiesDir, config.fileName)
    }

    companion object {
        private const val COOKIE_EXPIRY_EPOCH = "2147483647"
        private const val HTTP_ONLY_PREFIX = "#HttpOnly_"
        private val YOUTUBE_AUTH_COOKIES = setOf(
            "SID",
            "SAPISID",
            "__Secure-3PAPISID",
            "__Secure-1PSID",
            "__Secure-3PSID"
        )

        fun hasValidSessionInNetscapeLines(
            platform: MediaPlatform,
            lines: Sequence<String>
        ): Boolean {
            val cookies = parseNetscapeCookieLines(lines)
            if (cookies.isEmpty()) return false
            return when (platform) {
                MediaPlatform.YOUTUBE -> YOUTUBE_AUTH_COOKIES.any { !cookies[it].isNullOrBlank() }
                MediaPlatform.INSTAGRAM -> !cookies["sessionid"].isNullOrBlank()
                MediaPlatform.X_TWITTER -> !cookies["auth_token"].isNullOrBlank()
                MediaPlatform.TIKTOK, MediaPlatform.OTHER -> cookies.isNotEmpty()
            }
        }

        fun parseNetscapeCookieLines(lines: Sequence<String>): LinkedHashMap<String, String> {
            val cookies = linkedMapOf<String, String>()
            lines.forEach { rawLine ->
                val trimmed = rawLine.trim()
                if (trimmed.isEmpty()) return@forEach
                val normalized = when {
                    trimmed.startsWith(HTTP_ONLY_PREFIX, ignoreCase = true) ->
                        trimmed.substring(HTTP_ONLY_PREFIX.length)
                    trimmed.startsWith("#") -> return@forEach
                    else -> trimmed
                }
                val cols = normalized.split('\t')
                if (cols.size >= 7) {
                    val name = cols[5].trim()
                    val value = cols[6].trim()
                    if (name.isNotEmpty() && value.isNotEmpty()) {
                        cookies[name] = value
                    }
                }
            }
            return cookies
        }

        private val supportedConfigs = listOf(
            CookiePlatformConfig(
                platform = MediaPlatform.X_TWITTER,
                displayName = "X / Twitter",
                loginUrl = "https://x.com/i/flow/login",
                cookieUrls = listOf(
                    "https://x.com",
                    "https://mobile.x.com",
                    "https://twitter.com",
                    "https://mobile.twitter.com"
                ),
                fileName = "x_twitter.txt",
                authCookieHints = setOf("auth_token", "ct0")
            ),
            CookiePlatformConfig(
                platform = MediaPlatform.INSTAGRAM,
                displayName = "Instagram",
                loginUrl = "https://www.instagram.com/accounts/login/",
                cookieUrls = listOf(
                    "https://www.instagram.com",
                    "https://i.instagram.com",
                    "https://instagram.com"
                ),
                fileName = "instagram.txt",
                authCookieHints = setOf("sessionid")
            ),
            CookiePlatformConfig(
                platform = MediaPlatform.YOUTUBE,
                displayName = "YouTube",
                loginUrl = "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fwww.youtube.com%2F",
                cookieUrls = listOf(
                    "https://www.youtube.com",
                    "https://m.youtube.com",
                    "https://youtube.com",
                    "https://accounts.google.com",
                    "https://www.google.com",
                    "https://google.com"
                ),
                fileName = "youtube.txt",
                authCookieHints = YOUTUBE_AUTH_COOKIES
            )
        )

        @Volatile
        private var instance: CookieStoreManager? = null

        fun getInstance(context: Context): CookieStoreManager {
            return instance ?: synchronized(this) {
                instance ?: CookieStoreManager(context).also { instance = it }
            }
        }
    }
}
