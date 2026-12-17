package com.example.videoplus.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import com.example.videoplus.EngineInitState
import com.example.videoplus.core.engine.DownloadFormat
import com.example.videoplus.core.engine.DownloadProgress
import com.example.videoplus.core.engine.DownloadQuality
import com.example.videoplus.core.engine.DownloadStage
import com.example.videoplus.core.engine.MediaMetadata
import com.example.videoplus.core.engine.MediaPlatform
import com.example.videoplus.core.theme.VideoPlusTheme
import com.example.videoplus.data.DownloadHistoryItem
import com.example.videoplus.data.UserPreferences
import com.example.videoplus.ui.components.LiquidGlassBackground
import com.example.videoplus.ui.components.VideoPlusBottomBar
import com.example.videoplus.ui.components.VideoPlusTab
import com.example.videoplus.viewmodel.DownloaderState
import com.example.videoplus.viewmodel.PreviewState
import com.example.videoplus.viewmodel.VideoPlusUiState

private val sampleMetadata = MediaMetadata(
    sourceUrl = "https://www.tiktok.com/@creator/video/739000112233",
    title = "Cinematografía nocturna con cámara en movimiento · Tutorial rápido",
    author = "@cyberframes",
    thumbnailUrl = null,
    durationSeconds = 42,
    durationFormatted = "00:42",
    platform = MediaPlatform.TIKTOK,
    isWatermarkFree = true,
    resolutionLabel = "1080x1920"
)

@Preview(name = "HomeScreen Liquid Glass", device = Devices.PHONE, showSystemUi = false)
@Composable
private fun HomeScreenLiquidPreview() {
    VideoPlusTheme {
        val state = VideoPlusUiState(
            engineInitState = EngineInitState.Ready,
            engineVersion = "2026.12.12",
            urlInput = sampleMetadata.sourceUrl,
            extractedUrl = sampleMetadata.sourceUrl,
            detectedPlatform = MediaPlatform.TIKTOK,
            selectedFormat = DownloadFormat.VIDEO,
            selectedQuality = DownloadQuality.MAX,
            previewState = PreviewState.Loaded(sampleMetadata),
            downloaderState = DownloaderState.Downloading(
                metadata = sampleMetadata,
                progress = DownloadProgress(
                    stage = DownloadStage.DOWNLOADING,
                    progressPercent = 72.5f,
                    speedText = "16.4 MB/s",
                    etaText = "00:03"
                )
            )
        )
        LiquidGlassBackground {
            Scaffold(
                containerColor = Color.Transparent,
                bottomBar = {
                    VideoPlusBottomBar(currentTab = VideoPlusTab.Downloader, onSelectTab = {})
                }
            ) { inner ->
                Box(modifier = Modifier.fillMaxSize().padding(inner)) {
                    HomeScreen(
                        uiState = state,
                        onUrlChanged = {},
                        onPasteUrl = {},
                        onClearUrl = {},
                        onOpenDownloadOptions = {},
                        onCancelDownload = {},
                        onDismissTerminalState = {},
                        onPlayMedia = {}
                    )
                }
            }
        }
    }
}

@Preview(name = "HistoryScreen Liquid Glass", device = Devices.PHONE, showSystemUi = false)
@Composable
private fun HistoryScreenLiquidPreview() {
    VideoPlusTheme {
        val items = listOf(
            DownloadHistoryItem(
                id = "1",
                title = "Cinematografía nocturna con cámara en movimiento",
                author = "@cyberframes",
                platform = MediaPlatform.TIKTOK,
                formatLabel = "Video · Máxima calidad",
                fileSizeBytes = 19_200_000L,
                fileSizeFormatted = "18.3 MB",
                thumbnailUrl = null,
                contentUri = "",
                fileName = "clip.mp4",
                mimeType = "video/mp4",
                isAudio = false,
                createdAtMillis = 1L
            ),
            DownloadHistoryItem(
                id = "2",
                title = "Synthwave Mix Vol. 4 (Live Session)",
                author = "RetroLab",
                platform = MediaPlatform.YOUTUBE,
                formatLabel = "MP3 Universal",
                fileSizeBytes = 8_400_000L,
                fileSizeFormatted = "8.0 MB",
                thumbnailUrl = null,
                contentUri = "",
                fileName = "mix.mp3",
                mimeType = "audio/mpeg",
                isAudio = true,
                createdAtMillis = 2L
            )
        )
        LiquidGlassBackground {
            Scaffold(
                containerColor = Color.Transparent,
                bottomBar = {
                    VideoPlusBottomBar(currentTab = VideoPlusTab.History, onSelectTab = {})
                }
            ) { inner ->
                Box(modifier = Modifier.fillMaxSize().padding(inner)) {
                    HistoryScreen(
                        history = items,
                        onPlayItem = {},
                        onDeleteItem = {},
                        onClearListOnly = {},
                        onClearAllWithFiles = {},
                        onNavigateToDownloader = {}
                    )
                }
            }
        }
    }
}

@Preview(name = "SettingsScreen Liquid Glass", device = Devices.PHONE, showSystemUi = false)
@Composable
private fun SettingsScreenLiquidPreview() {
    VideoPlusTheme {
        val state = VideoPlusUiState(
            engineInitState = EngineInitState.Ready,
            engineVersion = "2026.12.12",
            preferences = UserPreferences(
                autoDownloadOnShare = true,
                autoLoadPreview = true,
                wifiOnlyDownloads = true,
                autoUpdateEngine = true
            ),
            tempCacheSizeBytes = 4_500_000L,
            cookieSessions = mapOf(
                MediaPlatform.X_TWITTER to true,
                MediaPlatform.INSTAGRAM to false,
                MediaPlatform.YOUTUBE to true
            )
        )
        LiquidGlassBackground {
            Scaffold(
                containerColor = Color.Transparent,
                bottomBar = {
                    VideoPlusBottomBar(currentTab = VideoPlusTab.Settings, onSelectTab = {})
                }
            ) { inner ->
                Box(modifier = Modifier.fillMaxSize().padding(inner)) {
                    SettingsScreen(
                        uiState = state,
                        onToggleAutoDownloadOnShare = {},
                        onToggleAutoLoadPreview = {},
                        onSelectDefaultFormatAndQuality = { _, _ -> },
                        onToggleWifiOnly = {},
                        onClearTempCache = {},
                        onToggleAutoUpdateEngine = {},
                        onUpdateEngine = {},
                        onDismissUpdateFeedback = {},
                        onLoginWithCookies = {},
                        onLogoutCookies = {}
                    )
                }
            }
        }
    }
}
