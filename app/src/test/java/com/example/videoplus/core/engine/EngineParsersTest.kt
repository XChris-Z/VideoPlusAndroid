package com.example.videoplus.core.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineParsersTest {

    @Test
    fun `extractUrl extracts clean link from noisy TikTok share text`() {
        val shared = "Mira este video increíble https://vt.tiktok.com/ZSNx123Ab/ en TikTok!"
        assertEquals(
            "https://vt.tiktok.com/ZSNx123Ab/",
            PlatformDetector.extractUrl(shared)
        )
    }

    @Test
    fun `extractUrl returns null when no valid url is present`() {
        assertNull(PlatformDetector.extractUrl("solo texto sin enlace"))
    }

    @Test
    fun `detectPlatform classifies TikTok YouTube Instagram and X`() {
        assertEquals(
            MediaPlatform.TIKTOK,
            PlatformDetector.detectPlatform("https://www.tiktok.com/@user/video/12345")
        )
        assertEquals(
            MediaPlatform.YOUTUBE,
            PlatformDetector.detectPlatform("https://youtu.be/dQw4w9WgXcQ")
        )
        assertEquals(
            MediaPlatform.INSTAGRAM,
            PlatformDetector.detectPlatform("https://www.instagram.com/reel/CxYz123/")
        )
        assertEquals(
            MediaPlatform.X_TWITTER,
            PlatformDetector.detectPlatform("https://x.com/androiddev/status/123456")
        )
    }

    @Test
    fun `progressParser extracts speed eta and transitions to processing on ffmpeg merger`() {
        val parser = ProgressParser()

        val downloading = parser.onLine(
            progressFromLib = 42.5f,
            etaSeconds = 12L,
            rawLine = "[download]  42.5% of ~ 18.42MiB at 14.20MiB/s ETA 00:12"
        )
        assertEquals(DownloadStage.DOWNLOADING, downloading.stage)
        assertEquals(42.5f, downloading.progressPercent, 0.01f)
        assertEquals("14.2 MB/s", downloading.speedText)
        assertEquals("00:12", downloading.etaText)

        val processing = parser.onLine(
            progressFromLib = 100f,
            etaSeconds = 0L,
            rawLine = "[Merger] Merging formats into \"video.mp4\""
        )
        assertEquals(DownloadStage.PROCESSING, processing.stage)
        assertEquals("FFmpeg", processing.speedText)
        assertTrue(parser.getFullLog().contains("[Merger]"))
    }

    @Test
    fun `progressParser parses integer percent KiB speed and 3-part ETA even when callback float is -1`() {
        val parser = ProgressParser()
        val parsed = parser.onLine(
            progressFromLib = -1f,
            etaSeconds = -1L,
            rawLine = "[download]  42% of ~ 12.00MiB at  850.5KiB/s ETA 01:02:03"
        )
        assertEquals(DownloadStage.DOWNLOADING, parsed.stage)
        assertEquals(42f, parsed.progressPercent, 0.01f)
        assertEquals("851 KB/s", parsed.speedText)
        assertEquals("01:02:03", parsed.etaText)
    }
}
