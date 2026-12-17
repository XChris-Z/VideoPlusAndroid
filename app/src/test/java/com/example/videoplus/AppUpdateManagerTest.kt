package com.example.videoplus

import com.example.videoplus.core.update.AppUpdateManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateManagerTest {

    @Test
    fun semVerComparison_handlesMajorMinorPatchAndPrefixCorrectly() {
        assertTrue(AppUpdateManager.compareSemVer("1.4.1", "1.4.0") > 0)
        assertTrue(AppUpdateManager.isRemoteNewer("1.4.1", "1.4.0"))

        assertTrue(AppUpdateManager.compareSemVer("1.10.0", "1.9.9") > 0)
        assertTrue(AppUpdateManager.isRemoteNewer("1.10.0", "1.9.9"))

        assertEquals(0, AppUpdateManager.compareSemVer("v1.4.0", "1.4.0"))
        assertFalse(AppUpdateManager.isRemoteNewer("v1.4.0", "1.4.0"))

        assertTrue(AppUpdateManager.compareSemVer("1.3.9", "1.4.0") < 0)
        assertFalse(AppUpdateManager.isRemoteNewer("1.3.9", "1.4.0"))
    }

    @Test
    fun parseReleaseJson_extractsApkAssetAndReleaseNotes() {
        val sampleJson = """
            {
              "tag_name": "v1.4.1",
              "body": "- Corrección de descargas\n- Mejoras visuales",
              "assets": [
                {
                  "name": "checksums.txt",
                  "size": 128,
                  "browser_download_url": "https://github.com/XChris-Z/VideoPlusAndroid/releases/download/v1.4.1/checksums.txt"
                },
                {
                  "name": "VideoPlus-v1.4.1-release.apk",
                  "size": 127400000,
                  "browser_download_url": "https://github.com/XChris-Z/VideoPlusAndroid/releases/download/v1.4.1/VideoPlus-v1.4.1-release.apk"
                }
              ]
            }
        """.trimIndent()

        val release = AppUpdateManager.parseReleaseJson(sampleJson)
        assertNotNull(release)
        val nonNull = release!!
        assertEquals("1.4.1", nonNull.versionName)
        assertEquals("v1.4.1", nonNull.tagName)
        assertEquals("VideoPlus-v1.4.1-release.apk", nonNull.assetName)
        assertEquals(127400000L, nonNull.assetSizeBytes)
        assertTrue(nonNull.releaseNotes.contains("Corrección de descargas"))
    }

    @Test
    fun parseReleaseJson_prioritizesApkMatchingTagVersionOverGenericApk() {
        val sampleJson = """
            {
              "tag_name": "v1.4.3",
              "body": "Actualización v1.4.3",
              "assets": [
                {
                  "name": "VideoPlus-v1.4.1-release.apk",
                  "size": 127000000,
                  "browser_download_url": "https://github.com/XChris-Z/VideoPlusAndroid/releases/download/v1.4.3/VideoPlus-v1.4.1-release.apk"
                },
                {
                  "name": "VideoPlus-v1.4.3-release.apk",
                  "size": 128000000,
                  "browser_download_url": "https://github.com/XChris-Z/VideoPlusAndroid/releases/download/v1.4.3/VideoPlus-v1.4.3-release.apk"
                }
              ]
            }
        """.trimIndent()

        val release = AppUpdateManager.parseReleaseJson(sampleJson)
        assertNotNull(release)
        val nonNull = release!!
        assertEquals("1.4.3", nonNull.versionName)
        assertEquals("VideoPlus-v1.4.3-release.apk", nonNull.assetName)
        assertEquals(128000000L, nonNull.assetSizeBytes)
    }
}
