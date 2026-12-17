package com.example.videoplus.core.engine.fast

import android.util.Log
import com.example.videoplus.core.cookies.CookieStoreManager
import com.example.videoplus.core.engine.DownloadProgress
import com.example.videoplus.core.engine.DownloadStage
import com.example.videoplus.core.engine.EngineDownloadResult
import com.example.videoplus.core.engine.MediaItemType
import com.example.videoplus.core.engine.MediaPlatform
import com.example.videoplus.core.engine.MultiMediaExtractionResult
import com.example.videoplus.core.engine.MultiMediaOutcome
import com.example.videoplus.core.engine.PlatformDetector
import com.example.videoplus.core.engine.SelectableMediaItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.math.BigInteger
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Extractor nativo 100% Kotlin + `OkHttp` (cero `yt-dlp`, cero servidores externos) para:
 * - Enlaces directos a imágenes (`JPG`, `PNG`, `WEBP`, `GIF`)
 * - Fotos, GIFs, videos y carruseles multi-media de X/Twitter (syndication + cookies `auth_token`/`ct0`)
 * - Fotos y carruseles de Instagram (API/GraphQL con cookies locales + fallback público `/embed/captioned/`)
 * - Carruseles de fotos (Slideshow) de TikTok con audio de fondo opcional
 */
