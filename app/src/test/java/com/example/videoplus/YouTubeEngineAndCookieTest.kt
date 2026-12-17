package com.example.videoplus

import com.example.videoplus.core.cookies.CookieStoreManager
import com.example.videoplus.core.engine.DownloadFormat
import com.example.videoplus.core.engine.DownloadQuality
import com.example.videoplus.core.engine.MediaPlatform
import com.example.videoplus.core.engine.VideoPlusEngine
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeEngineAndCookieTest {

    @Test
    fun warningCookiesWithRequestedFormatError_isNotClassifiedAsSessionRequired() {
        val ytDlpOutput = """
            WARNING: [youtube] Skipping client "android_vr" since it does not support cookies
            WARNING: [youtube] Skipping client "android" since it does not support cookies
            WARNING: Only images are available for download.
            ERROR: [youtube] h6sXtmQtU5Q: Requested format is not available. Use --list-formats for a list of available formats
        """.trimIndent()

        assertFalse(VideoPlusEngine.isAccessOrAuthError(ytDlpOutput))
        assertTrue(VideoPlusEngine.isFormatUnavailableError(ytDlpOutput))

        val message = VideoPlusEngine.translateFriendlyError(ytDlpOutput, MediaPlatform.YOUTUBE)
        assertFalse(message.contains("sesión", ignoreCase = true))
        assertTrue(message.contains("formato", ignoreCase = true))
    }

    @Test
    fun youtubeCookieValidation_rejectsEmptyOrVisitorOnlyCookiesAndAcceptsRealSession() {
        assertFalse(
            CookieStoreManager.hasValidSessionInNetscapeLines(
                MediaPlatform.YOUTUBE,
                emptySequence()
            )
        )

        val visitorOnlyLines = sequenceOf(
            "# Netscape HTTP Cookie File",
            ".youtube.com\tTRUE\t/\tTRUE\t1893456000\tVISITOR_INFO1_LIVE\tabc123",
            ".youtube.com\tTRUE\t/\tTRUE\t1893456000\tCONSENT\tYES+cb",
            ".youtube.com\tTRUE\t/\tTRUE\t1893456000\tYSC\txyz789"
        )
        assertFalse(
            CookieStoreManager.hasValidSessionInNetscapeLines(
                MediaPlatform.YOUTUBE,
                visitorOnlyLines
            )
        )

        val authenticatedLines = sequenceOf(
            "# Netscape HTTP Cookie File",
            ".youtube.com\tTRUE\t/\tTRUE\t1893456000\tVISITOR_INFO1_LIVE\tabc123",
            "#HttpOnly_.youtube.com\tTRUE\t/\tTRUE\t1893456000\t__Secure-3PAPISID\treal_sapisid_value"
        )
        assertTrue(
            CookieStoreManager.hasValidSessionInNetscapeLines(
                MediaPlatform.YOUTUBE,
                authenticatedLines
            )
        )
    }

    @Test
    fun youtubeYtDlpArgs_anonymousOmitsCookiesAndAuthenticatedNeverUsesMobileClients() {
        val anonymousArgs = VideoPlusEngine.buildArgumentsForRequest(
            platform = MediaPlatform.YOUTUBE,
            format = DownloadFormat.AUDIO,
            quality = DownloadQuality.AUDIO_MP3,
            outputTemplate = "/tmp/out.%(ext)s",
            cookieFilePath = "/data/user/0/com.example.videoplus/files/cookies/youtube.txt",
            authenticatedYouTube = false
        )
        assertFalse(anonymousArgs.any { it.first == "--cookies" })

        val authArgs = VideoPlusEngine.buildArgumentsForRequest(
            platform = MediaPlatform.YOUTUBE,
            format = DownloadFormat.VIDEO,
            quality = DownloadQuality.MAX,
            outputTemplate = "/tmp/out.%(ext)s",
            cookieFilePath = "/data/user/0/com.example.videoplus/files/cookies/youtube.txt",
            authenticatedYouTube = true
        )
        assertTrue(authArgs.any { it.first == "--cookies" && it.second == "/data/user/0/com.example.videoplus/files/cookies/youtube.txt" })
        val extractorArgs = authArgs.firstOrNull { it.first == "--extractor-args" }?.second.orEmpty()
        assertFalse(extractorArgs.contains("android_vr"))
        assertFalse(extractorArgs.contains("android"))
        assertFalse(extractorArgs.contains("ios"))
        assertTrue(extractorArgs.contains("tv") && extractorArgs.contains("web"))
    }
}
