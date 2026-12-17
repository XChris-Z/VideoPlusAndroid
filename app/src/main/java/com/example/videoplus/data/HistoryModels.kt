package com.example.videoplus.data

import com.example.videoplus.core.engine.DownloadFormat
import com.example.videoplus.core.engine.DownloadQuality
import com.example.videoplus.core.engine.MediaPlatform
import kotlinx.serialization.Serializable

@Serializable
data class DownloadHistoryItem(
    val id: String,
    val title: String,
    val author: String,
    val platform: MediaPlatform,
    val formatLabel: String,
    val fileSizeBytes: Long,
    val fileSizeFormatted: String,
    val thumbnailUrl: String?,
    val contentUri: String,
    val fileName: String,
    val mimeType: String,
    val isAudio: Boolean,
    val createdAtMillis: Long,
    val localThumbnailPath: String? = null,
    val isImage: Boolean = false
)

data class UserPreferences(
    val autoDownloadOnShare: Boolean = false,
    val autoLoadPreview: Boolean = true,
    val lastFormat: DownloadFormat = DownloadFormat.VIDEO,
    val lastQuality: DownloadQuality = DownloadQuality.MAX,
    val wifiOnlyDownloads: Boolean = false,
    val autoUpdateEngine: Boolean = true,
    val lastEngineAutoUpdateMs: Long = 0L,
    val lastNotifiedAppVersion: String? = null
)
