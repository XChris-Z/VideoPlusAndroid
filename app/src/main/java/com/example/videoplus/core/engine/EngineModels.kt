package com.example.videoplus.core.engine

import kotlinx.serialization.Serializable
import java.io.File

@Serializable
enum class MediaPlatform(val displayName: String, val shortTag: String) {
    TIKTOK("TikTok", "TIKTOK"),
    YOUTUBE("YouTube", "YOUTUBE"),
    INSTAGRAM("Instagram", "INSTAGRAM"),
    X_TWITTER("X / Twitter", "X"),
    OTHER("Web", "WEB")
}

@Serializable
enum class DownloadFormat(val label: String) {
    VIDEO("Video"),
    AUDIO("Audio")
}

@Serializable
enum class DownloadQuality(
    val label: String,
    val subtitle: String,
    val format: DownloadFormat,
    val maxHeight: Int? = null,
    val audioExt: String? = null
) {
    MAX("Máxima calidad", "Mejor resolución y bitrates originales", DownloadFormat.VIDEO, maxHeight = null),
    P1080("1080p Full HD", "MP4 alta definición", DownloadFormat.VIDEO, maxHeight = 1080),
    P720("720p HD", "Equilibrio entre nitidez y peso", DownloadFormat.VIDEO, maxHeight = 720),
    P480("480p Ligero", "Ahorro de datos y espacio", DownloadFormat.VIDEO, maxHeight = 480),
    AUDIO_M4A("M4A Alta Calidad", "AAC nativo sin pérdida extra", DownloadFormat.AUDIO, audioExt = "m4a"),
    AUDIO_MP3("MP3 Universal", "320 kbps compatible con todo", DownloadFormat.AUDIO, audioExt = "mp3")
}

data class MediaMetadata(
    val sourceUrl: String,
    val title: String,
    val author: String,
    val thumbnailUrl: String?,
    val durationSeconds: Int,
    val durationFormatted: String,
    val platform: MediaPlatform,
    val isWatermarkFree: Boolean,
    val estimatedSizeBytes: Long = 0L,
    val resolutionLabel: String? = null
)

enum class DownloadStage(val label: String) {
    ANALYZING("Analizando"),
    DOWNLOADING("Descargando"),
    PROCESSING("Procesando"),
    EXPORTING("Guardando en galería"),
    COMPLETED("Completado"),
    CANCELLED("Cancelado"),
    ERROR("Error")
}

data class DownloadProgress(
    val stage: DownloadStage = DownloadStage.DOWNLOADING,
    val progressPercent: Float = 0f,
    val speedText: String = "-- MB/s",
    val etaText: String = "--:--",
    val statusDetail: String = "",
    val engineLabel: String? = null
) {
    val progressFraction: Float
        get() = (progressPercent / 100f).coerceIn(0f, 1f)
}

@Serializable
enum class MediaItemType {
    IMAGE,
    VIDEO
}

@Serializable
data class SelectableMediaItem(
    val id: String,
    val type: MediaItemType,
    val downloadUrl: String,
    val thumbnailUrl: String?,
    val mimeType: String,
    val durationLabel: String? = null,
    val title: String? = null,
    val author: String? = null,
    val platform: MediaPlatform = MediaPlatform.OTHER,
    val cookieHeader: String? = null,
    val isAudioTrack: Boolean = false
)

data class MultiMediaExtractionResult(
    val sourceUrl: String,
    val platform: MediaPlatform,
    val title: String,
    val author: String,
    val items: List<SelectableMediaItem>,
    val backgroundAudioUrl: String? = null,
    val backgroundAudioTitle: String? = null
)

sealed interface MultiMediaOutcome {
    data class Success(
        val result: MultiMediaExtractionResult,
        val treatAsSingleVideo: Boolean = false
    ) : MultiMediaOutcome
    data class RequiresLogin(
        val platform: MediaPlatform,
        val message: String,
        val isAuthIssue: Boolean = true
    ) : MultiMediaOutcome
    data object NotMultiMedia : MultiMediaOutcome
}

sealed interface DetectedContent {
    data object None : DetectedContent
    data class SingleVideoOrAudio(val metadata: MediaMetadata) : DetectedContent
    data class SingleImage(
        val metadata: MediaMetadata,
        val item: SelectableMediaItem
    ) : DetectedContent
    data class Carousel(
        val result: MultiMediaExtractionResult,
        val hasAudio: Boolean = false
    ) : DetectedContent
}

sealed interface EngineDownloadResult {
    data class Success(
        val file: File,
        val mimeType: String,
        val fileSizeBytes: Long,
        val fullLog: String,
        val resolvedTitle: String? = null,
        val resolvedAuthor: String? = null,
        val resolvedThumbnailUrl: String? = null,
        val isImage: Boolean = false,
        val extraFiles: List<File> = emptyList(),
        val statusNotice: String? = null
    ) : EngineDownloadResult

    data object Cancelled : EngineDownloadResult

    data class Error(
        val message: String,
        val fullLog: String
    ) : EngineDownloadResult
}

sealed interface EngineUpdateResult {
    data class Updated(val version: String?) : EngineUpdateResult
    data class AlreadyUpToDate(val version: String?) : EngineUpdateResult
    data class Error(val message: String) : EngineUpdateResult
}