class MultiMediaExtractor(
    private val downloader: NativeStreamDownloader,
    private val cookieStore: CookieStoreManager
) {

    private class InMemoryCookieJar : CookieJar {
        private val cookies = mutableListOf<Cookie>()

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            cookies.forEach { c ->
                this.cookies.removeAll { it.name == c.name && it.domain == c.domain }
                this.cookies.add(c)
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            return cookies.filter { it.matches(url) }
        }

        fun cookieHeader(): String? {
            if (cookies.isEmpty()) return null
            return cookies.joinToString("; ") { "${it.name}=${it.value}" }.takeIf { it.isNotBlank() }
        }
    }

    private val quickClient = downloader.okHttpClient.newBuilder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val noRedirectClient = quickClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    suspend fun extract(rawUrl: String): MultiMediaOutcome = withContext(Dispatchers.IO) {
        val url = PlatformDetector.extractUrl(rawUrl) ?: return@withContext MultiMediaOutcome.NotMultiMedia
        val platform = PlatformDetector.detectPlatform(url)

        if (looksLikeDirectImageUrl(url) || probeIsDirectImage(url)) {
            val mime = guessImageMimeFromUrl(url)
            val result = MultiMediaExtractionResult(
                sourceUrl = url,
                platform = platform,
                title = PlatformDetector.cleanTitleFromFileName(url.substringAfterLast('/'))
                    .ifBlank { "Imagen ${platform.displayName}" },
                author = platform.displayName,
                items = listOf(
                    SelectableMediaItem(
                        id = "img_0",
                        type = MediaItemType.IMAGE,
                        downloadUrl = url,
                        thumbnailUrl = url,
                        mimeType = mime,
                        platform = platform,
                        cookieHeader = cookieStore.getHttpCookieHeader(platform)
                    )
                )
            )
            return@withContext MultiMediaOutcome.Success(result)
        }

        return@withContext when (platform) {
            MediaPlatform.X_TWITTER -> extractFromXTwitter(url)
            MediaPlatform.INSTAGRAM -> extractFromInstagram(url)
            MediaPlatform.TIKTOK -> extractTikTokSlideshow(url)
            MediaPlatform.YOUTUBE, MediaPlatform.OTHER -> MultiMediaOutcome.NotMultiMedia
        }
    }

    suspend fun downloadImageItem(
        item: SelectableMediaItem,
        fallbackTitle: String,
        outputDir: File,
        processId: String,
        onProgress: (DownloadProgress) -> Unit
    ): EngineDownloadResult = withContext(Dispatchers.IO) {
        return@withContext try {
            if (!outputDir.exists()) outputDir.mkdirs()

            val baseTitle = (item.title ?: fallbackTitle)
                .replace(Regex("""[\\/:*?"<>|]"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
                .take(72)
                .ifEmpty { "imagen_${System.currentTimeMillis()}" }

            val tempFile = File(outputDir, "${baseTitle}_${item.id}.imgtmp")
            val headers = buildMap {
                put("User-Agent", MOBILE_UA)
                item.cookieHeader?.let { put("Cookie", it) }
                when (item.platform) {
                    MediaPlatform.TIKTOK -> put("Referer", "https://www.tiktok.com/")
                    MediaPlatform.INSTAGRAM -> put("Referer", "https://www.instagram.com/")
                    MediaPlatform.X_TWITTER -> put("Referer", "https://x.com/")
                    else -> Unit
                }
            }

            downloader.downloadToFile(
                url = item.downloadUrl,
                outputFile = tempFile,
                processId = processId,
                headers = headers
            ) { read, total, speedBps ->
                val pct = if (total > 0L) {
                    ((read.toDouble() / total.toDouble()) * 98.0).toFloat().coerceIn(0f, 98f)
                } else {
                    50f
                }
                val speed = if (speedBps >= 1024 * 1024) {
                    String.format(Locale.US, "%.1f MB/s", speedBps / (1024.0 * 1024.0))
                } else {
                    String.format(Locale.US, "%.0f KB/s", (speedBps / 1024.0).coerceAtLeast(1.0))
                }
                onProgress(
                    DownloadProgress(
                        stage = DownloadStage.DOWNLOADING,
                        progressPercent = pct,
                        speedText = speed,
                        etaText = PlatformDetector.formatEta(
                            if (total > read && speedBps > 0L) (total - read) / speedBps else -1L
                        ),
                        statusDetail = "Imagen directa",
                        engineLabel = "Motor rápido"
                    )
                )
            }

            val (ext, detectedMime) = sniffImageFormat(tempFile, item.mimeType)
            val finalFile = File(outputDir, "$baseTitle.$ext")
            val uniqueFinal = if (finalFile.exists()) {
                File(outputDir, "${baseTitle}_${item.id}.$ext")
            } else {
                finalFile
            }
            if (!tempFile.renameTo(uniqueFinal)) {
                tempFile.copyTo(uniqueFinal, overwrite = true)
                tempFile.delete()
            }

            EngineDownloadResult.Success(
                file = uniqueFinal,
                mimeType = detectedMime,
                fileSizeBytes = uniqueFinal.length(),
                fullLog = "[MultiMediaExtractor] Imagen descargada directo (${uniqueFinal.name}, $detectedMime)",
                resolvedTitle = item.title ?: fallbackTitle,
                resolvedAuthor = item.author,
                resolvedThumbnailUrl = item.thumbnailUrl ?: item.downloadUrl,
                isImage = true
            )
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            if (downloader.isCancelled(processId)) {
                EngineDownloadResult.Cancelled
            } else {
                EngineDownloadResult.Error(
                    message = t.localizedMessage ?: "No se pudo descargar la imagen.",
                    fullLog = t.stackTraceToString()
                )
            }
        }
    }

    // -----------------------------------------------------------------------------------------
    // 1. X / Twitter
    // -----------------------------------------------------------------------------------------
    private fun extractFromXTwitter(rawUrl: String): MultiMediaOutcome {
        val cookieHeader = cookieStore.getHttpCookieHeader(MediaPlatform.X_TWITTER)
        val resolvedUrl = if (rawUrl.contains("t.co/", ignoreCase = true)) {
            resolveRedirectUrl(rawUrl, cookieHeader) ?: rawUrl
        } else {
            rawUrl
        }

        val tweetId = X_STATUS_REGEX.find(resolvedUrl)?.groupValues?.getOrNull(1)
            ?: return MultiMediaOutcome.NotMultiMedia

        var lastStatusCode = 0
        var sawPureTextTweet = false

        // Ruta A: API pública de Syndication con token calculado
        val token = computeSyndicationToken(tweetId)
        val syndicationUrls = listOf(
            "https://cdn.syndication.twimg.com/tweet-result?id=$tweetId&lang=es&token=$token",
            "https://cdn.syndication.twimg.com/tweet-result?id=$tweetId&token=$token"
        )
        for (synUrl in syndicationUrls) {
            val res = httpGetWithStatus(synUrl)
            lastStatusCode = res.statusCode
            val body = res.body
            if (!body.isNullOrBlank()) {
                val parsed = parseXSydicationJson(resolvedUrl, body, cookieHeader)
                if (parsed != null && parsed.items.isNotEmpty()) {
                    return MultiMediaOutcome.Success(parsed)
                }
                val root = runCatching { JSONObject(body) }.getOrNull()
                if (root != null && (root.has("text") || root.has("id_str")) &&
                    (root.optJSONArray("mediaDetails")?.length() ?: 0) == 0 &&
                    (root.optJSONObject("entities")?.optJSONArray("media")?.length() ?: 0) == 0
                ) {
                    sawPureTextTweet = true
                }
            }
        }

        // Ruta B: Petición autenticada directa a x.com / api.x.com cuando el usuario tiene cookies locales
        val hasLocalSession = !cookieHeader.isNullOrBlank()
        if (hasLocalSession) {
            val cookiesMap = parseCookieHeaderMap(cookieHeader)
            val ct0 = cookiesMap["ct0"]
            val authToken = cookiesMap["auth_token"]
            if (!ct0.isNullOrBlank() && !authToken.isNullOrBlank()) {
                val (authResult, authStatus) = fetchXAuthenticatedWithStatus(
                    resolvedUrl,
                    tweetId,
                    cookieHeader,
                    ct0
                )
                if (authStatus > 0) lastStatusCode = authStatus
                if (authResult != null && authResult.items.isNotEmpty()) {
                    return MultiMediaOutcome.Success(authResult)
                }
            }
        }

        if (sawPureTextTweet && !hasLocalSession) {
            return MultiMediaOutcome.NotMultiMedia
        }

        val diagnostic = when {
            lastStatusCode == 401 || lastStatusCode == 403 -> {
                if (hasLocalSession) {
                    "X / Twitter rechazó la consulta (HTTP $lastStatusCode · sesión expirada o limitada). Vuelve a iniciar sesión en Ajustes o usa el motor alternativo."
                } else {
                    "Inicia sesión en X / Twitter (Ajustes -> Cuentas y Cookies) para listar fotos o videos de esta publicación (HTTP $lastStatusCode)."
                }
            }
            lastStatusCode > 0 -> {
                "No se pudieron listar los archivos de X / Twitter (HTTP $lastStatusCode). Reintenta o usa el motor alternativo."
            }
            else -> {
                "No se pudieron obtener los archivos de X / Twitter. Revisa tu conexión o inicia sesión en Ajustes."
            }
        }

        return MultiMediaOutcome.RequiresLogin(
            platform = MediaPlatform.X_TWITTER,
            message = diagnostic,
            isAuthIssue = !hasLocalSession || lastStatusCode == 401 || lastStatusCode == 403
        )
    }

    private fun fetchXAuthenticatedWithStatus(
        sourceUrl: String,
        tweetId: String,
        cookieHeader: String,
        ct0: String
    ): Pair<MultiMediaExtractionResult?, Int> {
        val result = fetchXAuthenticated(sourceUrl, tweetId, cookieHeader, ct0)
        return result to (if (result != null) 200 else 0)
    }

    private fun fetchXAuthenticated(
        sourceUrl: String,
        tweetId: String,
        cookieHeader: String,
        ct0: String
    ): MultiMediaExtractionResult? {
        val variables = JSONObject().apply {
            put("tweetId", tweetId)
            put("withCommunity", false)
            put("includePromotedContent", false)
            put("withVoice", false)
        }.toString()
        val features = JSONObject().apply {
            put("creator_subscriptions_tweet_preview_api_enabled", true)
            put("tweetypie_unmention_optimization_enabled", true)
            put("responsive_web_edit_tweet_api_enabled", true)
            put("graphql_is_translatable_rweb_tweet_is_translatable_enabled", true)
            put("view_counts_everywhere_api_enabled", true)
            put("longform_notetweets_consumption_enabled", true)
            put("responsive_web_twitter_article_tweet_consumption_enabled", false)
            put("tweet_awards_web_tipping_enabled", false)
            put("responsive_web_graphql_exclude_directive_enabled", true)
            put("verified_phone_label_enabled", false)
            put("freedom_of_speech_not_reach_fetch_enabled", true)
            put("standardized_nudges_misinfo", true)
            put("responsive_web_graphql_skip_user_profile_image_extensions_enabled", false)
            put("responsive_web_graphql_timeline_navigation_enabled", true)
            put("responsive_web_enhance_cards_enabled", false)
        }.toString()

        val encodedVars = URLEncoder.encode(variables, "UTF-8")
        val encodedFeatures = URLEncoder.encode(features, "UTF-8")
        val graphqlUrl =
            "https://x.com/i/api/graphql/zAz9764BcLZOJ0JU2wpo1A/TweetResultByRestId?variables=$encodedVars&features=$encodedFeatures"

        val graphqlBody = httpGetText(
            url = graphqlUrl,
            extraHeaders = mapOf(
                "Authorization" to X_PUBLIC_BEARER,
                "Cookie" to cookieHeader,
                "x-csrf-token" to ct0,
                "x-twitter-auth-type" to "OAuth2Session",
                "x-twitter-active-user" to "yes",
                "Referer" to "https://x.com/"
            )
        )
        if (!graphqlBody.isNullOrBlank()) {
            parseXGraphQlJson(sourceUrl, graphqlBody, cookieHeader)?.let { return it }
        }

        val restUrl =
            "https://api.x.com/1.1/statuses/show.json?id=$tweetId&include_entities=true&tweet_mode=extended"
        val restBody = httpGetText(
            url = restUrl,
            extraHeaders = mapOf(
                "Authorization" to X_PUBLIC_BEARER,
                "Cookie" to cookieHeader,
                "x-csrf-token" to ct0,
                "x-twitter-auth-type" to "OAuth2Session",
                "Referer" to "https://x.com/"
            )
        )
        if (!restBody.isNullOrBlank()) {
            parseXLegacyTweetJson(sourceUrl, restBody, cookieHeader)?.let { return it }
        }

        return null
    }

    private fun parseXSydicationJson(
        sourceUrl: String,
        rawJson: String,
        cookieHeader: String?
    ): MultiMediaExtractionResult? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val text = root.optString("text").trim()
        val userObj = root.optJSONObject("user")
        val authorName = userObj?.optString("name")?.trim()?.ifEmpty { null }
            ?: userObj?.optString("screen_name")?.trim()?.ifEmpty { null }
            ?: "X / Twitter"
        val title = text.ifEmpty { "Publicación de $authorName" }

        val items = mutableListOf<SelectableMediaItem>()
        val mediaArray = root.optJSONArray("mediaDetails")
        if (mediaArray != null) {
            parseXMediaArray(mediaArray, sourceUrl, title, authorName, cookieHeader, items)
        }

        // Algunos JSON de syndication incluyen únicamente `photos` si no hay video
        if (items.isEmpty()) {
            val photosArray = root.optJSONArray("photos")
            if (photosArray != null) {
                for (i in 0 until photosArray.length()) {
                    val photo = photosArray.optJSONObject(i) ?: continue
                    val rawPhotoUrl = photo.optString("url").trim().takeIf { it.startsWith("http") } ?: continue
                    val orig = upgradeXPhotoUrl(rawPhotoUrl)
                    items.add(
                        SelectableMediaItem(
                            id = "x_photo_$i",
                            type = MediaItemType.IMAGE,
                            downloadUrl = orig,
                            thumbnailUrl = rawPhotoUrl,
                            mimeType = guessImageMimeFromUrl(orig),
                            title = title,
                            author = authorName,
                            platform = MediaPlatform.X_TWITTER,
                            cookieHeader = cookieHeader
                        )
                    )
                }
            }
        }

        if (items.isEmpty()) return null
        return MultiMediaExtractionResult(
            sourceUrl = sourceUrl,
            platform = MediaPlatform.X_TWITTER,
            title = title,
            author = authorName,
            items = items
        )
    }

    private fun parseXGraphQlJson(
        sourceUrl: String,
        rawJson: String,
        cookieHeader: String
    ): MultiMediaExtractionResult? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val resultObj = root.optJSONObject("data")
            ?.optJSONObject("tweetResult")
            ?.optJSONObject("result")
            ?: return null
        val tweetObj = resultObj.optJSONObject("tweet") ?: resultObj
        val legacy = tweetObj.optJSONObject("legacy") ?: return null
        val userLegacy = tweetObj.optJSONObject("core")
            ?.optJSONObject("user_results")
            ?.optJSONObject("result")
            ?.optJSONObject("legacy")
        val author = userLegacy?.optString("name")?.trim()?.ifEmpty { null }
            ?: userLegacy?.optString("screen_name")?.trim()?.ifEmpty { null }
            ?: "X / Twitter"
        val title = legacy.optString("full_text").trim().ifEmpty { "Publicación de $author" }
        val mediaArray = legacy.optJSONObject("extended_entities")?.optJSONArray("media")
            ?: return null

        val items = mutableListOf<SelectableMediaItem>()
        parseXMediaArray(mediaArray, sourceUrl, title, author, cookieHeader, items)
        if (items.isEmpty()) return null

        return MultiMediaExtractionResult(
            sourceUrl = sourceUrl,
            platform = MediaPlatform.X_TWITTER,
            title = title,
            author = author,
            items = items
        )
    }

    private fun parseXLegacyTweetJson(
        sourceUrl: String,
        rawJson: String,
        cookieHeader: String
    ): MultiMediaExtractionResult? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val userObj = root.optJSONObject("user")
        val author = userObj?.optString("name")?.trim()?.ifEmpty { null }
            ?: userObj?.optString("screen_name")?.trim()?.ifEmpty { null }
            ?: "X / Twitter"
        val title = root.optString("full_text").trim()
            .ifEmpty { root.optString("text").trim() }
            .ifEmpty { "Publicación de $author" }
        val mediaArray = root.optJSONObject("extended_entities")?.optJSONArray("media")
            ?: return null

        val items = mutableListOf<SelectableMediaItem>()
        parseXMediaArray(mediaArray, sourceUrl, title, author, cookieHeader, items)
        if (items.isEmpty()) return null

        return MultiMediaExtractionResult(
            sourceUrl = sourceUrl,
            platform = MediaPlatform.X_TWITTER,
            title = title,
            author = author,
            items = items
        )
    }

    private fun parseXMediaArray(
        mediaArray: JSONArray,
        sourceUrl: String,
        title: String,
        authorName: String,
        cookieHeader: String?,
        outItems: MutableList<SelectableMediaItem>
    ) {
        for (i in 0 until mediaArray.length()) {
            val media = mediaArray.optJSONObject(i) ?: continue
            val typeStr = media.optString("type").lowercase(Locale.ROOT)
            val thumb = media.optString("media_url_https").trim().ifEmpty { null }

            when (typeStr) {
                "photo" -> {
                    val origUrl = thumb?.let { upgradeXPhotoUrl(it) } ?: continue
                    outItems.add(
                        SelectableMediaItem(
                            id = "x_photo_$i",
                            type = MediaItemType.IMAGE,
                            downloadUrl = origUrl,
                            thumbnailUrl = thumb,
                            mimeType = guessImageMimeFromUrl(origUrl),
                            title = title,
                            author = authorName,
                            platform = MediaPlatform.X_TWITTER,
                            cookieHeader = cookieHeader
                        )
                    )
                }

                "video", "animated_gif" -> {
                    val videoInfo = media.optJSONObject("video_info")
                    val durationMs = videoInfo?.optLong("duration_millis", 0L) ?: 0L
                    val variants = videoInfo?.optJSONArray("variants")
                    var bestBitrate = -1L
                    var bestMp4Url: String? = null
                    if (variants != null) {
                        for (v in 0 until variants.length()) {
                            val variant = variants.optJSONObject(v) ?: continue
                            val contentType = variant.optString("content_type")
                            val url = variant.optString("url").trim()
                            if (contentType.equals("video/mp4", ignoreCase = true) && url.startsWith("http")) {
                                val bitrate = variant.optLong("bitrate", 0L)
                                if (bitrate >= bestBitrate) {
                                    bestBitrate = bitrate
                                    bestMp4Url = url
                                }
                            }
                        }
                    }
                    val targetUrl = bestMp4Url ?: sourceUrl
                    val durLabel = if (durationMs > 0L) {
                        PlatformDetector.formatDuration((durationMs / 1000L).toInt())
                    } else null
                    outItems.add(
                        SelectableMediaItem(
                            id = "x_vid_$i",
                            type = MediaItemType.VIDEO,
                            downloadUrl = targetUrl,
                            thumbnailUrl = thumb,
                            mimeType = "video/mp4",
                            durationLabel = durLabel,
                            title = title,
                            author = authorName,
                            platform = MediaPlatform.X_TWITTER,
                            cookieHeader = cookieHeader
                        )
                    )
                }
            }
        }
    }

    // -----------------------------------------------------------------------------------------
    // 2. Instagram
    // -----------------------------------------------------------------------------------------
    private fun extractFromInstagram(rawUrl: String): MultiMediaOutcome {
        val cookieHeader = cookieStore.getHttpCookieHeader(MediaPlatform.INSTAGRAM)
        val initialMatch = IG_SHORTCODE_REGEX.find(rawUrl)
        // Sigue redirecciones HTTP primero (ej. instagram.com/share/...) si aún no tiene shortcode
        val resolvedUrl = if (initialMatch == null || rawUrl.contains("/share/", ignoreCase = true) ||
            rawUrl.contains("instagr.am", ignoreCase = true)
        ) {
            resolveRedirectUrl(rawUrl, cookieHeader) ?: rawUrl
        } else {
            rawUrl
        }

        val match = IG_SHORTCODE_REGEX.find(resolvedUrl) ?: initialMatch
        val kind = match?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT) ?: "p"
        val shortcode = match?.groupValues?.getOrNull(2) ?: return MultiMediaOutcome.NotMultiMedia

        val mediaId = shortcodeToMediaId(shortcode)
        val mediaIdStr = if (mediaId > BigInteger.ZERO) mediaId.toString() else null
        val cookiesMap = cookieHeader?.let(::parseCookieHeaderMap).orEmpty()
        val csrf = cookiesMap["csrftoken"].orEmpty()
        val hasSessionId = !cookiesMap["sessionid"].isNullOrBlank()
        val hasCsrf = csrf.isNotBlank()
        val cookieDiag = "sessionid=${if (hasSessionId) "SÍ" else "NO"}, csrftoken=${if (hasCsrf) "SÍ" else "NO"}"
        var lastStatusCode = 0
        var sawAuthRequired = false
        var diagnosticReason: String? = null

        val webAjaxHeaders = buildMap {
            put("User-Agent", MOBILE_UA)
            put("Accept", "*/*")
            put("Referer", "https://www.instagram.com/$kind/$shortcode/")
            put("X-IG-App-ID", IG_APP_ID)
            put("X-ASBD-ID", "129477")
            put("X-IG-WWW-Claim", "0")
            put("X-Requested-With", "XMLHttpRequest")
            put("Sec-Fetch-Site", "same-origin")
            put("Sec-Fetch-Mode", "cors")
            put("Sec-Fetch-Dest", "empty")
            if (!cookieHeader.isNullOrBlank()) put("Cookie", cookieHeader)
            if (csrf.isNotBlank()) put("X-CSRFToken", csrf)
        }

        // Intento 1: API Web con followRedirects(false) y validación estricta de JSON
        if (mediaIdStr != null) {
            val webInfoUrl = "https://www.instagram.com/api/v1/media/$mediaIdStr/info/"
            val res1 = httpGetWithStatus(
                url = webInfoUrl,
                extraHeaders = webAjaxHeaders,
                followRedirects = false
            )
            lastStatusCode = res1.statusCode
            Log.i(TAG, "[Instagram 1] /api/v1/media/$mediaIdStr/info/ -> HTTP ${res1.statusCode} (${res1.contentType ?: "sin CT"})")
            when {
                res1.isLoginRedirect || res1.statusCode == 401 || res1.statusCode == 403 -> {
                    sawAuthRequired = true
                    diagnosticReason = "Sesión de Instagram expirada o cookie faltante (HTTP ${res1.statusCode}; $cookieDiag)"
                }
                res1.isLoginHtml -> {
                    sawAuthRequired = true
                    diagnosticReason = "Instagram devolvió HTML de login; $cookieDiag"
                }
                !res1.body.isNullOrBlank() && res1.isJsonResponse -> {
                    parseInstagramRecursiveJson(resolvedUrl, res1.body, cookieHeader)?.let { result ->
                        return resolveInstagramOutcome(result)
                    }
                    diagnosticReason = "API Web JSON sin medios detectables ($cookieDiag)"
                }
                res1.statusCode == 200 -> {
                    diagnosticReason = "API Web devolvió ${res1.contentType ?: "HTML"} en lugar de JSON ($cookieDiag)"
                }
            }
        }

        // Intento 2: HTML autenticado del post con bloques <script type="application/json" data-sjs>
        val postPageUrl = "https://www.instagram.com/$kind/$shortcode/"
        val htmlRes = httpGetWithStatus(
            url = postPageUrl,
            extraHeaders = buildMap {
                put("User-Agent", MOBILE_UA)
                put("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                put("Referer", "https://www.instagram.com/")
                if (!cookieHeader.isNullOrBlank()) put("Cookie", cookieHeader)
            },
            followRedirects = true
        )
        if (htmlRes.statusCode != 0) lastStatusCode = htmlRes.statusCode
        Log.i(TAG, "[Instagram 2] HTML /$kind/$shortcode/ -> HTTP ${htmlRes.statusCode} (${htmlRes.finalUrl})")
        if (htmlRes.isLoginRedirect) {
            sawAuthRequired = true
            diagnosticReason = "Instagram redirigió a /accounts/login/; $cookieDiag"
        } else if (!htmlRes.body.isNullOrBlank()) {
            parseInstagramHtmlScripts(resolvedUrl, htmlRes.body, cookieHeader)?.let { result ->
                return resolveInstagramOutcome(result)
            }
            if (htmlRes.isLoginHtml) {
                sawAuthRequired = true
                diagnosticReason = "Instagram devolvió HTML de login; $cookieDiag"
            } else {
                diagnosticReason = "No se halló JSON de medios en el HTML del post ($cookieDiag)"
            }
        }

        // Intento 3: API móvil (i.instagram.com) con followRedirects(false)
        if (mediaIdStr != null) {
            val mobileInfoUrl = "https://i.instagram.com/api/v1/media/$mediaIdStr/info/"
            val res3 = httpGetWithStatus(
                url = mobileInfoUrl,
                extraHeaders = buildMap {
                    put("User-Agent", IG_ANDROID_UA)
                    put("Accept", "*/*")
                    put("Referer", "https://www.instagram.com/$kind/$shortcode/")
                    put("X-IG-App-ID", IG_APP_ID)
                    if (!cookieHeader.isNullOrBlank()) put("Cookie", cookieHeader)
                    if (csrf.isNotBlank()) put("X-CSRFToken", csrf)
                },
                followRedirects = false
            )
            if (res3.statusCode != 0) lastStatusCode = res3.statusCode
            Log.i(TAG, "[Instagram 3] i.instagram.com -> HTTP ${res3.statusCode} (${res3.contentType ?: "sin CT"})")
            when {
                res3.isLoginRedirect || res3.statusCode == 401 || res3.statusCode == 403 ||
                    res3.rawErrorBody?.contains("login_required", ignoreCase = true) == true -> {
                    sawAuthRequired = true
                    diagnosticReason = "Sesión de Instagram expirada o cookie faltante (i.instagram HTTP ${res3.statusCode}; $cookieDiag)"
                }
                res3.isLoginHtml -> {
                    sawAuthRequired = true
                    diagnosticReason = "Instagram devolvió HTML de login; $cookieDiag"
                }
                !res3.body.isNullOrBlank() && res3.isJsonResponse -> {
                    parseInstagramRecursiveJson(resolvedUrl, res3.body, cookieHeader)?.let { result ->
                        return resolveInstagramOutcome(result)
                    }
                }
            }
        }

        // Intento 4: Embed público /p/{shortcode}/embed/captioned/ (gql_data / edge_sidecar_to_children)
        val embedRes = httpGetWithStatus(
            url = "https://www.instagram.com/p/$shortcode/embed/captioned/",
            extraHeaders = buildMap {
                put("User-Agent", MOBILE_UA)
                put("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                put("Referer", "https://www.instagram.com/")
                if (!cookieHeader.isNullOrBlank()) put("Cookie", cookieHeader)
            },
            followRedirects = true
        )
        if (embedRes.statusCode != 0) lastStatusCode = embedRes.statusCode
        Log.i(TAG, "[Instagram 4] /p/$shortcode/embed/captioned/ -> HTTP ${embedRes.statusCode}")
        if (embedRes.isLoginRedirect || embedRes.statusCode == 401 || embedRes.statusCode == 403) {
            sawAuthRequired = true
        }
        val embedHtml = embedRes.body
        if (!embedHtml.isNullOrBlank()) {
            val normalizedEmbed = embedHtml
                .replace("""\/""", "/")
                .replace("""\u0026""", "&")
            parseInstagramEmbedHtml(resolvedUrl, normalizedEmbed, cookieHeader)?.let { result ->
                return resolveInstagramOutcome(result)
            }
            if ((normalizedEmbed.contains("login_and_signup_page", ignoreCase = true) ||
                    normalizedEmbed.contains("accounts/login", ignoreCase = true)) &&
                !normalizedEmbed.contains("EmbeddedMediaImage")
            ) {
                sawAuthRequired = true
                if (diagnosticReason == null) {
                    diagnosticReason = "Instagram devolvió HTML de login en embed; $cookieDiag"
                }
            }
        }

        val httpDiag = if (lastStatusCode > 0 && lastStatusCode != 200) "HTTP $lastStatusCode" else cookieDiag
        val message = when {
            cookieHeader.isNullOrBlank() && diagnosticReason == null ->
                "Sin sesión de Instagram ($httpDiag). Inicia sesión en Ajustes -> Cuentas y Cookies para listar fotos y videos."
            !diagnosticReason.isNullOrBlank() ->
                diagnosticReason
            sawAuthRequired ->
                "Sesión de Instagram expirada o cookie faltante ($httpDiag). Revisa tu sesión en Ajustes."
            else ->
                "No se halló JSON de medios en Instagram ($httpDiag)."
        }
        return MultiMediaOutcome.RequiresLogin(
            platform = MediaPlatform.INSTAGRAM,
            message = message,
            isAuthIssue = !hasSessionId || sawAuthRequired
        )
    }

    private fun resolveInstagramOutcome(
        result: MultiMediaExtractionResult
    ): MultiMediaOutcome {
        if (result.items.isEmpty()) return MultiMediaOutcome.NotMultiMedia
        if (result.items.size == 1 && result.items.first().type == MediaItemType.VIDEO) {
            return MultiMediaOutcome.Success(result, treatAsSingleVideo = true)
        }
        return MultiMediaOutcome.Success(result, treatAsSingleVideo = false)
    }

    private fun parseInstagramEmbedHtml(
        sourceUrl: String,
        html: String,
        cookieHeader: String?
    ): MultiMediaExtractionResult? {
        // 0. Buscar bloques JSON incrustados (<script type="application/json"> / gql_data) recursivamente
        parseInstagramHtmlScripts(sourceUrl, html, cookieHeader)?.let { return it }

        val gqlIdx = html.indexOf("\"gql_data\"")
        if (gqlIdx >= 0) {
            val braceStart = html.indexOf('{', gqlIdx)
            extractBalancedJsonObject(html, braceStart)?.let { subJson ->
                parseInstagramRecursiveJson(sourceUrl, subJson, cookieHeader)?.let { return it }
            }
        }

        // 1. Buscar JSON embebido context / shortcode_media dentro del embed HTML
        val jsonBlockMatch = IG_EMBED_CONTEXT_REGEX.find(html)
        if (jsonBlockMatch != null) {
            val escapedOrRaw = jsonBlockMatch.groupValues[1]
            parseInstagramRecursiveJson(sourceUrl, escapedOrRaw, cookieHeader)?.let { return it }
        }

        val shortcodeIdx = html.indexOf("\"shortcode_media\"")
        if (shortcodeIdx >= 0) {
            val braceStart = html.indexOf('{', shortcodeIdx)
            extractBalancedJsonObject(html, braceStart)?.let { subJson ->
                val wrapped = """{"shortcode_media":$subJson}"""
                parseInstagramRecursiveJson(sourceUrl, wrapped, cookieHeader)?.let { return it }
            }
        }

        // 2. Buscar imagen principal `EmbeddedMediaImage` + título/autor del embed captioned
        val embedImg = IG_EMBED_IMAGE_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?.let(::unescapeHtml)
            ?.trim()
            ?.takeIf { it.startsWith("http") }

        val embedVid = IG_EMBED_VIDEO_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?.let(::unescapeHtml)
            ?.trim()
            ?.takeIf { it.startsWith("http") }

        if (embedVid != null) {
            return MultiMediaExtractionResult(
                sourceUrl = sourceUrl,
                platform = MediaPlatform.INSTAGRAM,
                title = extractIgEmbedCaption(html) ?: "Video de Instagram",
                author = extractIgEmbedAuthor(html) ?: "Instagram",
                items = listOf(
                    SelectableMediaItem(
                        id = "ig_embed_vid_0",
                        type = MediaItemType.VIDEO,
                        downloadUrl = embedVid,
                        thumbnailUrl = embedImg,
                        mimeType = "video/mp4",
                        title = extractIgEmbedCaption(html) ?: "Video de Instagram",
                        author = extractIgEmbedAuthor(html) ?: "Instagram",
                        platform = MediaPlatform.INSTAGRAM,
                        cookieHeader = cookieHeader
                    )
                )
            )
        }

        if (embedImg != null) {
            val title = extractIgEmbedCaption(html) ?: "Foto de Instagram"
            val author = extractIgEmbedAuthor(html) ?: "Instagram"
            return MultiMediaExtractionResult(
                sourceUrl = sourceUrl,
                platform = MediaPlatform.INSTAGRAM,
                title = title,
                author = author,
                items = listOf(
                    SelectableMediaItem(
                        id = "ig_embed_img_0",
                        type = MediaItemType.IMAGE,
                        downloadUrl = embedImg,
                        thumbnailUrl = embedImg,
                        mimeType = guessImageMimeFromUrl(embedImg),
                        title = title,
                        author = author,
                        platform = MediaPlatform.INSTAGRAM,
                        cookieHeader = cookieHeader
                    )
                )
            )
        }

        return null
    }

    private fun extractIgEmbedCaption(html: String): String? {
        return IG_EMBED_CAPTION_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?.replace(Regex("<[^>]+>"), " ")
            ?.let(::unescapeHtml)
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            ?.takeIf { it.isNotBlank() }
    }

    private fun extractIgEmbedAuthor(html: String): String? {
        return IG_EMBED_AUTHOR_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?.let(::unescapeHtml)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
    }

    // -----------------------------------------------------------------------------------------
    // 3. TikTok Slideshow (imagePost.images + música de fondo)
    // -----------------------------------------------------------------------------------------
    private fun extractTikTokSlideshow(rawUrl: String): MultiMediaOutcome {
        val cookieJar = InMemoryCookieJar()
        val tikTokClient = quickClient.newBuilder()
            .cookieJar(cookieJar)
            .build()

        val req = Request.Builder()
            .url(rawUrl)
            .get()
            .header("User-Agent", MOBILE_UA)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
            .build()

        val html = runCatching {
            tikTokClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) null else res.body.string()
            }
        }.getOrNull() ?: return MultiMediaOutcome.NotMultiMedia

        val jsonText = TIKTOK_UNIVERSAL_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?: return MultiMediaOutcome.NotMultiMedia
        val root = runCatching { JSONObject(jsonText) }.getOrNull()
            ?: return MultiMediaOutcome.NotMultiMedia
        val itemStruct = root.optJSONObject("__DEFAULT_SCOPE__")
            ?.optJSONObject("webapp.video-detail")
            ?.optJSONObject("itemInfo")
            ?.optJSONObject("itemStruct")
            ?: return MultiMediaOutcome.NotMultiMedia

        val imagePost = itemStruct.optJSONObject("imagePost") ?: return MultiMediaOutcome.NotMultiMedia
        val imagesArray = imagePost.optJSONArray("images") ?: return MultiMediaOutcome.NotMultiMedia
        if (imagesArray.length() == 0) return MultiMediaOutcome.NotMultiMedia

        val title = itemStruct.optString("desc").trim().ifEmpty { "Fotos de TikTok" }
        val authorObj = itemStruct.optJSONObject("author")
        val author = authorObj?.optString("nickname")?.trim()?.ifEmpty { null }
            ?: authorObj?.optString("uniqueId")?.trim()?.ifEmpty { null }
            ?: "TikTok"
        val cookieHeader = cookieJar.cookieHeader()

        val musicObj = itemStruct.optJSONObject("music")
        val musicUrl = musicObj?.optString("playUrl")?.trim()?.takeIf { it.startsWith("http") }
        val musicTitle = musicObj?.optString("title")?.trim()?.ifEmpty { null }

        val items = mutableListOf<SelectableMediaItem>()
        for (i in 0 until imagesArray.length()) {
            val imgObj = imagesArray.optJSONObject(i) ?: continue
            val urlList = imgObj.optJSONObject("imageURL")?.optJSONArray("urlList") ?: continue
            val imgUrl = (0 until urlList.length())
                .mapNotNull { urlList.optString(it).takeIf { u -> u.startsWith("http") } }
                .firstOrNull() ?: continue
            items.add(
                SelectableMediaItem(
                    id = "tt_img_$i",
                    type = MediaItemType.IMAGE,
                    downloadUrl = imgUrl,
                    thumbnailUrl = imgUrl,
                    mimeType = guessImageMimeFromUrl(imgUrl),
                    title = title,
                    author = author,
                    platform = MediaPlatform.TIKTOK,
                    cookieHeader = cookieHeader
                )
            )
        }

        if (items.isEmpty()) return MultiMediaOutcome.NotMultiMedia
        return MultiMediaOutcome.Success(
            MultiMediaExtractionResult(
                sourceUrl = rawUrl,
                platform = MediaPlatform.TIKTOK,
                title = title,
                author = author,
                items = items,
                backgroundAudioUrl = musicUrl,
                backgroundAudioTitle = musicTitle
            )
        )
    }

    // -----------------------------------------------------------------------------------------
    // Helpers HTTP / Regex / Formato
    // -----------------------------------------------------------------------------------------
    private data class HttpTextResponse(
        val statusCode: Int,
        val finalUrl: String,
        val body: String?,
        val rawErrorBody: String? = null,
        val contentType: String? = null,
        val locationHeader: String? = null
    ) {
        val isJsonResponse: Boolean
            get() {
                val ct = contentType?.lowercase(Locale.ROOT).orEmpty()
                val trimmed = body?.trimStart().orEmpty()
                return ct.contains("application/json") ||
                    ct.contains("text/javascript") ||
                    trimmed.startsWith("{") ||
                    trimmed.startsWith("[")
            }

        val isLoginRedirect: Boolean
            get() {
                val loc = locationHeader?.lowercase(Locale.ROOT).orEmpty()
                val fin = finalUrl.lowercase(Locale.ROOT)
                return (statusCode in 300..399 && loc.contains("/accounts/login")) ||
                    fin.contains("/accounts/login")
            }

        val isLoginHtml: Boolean
            get() {
                val trimmed = body?.trimStart().orEmpty()
                val ct = contentType?.lowercase(Locale.ROOT).orEmpty()
                val looksHtml = ct.contains("text/html") || trimmed.startsWith("<")
                if (!looksHtml) return false
                return trimmed.contains("accounts/login", ignoreCase = true) ||
                    trimmed.contains("login_and_signup_page", ignoreCase = true) ||
                    trimmed.contains("\"login_required\"", ignoreCase = true)
            }
    }

    private fun httpGetWithStatus(
        url: String,
        extraHeaders: Map<String, String> = emptyMap(),
        followRedirects: Boolean = true
    ): HttpTextResponse {
        val req = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", MOBILE_UA)
            .header("Accept", "application/json, text/html;q=0.9, */*;q=0.8")
            .header("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
            .apply {
                extraHeaders.forEach { (k, v) -> header(k, v) }
            }
            .build()
        val clientToUse = if (followRedirects) quickClient else noRedirectClient
        return runCatching {
            clientToUse.newCall(req).execute().use { res ->
                val rawBody = runCatching { res.body.string() }.getOrNull()
                HttpTextResponse(
                    statusCode = res.code,
                    finalUrl = res.request.url.toString(),
                    body = if (res.isSuccessful) rawBody else null,
                    rawErrorBody = if (!res.isSuccessful) rawBody else null,
                    contentType = res.header("Content-Type"),
                    locationHeader = res.header("Location")
                )
            }
        }.onFailure { err ->
            Log.w(TAG, "HTTP falló para $url: ${err.message}")
        }.getOrDefault(HttpTextResponse(statusCode = 0, finalUrl = url, body = null, rawErrorBody = null))
    }

    private fun httpGetText(
        url: String,
        extraHeaders: Map<String, String> = emptyMap()
    ): String? = httpGetWithStatus(url, extraHeaders).body

    private fun resolveRedirectUrl(url: String, cookieHeader: String?): String? {
        val req = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", MOBILE_UA)
            .apply {
                cookieHeader?.let { header("Cookie", it) }
            }
            .build()
        return runCatching {
            quickClient.newCall(req).execute().use { res ->
                res.request.url.toString()
            }
        }.getOrNull()
    }

    private fun probeIsDirectImage(url: String): Boolean {
        val req = Request.Builder()
            .url(url)
            .head()
            .header("User-Agent", MOBILE_UA)
            .build()
        return runCatching {
            quickClient.newCall(req).execute().use { res ->
                res.isSuccessful && res.header("Content-Type")?.startsWith("image/", ignoreCase = true) == true
            }
        }.getOrDefault(false)
    }

    private fun parseCookieHeaderMap(header: String): Map<String, String> {
        val map = linkedMapOf<String, String>()
        header.split(';').forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val key = pair.substring(0, idx).trim()
                val value = pair.substring(idx + 1).trim()
                if (key.isNotEmpty() && value.isNotEmpty()) {
                    map[key] = value
                }
            }
        }
        return map
    }

    private fun computeSyndicationToken(tweetId: String): String {
        val num = tweetId.toDoubleOrNull() ?: return "1"
        val value = (num / 1e15) * Math.PI
        val intPart = value.toLong()
        var frac = value - intPart.toDouble()
        val sb = StringBuilder()
        if (intPart > 0L) {
            sb.append(intPart.toString(36))
        }
        repeat(10) {
            frac *= 36.0
            val digit = frac.toInt().coerceIn(0, 35)
            frac -= digit.toDouble()
            if (digit != 0) {
                sb.append(digit.toString(36))
            }
        }
        return sb.toString().replace("0", "").ifEmpty { "1" }
    }

    fun shortcodeToMediaId(shortcode: String): BigInteger {
        return Companion.shortcodeToMediaId(shortcode)
    }

    private fun extractBalancedJsonObject(source: String, startIndex: Int): String? {
        if (startIndex < 0 || startIndex >= source.length || source[startIndex] != '{') return null
        var depth = 0
        var inString = false
        var escaped = false
        for (i in startIndex until source.length) {
            val c = source[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (c == '\\' && inString) {
                escaped = true
                continue
            }
            if (c == '"') {
                inString = !inString
                continue
            }
            if (!inString) {
                if (c == '{') depth++
                else if (c == '}') {
                    depth--
                    if (depth == 0) {
                        return source.substring(startIndex, i + 1)
                    }
                }
            }
        }
        return null
    }

    private fun looksLikeDirectImageUrl(url: String): Boolean {
        val path = url.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
        return path.endsWith(".jpg") ||
            path.endsWith(".jpeg") ||
            path.endsWith(".png") ||
            path.endsWith(".webp") ||
            path.endsWith(".gif")
    }

    private fun upgradeXPhotoUrl(url: String): String {
        val base = url.substringBefore('?')
        val format = when {
            base.endsWith(".png", ignoreCase = true) -> "png"
            base.endsWith(".webp", ignoreCase = true) -> "webp"
            else -> "jpg"
        }
        val cleanBase = base.replace(Regex("""\.(jpg|jpeg|png|webp)$""", RegexOption.IGNORE_CASE), "")
        return "$cleanBase?format=$format&name=orig"
    }

    private fun sniffImageFormat(file: File, fallbackMime: String): Pair<String, String> {
        val header = ByteArray(12)
        val read = runCatching { file.inputStream().use { it.read(header) } }.getOrDefault(0)
        if (read >= 4) {
            if (header[0] == 0xFF.toByte() && header[1] == 0xD8.toByte()) {
                return "jpg" to "image/jpeg"
            }
            if (header[0] == 0x89.toByte() && header[1] == 0x50.toByte() &&
                header[2] == 0x4E.toByte() && header[3] == 0x47.toByte()
            ) {
                return "png" to "image/png"
            }
            if (header[0] == 'G'.code.toByte() && header[1] == 'I'.code.toByte() && header[2] == 'F'.code.toByte()) {
                return "gif" to "image/gif"
            }
            if (read >= 12 &&
                header[0] == 'R'.code.toByte() && header[1] == 'I'.code.toByte() &&
                header[8] == 'W'.code.toByte() && header[9] == 'E'.code.toByte() &&
                header[10] == 'B'.code.toByte() && header[11] == 'P'.code.toByte()
            ) {
                return "webp" to "image/webp"
            }
        }
        return when {
            fallbackMime.contains("png", ignoreCase = true) -> "png" to "image/png"
            fallbackMime.contains("webp", ignoreCase = true) -> "webp" to "image/webp"
            fallbackMime.contains("gif", ignoreCase = true) -> "gif" to "image/gif"
            else -> "jpg" to "image/jpeg"
        }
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

    companion object {
        private const val TAG = "MultiMediaExtractor"
        private const val IG_APP_ID = "936619743392459"
        private const val X_PUBLIC_BEARER =
            "Bearer AAAAAAAAAAAAAAAAAAAAANRILgAAAAAAnNwIzUejRCOuH5E6I8xnZz4puTs%3D1Zv7ttfk8LF81IUq16cHjhLTvJu4FA33AGWWjCpTnA"
        private const val MOBILE_UA =
            "Mozilla/5.0 (Linux; Android 13; Redmi Note 12S) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
        private const val IG_ANDROID_UA =
            "Instagram 275.0.0.27.98 Android (33/13; 420dpi; 1080x2400; Xiaomi; Redmi Note 12S)"

        private val X_STATUS_REGEX by lazy {
            Regex("""/(?:status|statuses)/(\d+)""", RegexOption.IGNORE_CASE)
        }
        private val IG_SHORTCODE_REGEX by lazy {
            Regex(
                """instagram\.com/(?:[^/]+/)?(p|reel|reels|tv)/([A-Za-z0-9_-]+)""",
                RegexOption.IGNORE_CASE
            )
        }
        private val IG_EMBED_CONTEXT_REGEX by lazy {
            Regex(
                """window\.__additionalDataLoaded\([^,]+,\s*(\{.*?\})\)\s*;""",
                RegexOption.DOT_MATCHES_ALL
            )
        }
        private val IG_EMBED_IMAGE_REGEX by lazy {
            Regex(
                """<img[^>]+class=["'][^"']*EmbeddedMediaImage[^"']*["'][^>]+src=["']([^"']+)["']""",
                RegexOption.IGNORE_CASE
            )
        }
        private val IG_EMBED_VIDEO_REGEX by lazy {
            Regex(
                """<video[^>]+src=["']([^"']+)["']""",
                RegexOption.IGNORE_CASE
            )
        }
        private val IG_EMBED_CAPTION_REGEX by lazy {
            Regex(
                """<div[^>]+class=["'][^"']*Caption["'][^>]*>(.*?)</div>""",
                setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
            )
        }
        private val IG_EMBED_AUTHOR_REGEX by lazy {
            Regex(
                """<a[^>]+class=["'][^"']*UsernameText["'][^>]*>([^<]+)</a>""",
                RegexOption.IGNORE_CASE
            )
        }
        private val IG_SCRIPT_JSON_REGEX by lazy {
            Regex(
                """<script\b[^>]*type=["']application/json["'][^>]*>(.*?)</script>""",
                setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
            )
        }
        private val TIKTOK_UNIVERSAL_REGEX by lazy {
            Regex(
                """<script[^>]+id=["']__UNIVERSAL_DATA_FOR_REHYDRATION__["'][^>]*>(.*?)</script>""",
                setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
            )
        }

        private const val INSTAGRAM_ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

        fun shortcodeToMediaId(shortcode: String): BigInteger {
            val clean = shortcode.filter { INSTAGRAM_ALPHABET.indexOf(it) >= 0 }.take(11)
            if (clean.isEmpty()) return BigInteger.ZERO
            var id = BigInteger.ZERO
            val base = BigInteger.valueOf(64L)
            for (ch in clean) {
                val idx = INSTAGRAM_ALPHABET.indexOf(ch)
                if (idx >= 0) {
                    id = id.multiply(base).add(BigInteger.valueOf(idx.toLong()))
                }
            }
            return id
        }

        /**
         * Extrae todos los bloques `<script type="application/json"...>` del HTML de Instagram
         * y ejecuta búsqueda recursiva en cada uno, eligiendo el bloque con más elementos de media.
         */
        fun parseInstagramHtmlScripts(
            sourceUrl: String,
            html: String,
            cookieHeader: String? = null
        ): MultiMediaExtractionResult? {
            val candidates = mutableListOf<MultiMediaExtractionResult>()
            IG_SCRIPT_JSON_REGEX.findAll(html).forEach { match ->
                val scriptContent = match.groupValues.getOrNull(1)?.trim().orEmpty()
                if (scriptContent.isNotEmpty()) {
                    parseInstagramRecursiveJson(sourceUrl, scriptContent, cookieHeader)?.let { parsed ->
                        candidates.add(parsed)
                    }
                }
            }
            return candidates.maxByOrNull { it.items.size }
        }

        /**
         * Buscador recursivo robusto sobre cualquier JSON de Instagram (`carousel_media`,
         * `xdt_api__v1__media__shortcode__web_info`, `edge_sidecar_to_children` o `shortcode_media`).
         */
        fun parseInstagramRecursiveJson(
            sourceUrl: String,
            rawJson: String,
            cookieHeader: String? = null
        ): MultiMediaExtractionResult? {
            val trimmed = rawJson.trimStart()
            val rootAny: Any = when {
                trimmed.startsWith("{") -> runCatching { JSONObject(trimmed) }.getOrNull() ?: return null
                trimmed.startsWith("[") -> runCatching { JSONArray(trimmed) }.getOrNull() ?: return null
                else -> return null
            }

            val items = mutableListOf<SelectableMediaItem>()
            val seenKeys = mutableSetOf<String>()
            val metaHolder = arrayOfNulls<String>(2) // [0]=title, [1]=author

            collectInstagramMediaRecursive(
                node = rootAny,
                inheritedTitle = null,
                inheritedAuthor = null,
                cookieHeader = cookieHeader,
                outItems = items,
                seenKeys = seenKeys,
                metaHolder = metaHolder
            )

            if (items.isEmpty()) return null
            val finalAuthor = metaHolder[1] ?: "Instagram"
            val finalTitle = metaHolder[0] ?: "Publicación de $finalAuthor"
            return MultiMediaExtractionResult(
                sourceUrl = sourceUrl,
                platform = MediaPlatform.INSTAGRAM,
                title = finalTitle,
                author = finalAuthor,
                items = items.mapIndexed { idx, item ->
                    item.copy(
                        id = "${item.id}_$idx",
                        title = item.title ?: finalTitle,
                        author = item.author ?: finalAuthor
                    )
                }
            )
        }

        private fun collectInstagramMediaRecursive(
            node: Any?,
            inheritedTitle: String?,
            inheritedAuthor: String?,
            cookieHeader: String?,
            outItems: MutableList<SelectableMediaItem>,
            seenKeys: MutableSet<String>,
            metaHolder: Array<String?>
        ) {
            when (node) {
                is JSONArray -> {
                    for (i in 0 until node.length()) {
                        collectInstagramMediaRecursive(
                            node.opt(i),
                            inheritedTitle,
                            inheritedAuthor,
                            cookieHeader,
                            outItems,
                            seenKeys,
                            metaHolder
                        )
                    }
                }

                is JSONObject -> {
                    val localAuthor = extractIgAuthorFromObject(node) ?: inheritedAuthor
                    val localTitle = extractIgTitleFromObject(node) ?: inheritedTitle
                    if (metaHolder[1] == null && localAuthor != null) metaHolder[1] = localAuthor
                    if (metaHolder[0] == null && localTitle != null) metaHolder[0] = localTitle

                    val effectiveAuthor = localAuthor ?: "Instagram"
                    val effectiveTitle = localTitle ?: "Publicación de $effectiveAuthor"

                    // 1. carousel_media (API v1 / Relay xdt_api__v1__media__shortcode__web_info)
                    val carousel = node.optJSONArray("carousel_media")
                    if (carousel != null && carousel.length() > 0) {
                        for (i in 0 until carousel.length()) {
                            val entry = carousel.optJSONObject(i) ?: continue
                            extractIgApiMediaEntry(
                                media = entry,
                                index = outItems.size,
                                title = effectiveTitle,
                                author = effectiveAuthor,
                                cookieHeader = cookieHeader
                            )?.let { item ->
                                val key = entry.optString("pk").takeIf { it.isNotBlank() }
                                    ?: entry.optString("id").takeIf { it.isNotBlank() }
                                    ?: item.downloadUrl
                                if (seenKeys.add(key)) {
                                    outItems.add(item)
                                }
                            }
                        }
                    }

                    // 2. edge_sidecar_to_children (GraphQL / embed)
                    val sidecar = node.optJSONObject("edge_sidecar_to_children")?.optJSONArray("edges")
                    if (sidecar != null && sidecar.length() > 0) {
                        for (i in 0 until sidecar.length()) {
                            val childNode = sidecar.optJSONObject(i)?.optJSONObject("node") ?: continue
                            extractIgSidecarNodeStatic(
                                node = childNode,
                                index = outItems.size,
                                title = effectiveTitle,
                                author = effectiveAuthor,
                                cookieHeader = cookieHeader
                            )?.let { item ->
                                val key = childNode.optString("id").takeIf { it.isNotBlank() } ?: item.downloadUrl
                                if (seenKeys.add(key)) {
                                    outItems.add(item)
                                }
                            }
                        }
                    }

                    // 3. items array (API v1 / web_info sin carousel_media o con múltiples entradas)
                    val itemsArr = node.optJSONArray("items")
                    if (itemsArr != null && itemsArr.length() > 0) {
                        for (i in 0 until itemsArr.length()) {
                            val itemObj = itemsArr.optJSONObject(i) ?: continue
                            val itemAuthor = extractIgAuthorFromObject(itemObj) ?: effectiveAuthor
                            val itemTitle = extractIgTitleFromObject(itemObj) ?: effectiveTitle
                            if (metaHolder[1] == null && itemAuthor != "Instagram") metaHolder[1] = itemAuthor
                            if (metaHolder[0] == null && !itemTitle.startsWith("Publicación de ")) metaHolder[0] = itemTitle

                            val innerCarousel = itemObj.optJSONArray("carousel_media")
                            if (innerCarousel != null && innerCarousel.length() > 0) {
                                collectInstagramMediaRecursive(
                                    itemObj,
                                    itemTitle,
                                    itemAuthor,
                                    cookieHeader,
                                    outItems,
                                    seenKeys,
                                    metaHolder
                                )
                            } else {
                                extractIgApiMediaEntry(
                                    media = itemObj,
                                    index = outItems.size,
                                    title = itemTitle,
                                    author = itemAuthor,
                                    cookieHeader = cookieHeader
                                )?.let { entry ->
                                    val key = itemObj.optString("pk").takeIf { it.isNotBlank() }
                                        ?: itemObj.optString("id").takeIf { it.isNotBlank() }
                                        ?: entry.downloadUrl
                                    if (seenKeys.add(key)) {
                                        outItems.add(entry)
                                    }
                                }
                            }
                        }
                    }

                    // 4. Recurse into remaining fields
                    val keys = node.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        if (key == "carousel_media" || key == "edge_sidecar_to_children" || key == "items") {
                            continue
                        }
                        val child = node.opt(key)
                        if (child is JSONObject || child is JSONArray) {
                            collectInstagramMediaRecursive(
                                child,
                                localTitle,
                                localAuthor,
                                cookieHeader,
                                outItems,
                                seenKeys,
                                metaHolder
                            )
                        }
                    }

                    // 5. Fallback para nodo único shortcode_media sin sidecar
                    if (outItems.isEmpty() && (node.has("display_url") || node.has("video_url"))) {
                        extractIgSidecarNodeStatic(
                            node = node,
                            index = 0,
                            title = effectiveTitle,
                            author = effectiveAuthor,
                            cookieHeader = cookieHeader
                        )?.let { single ->
                            val key = node.optString("id").takeIf { it.isNotBlank() } ?: single.downloadUrl
                            if (seenKeys.add(key)) {
                                outItems.add(single)
                            }
                        }
                    }
                }
            }
        }

        private fun extractIgAuthorFromObject(obj: JSONObject): String? {
            val userObj = obj.optJSONObject("user") ?: obj.optJSONObject("owner")
            return userObj?.optString("full_name")?.trim()?.ifEmpty { null }
                ?: userObj?.optString("username")?.trim()?.ifEmpty { null }
        }

        private fun extractIgTitleFromObject(obj: JSONObject): String? {
            val apiCaption = obj.optJSONObject("caption")?.optString("text")?.trim()?.ifEmpty { null }
            if (apiCaption != null) return apiCaption
            return obj.optJSONObject("edge_media_to_caption")
                ?.optJSONArray("edges")
                ?.optJSONObject(0)
                ?.optJSONObject("node")
                ?.optString("text")
                ?.trim()
                ?.ifEmpty { null }
        }

        fun parseInstagramApiItemsJson(
            sourceUrl: String,
            rawJson: String,
            cookieHeader: String? = null
        ): MultiMediaExtractionResult? = parseInstagramRecursiveJson(sourceUrl, rawJson, cookieHeader)

        private fun extractIgSidecarNodeStatic(
            node: JSONObject,
            index: Int,
            title: String,
            author: String,
            cookieHeader: String?
        ): SelectableMediaItem? {
            val isVideo = node.optBoolean("is_video", false)
            val videoUrl = node.optString("video_url").trim().takeIf { it.startsWith("http") }
            val displayUrl = node.optString("display_url").trim().takeIf { it.startsWith("http") }

            return if (isVideo && videoUrl != null) {
                val durSec = node.optDouble("video_duration", 0.0).toInt()
                SelectableMediaItem(
                    id = "ig_sc_vid_$index",
                    type = MediaItemType.VIDEO,
                    downloadUrl = videoUrl,
                    thumbnailUrl = displayUrl,
                    mimeType = "video/mp4",
                    durationLabel = if (durSec > 0) PlatformDetector.formatDuration(durSec) else null,
                    title = title,
                    author = author,
                    platform = MediaPlatform.INSTAGRAM,
                    cookieHeader = cookieHeader
                )
            } else if (displayUrl != null) {
                SelectableMediaItem(
                    id = "ig_sc_img_$index",
                    type = MediaItemType.IMAGE,
                    downloadUrl = displayUrl,
                    thumbnailUrl = displayUrl,
                    mimeType = guessImageMimeFromUrl(displayUrl),
                    title = title,
                    author = author,
                    platform = MediaPlatform.INSTAGRAM,
                    cookieHeader = cookieHeader
                )
            } else {
                null
            }
        }

        private fun extractIgApiMediaEntry(
            media: JSONObject,
            index: Int,
            title: String,
            author: String,
            cookieHeader: String?
        ): SelectableMediaItem? {
            val mediaType = media.optInt("media_type", 0)
            val candidates = media.optJSONObject("image_versions2")?.optJSONArray("candidates")
            val bestImageUrl = (0 until (candidates?.length() ?: 0))
                .mapNotNull { candidates?.optJSONObject(it) }
                .maxByOrNull { it.optInt("width", 0) * it.optInt("height", 0) }
                ?.optString("url")
                ?.trim()
                ?.takeIf { it.startsWith("http") }

            val videoVersions = media.optJSONArray("video_versions")
            val bestVideoUrl = (0 until (videoVersions?.length() ?: 0))
                .mapNotNull { videoVersions?.optJSONObject(it) }
                .filter { it.optString("url").trim().startsWith("http") }
                .maxByOrNull { it.optInt("width", 0) * it.optInt("height", 0) }
                ?.optString("url")
                ?.trim()

            val isVideo = when (mediaType) {
                1 -> false
                2 -> bestVideoUrl != null
                else -> bestVideoUrl != null
            }

            return if (isVideo && bestVideoUrl != null) {
                val durSec = media.optDouble("video_duration", 0.0).toInt()
                SelectableMediaItem(
                    id = "ig_vid_$index",
                    type = MediaItemType.VIDEO,
                    downloadUrl = bestVideoUrl,
                    thumbnailUrl = bestImageUrl,
                    mimeType = "video/mp4",
                    durationLabel = if (durSec > 0) PlatformDetector.formatDuration(durSec) else null,
                    title = title,
                    author = author,
                    platform = MediaPlatform.INSTAGRAM,
                    cookieHeader = cookieHeader
                )
            } else if (bestImageUrl != null) {
                SelectableMediaItem(
                    id = "ig_img_$index",
                    type = MediaItemType.IMAGE,
                    downloadUrl = bestImageUrl,
                    thumbnailUrl = bestImageUrl,
                    mimeType = guessImageMimeFromUrl(bestImageUrl),
                    title = title,
                    author = author,
                    platform = MediaPlatform.INSTAGRAM,
                    cookieHeader = cookieHeader
                )
            } else {
                null
            }
        }

        private fun guessImageMimeFromUrl(url: String): String {
            val lower = url.lowercase(Locale.ROOT)
            return when {
                lower.contains(".png") || lower.contains("format=png") -> "image/png"
                lower.contains(".webp") || lower.contains("format=webp") -> "image/webp"
                lower.contains(".gif") || lower.contains("format=gif") -> "image/gif"
                else -> "image/jpeg"
            }
        }
    }
}
