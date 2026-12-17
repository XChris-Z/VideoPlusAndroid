package com.example.videoplus.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.videoplus.MainActivity
import com.example.videoplus.R
import com.example.videoplus.core.engine.DownloadFormat
import com.example.videoplus.core.engine.DownloadProgress
import com.example.videoplus.core.engine.DownloadQuality
import com.example.videoplus.core.engine.DownloadStage
import com.example.videoplus.core.engine.EngineDownloadResult
import com.example.videoplus.core.engine.MediaMetadata
import com.example.videoplus.core.engine.MediaPlatform
import com.example.videoplus.core.engine.PlatformDetector
import com.example.videoplus.core.engine.SelectableMediaItem
import com.example.videoplus.core.engine.fast.HybridDownloadCoordinator
import com.example.videoplus.data.DownloadHistoryItem
import com.example.videoplus.data.MediaStoreManager
import com.example.videoplus.data.ThumbnailManager
import com.example.videoplus.data.VideoPlusRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import kotlin.math.abs

sealed interface ServiceDownloadState {
    data object Idle : ServiceDownloadState

    data class Running(
        val jobId: String,
        val metadata: MediaMetadata,
        val format: DownloadFormat,
        val quality: DownloadQuality,
        val progress: DownloadProgress
    ) : ServiceDownloadState

    data class Success(
        val jobId: String,
        val historyItem: DownloadHistoryItem,
        val batchCount: Int = 1
    ) : ServiceDownloadState

    data class Cancelled(val jobId: String) : ServiceDownloadState

    data class Error(
        val jobId: String,
        val message: String,
        val fullLog: String
    ) : ServiceDownloadState
}

object DownloadServiceCoordinator {
    private val _state = MutableStateFlow<ServiceDownloadState>(ServiceDownloadState.Idle)
    val state: StateFlow<ServiceDownloadState> = _state.asStateFlow()

    internal fun updateState(newState: ServiceDownloadState) {
        _state.value = newState
    }

    fun resetToIdle() {
        if (_state.value !is ServiceDownloadState.Running) {
            _state.value = ServiceDownloadState.Idle
        }
    }
}

/**
 * ForegroundService dedicado para descargas resilientes en segundo plano con notificación
 * persistente de progreso y acción directa para cancelar.
 */
class DownloadService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var coordinator: HybridDownloadCoordinator
    private lateinit var mediaStoreManager: MediaStoreManager
    private lateinit var repository: VideoPlusRepository
    private lateinit var thumbnailManager: ThumbnailManager
    private lateinit var notificationManager: NotificationManager

    private var activeJob: Job? = null
    @Volatile
    private var activeProcessId: String? = null
    @Volatile
    private var lastNotificationUpdateMs: Long = 0L
    @Volatile
    private var lastUiEmitMs: Long = 0L
    @Volatile
    private var lastUiEmitPercent: Float = -1f
    @Volatile
    private var lastUiEmitSpeed: String = ""
    @Volatile
    private var lastUiEmitEta: String = ""
    @Volatile
    private var lastUiEmitStage: DownloadStage? = null

    override fun onCreate() {
        super.onCreate()
        coordinator = HybridDownloadCoordinator(this)
        mediaStoreManager = MediaStoreManager(this)
        repository = VideoPlusRepository.getInstance(this)
        thumbnailManager = ThumbnailManager(this)
        notificationManager = getSystemService(NotificationManager::class.java)
        ensureNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL_DOWNLOAD -> {
                cancelCurrentDownload()
                return START_NOT_STICKY
            }

            ACTION_START_DOWNLOAD -> {
                val metadata = extractMetadata(intent)
                val formatName = intent.getStringExtra(EXTRA_FORMAT) ?: DownloadFormat.VIDEO.name
                val qualityName = intent.getStringExtra(EXTRA_QUALITY) ?: DownloadQuality.MAX.name
                val format = runCatching { DownloadFormat.valueOf(formatName) }
                    .getOrDefault(DownloadFormat.VIDEO)
                val quality = runCatching { DownloadQuality.valueOf(qualityName) }
                    .getOrDefault(DownloadQuality.MAX)

                if (metadata != null) {
                    launchDownload(metadata, format, quality)
                } else {
                    stopSelf()
                }
            }

            ACTION_START_BATCH_DOWNLOAD -> {
                val rawJson = intent.getStringExtra(EXTRA_BATCH_JSON).orEmpty()
                val batchTitle = intent.getStringExtra(EXTRA_BATCH_TITLE).orEmpty()
                val qualityName = intent.getStringExtra(EXTRA_QUALITY) ?: DownloadQuality.MAX.name
                val quality = runCatching { DownloadQuality.valueOf(qualityName) }
                    .getOrDefault(DownloadQuality.MAX)
                val items = runCatching {
                    serviceJson.decodeFromString<List<SelectableMediaItem>>(rawJson)
                }.getOrDefault(emptyList())

                if (items.isNotEmpty()) {
                    launchBatchDownload(items, batchTitle, quality)
                } else {
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun launchDownload(
        metadata: MediaMetadata,
        format: DownloadFormat,
        quality: DownloadQuality
    ) {
        // Si hubiera un trabajo previo activo, cancelarlo antes de iniciar el nuevo
        activeProcessId?.let { coordinator.cancelDownload(it) }
        activeJob?.cancel()

        val jobId = UUID.randomUUID().toString()
        activeProcessId = jobId
        lastUiEmitMs = 0L
        lastUiEmitPercent = -1f
        lastUiEmitSpeed = ""
        lastUiEmitEta = ""
        lastUiEmitStage = null
        lastNotificationUpdateMs = 0L

        val initialProgress = DownloadProgress(
            stage = DownloadStage.DOWNLOADING,
            progressPercent = 0f,
            speedText = "Conectando",
            etaText = "--:--"
        )
        DownloadServiceCoordinator.updateState(
            ServiceDownloadState.Running(
                jobId = jobId,
                metadata = metadata,
                format = format,
                quality = quality,
                progress = initialProgress
            )
        )

        startForegroundSafely(
            buildProgressNotification(
                title = metadata.title,
                platform = metadata.platform,
                progress = initialProgress,
                indeterminate = true
            )
        )

        activeJob = serviceScope.launch {
            val cacheDir = File(cacheDir, "downloads/$jobId")
            val wakeLock = acquireWakeLock()
            try {
                val result = coordinator.download(
                    metadata = metadata,
                    format = format,
                    quality = quality,
                    outputDir = cacheDir,
                    processId = jobId,
                    onProgress = { progress ->
                        val now = System.currentTimeMillis()
                        val stageChanged = progress.stage != lastUiEmitStage
                        val nearCompletion = progress.progressPercent >= 99.5f && lastUiEmitPercent < 99.5f
                        val percentDelta = abs(progress.progressPercent - lastUiEmitPercent)
                        val metricsChanged = progress.speedText != lastUiEmitSpeed || progress.etaText != lastUiEmitEta
                        val shouldEmitUi = lastUiEmitMs == 0L ||
                            stageChanged ||
                            nearCompletion ||
                            ((now - lastUiEmitMs >= UI_THROTTLE_MS) && (percentDelta >= 0.5f || metricsChanged))

                        if (shouldEmitUi) {
                            lastUiEmitMs = now
                            lastUiEmitPercent = progress.progressPercent
                            lastUiEmitSpeed = progress.speedText
                            lastUiEmitEta = progress.etaText
                            lastUiEmitStage = progress.stage
                            DownloadServiceCoordinator.updateState(
                                ServiceDownloadState.Running(
                                    jobId = jobId,
                                    metadata = metadata,
                                    format = format,
                                    quality = quality,
                                    progress = progress
                                )
                            )
                        }
                        maybeUpdateProgressNotification(metadata, progress)
                    }
                )

                when (result) {
                    is EngineDownloadResult.Cancelled -> {
                        DownloadServiceCoordinator.updateState(ServiceDownloadState.Cancelled(jobId))
                    }

                    is EngineDownloadResult.Error -> {
                        DownloadServiceCoordinator.updateState(
                            ServiceDownloadState.Error(
                                jobId = jobId,
                                message = result.message,
                                fullLog = result.fullLog
                            )
                        )
                        postTerminalNotification(
                            title = "Error al descargar",
                            text = result.message
                        )
                    }

                    is EngineDownloadResult.Success -> {
                        val exportingProgress = DownloadProgress(
                            stage = DownloadStage.EXPORTING,
                            progressPercent = 99f,
                            speedText = "MediaStore",
                            etaText = "00:00"
                        )
                        DownloadServiceCoordinator.updateState(
                            ServiceDownloadState.Running(
                                jobId = jobId,
                                metadata = metadata,
                                format = format,
                                quality = quality,
                                progress = exportingProgress
                            )
                        )
                        notificationManager.notify(
                            NOTIFICATION_PROGRESS_ID,
                            buildProgressNotification(
                                title = metadata.title,
                                platform = metadata.platform,
                                progress = exportingProgress,
                                indeterminate = true
                            )
                        )

                        val allFiles = listOf(result.file) + result.extraFiles
                        var lastSavedItem: DownloadHistoryItem? = null
                        var firstError: Throwable? = null
                        var savedCount = 0

                        allFiles.forEachIndexed { fileIdx, extraFile ->
                            val subResult = if (fileIdx == 0) {
                                result
                            } else {
                                result.copy(
                                    file = extraFile,
                                    fileSizeBytes = extraFile.length(),
                                    extraFiles = emptyList()
                                )
                            }
                            val subId = if (fileIdx == 0) jobId else "${jobId}_$fileIdx"
                            saveSuccessResultToGalleryAndHistory(
                                itemId = subId,
                                result = subResult,
                                baseMetadata = metadata,
                                format = format,
                                quality = quality
                            ).onSuccess { saved ->
                                lastSavedItem = saved
                                savedCount++
                            }.onFailure { err ->
                                if (firstError == null) firstError = err
                            }
                        }

                        val finalSaved = lastSavedItem
                        if (finalSaved != null) {
                            DownloadServiceCoordinator.updateState(
                                ServiceDownloadState.Success(
                                    jobId = jobId,
                                    historyItem = finalSaved,
                                    batchCount = savedCount
                                )
                            )
                            val notifText = result.statusNotice
                                ?: if (savedCount > 1) {
                                    "$savedCount videos del post guardados en galería"
                                } else {
                                    "${finalSaved.title} (${finalSaved.formatLabel} · ${finalSaved.fileSizeFormatted})"
                                }
                            postTerminalNotification(
                                title = "Descarga completada",
                                text = notifText
                            )
                        } else {
                            val err = firstError
                            val msg = err?.localizedMessage ?: "No se pudo guardar el archivo en MediaStore."
                            DownloadServiceCoordinator.updateState(
                                ServiceDownloadState.Error(
                                    jobId = jobId,
                                    message = msg,
                                    fullLog = buildString {
                                        appendLine(result.fullLog)
                                        appendLine("---")
                                        append(err?.stackTraceToString().orEmpty())
                                    }
                                )
                            )
                            postTerminalNotification(
                                title = "Error al guardar en galería",
                                text = msg
                            )
                        }
                    }
                }
            } finally {
                runCatching { cacheDir.deleteRecursively() }
                runCatching {
                    if (wakeLock?.isHeld == true) wakeLock.release()
                }
                if (activeProcessId == jobId) {
                    activeProcessId = null
                    ServiceCompat.stopForeground(this@DownloadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
    }

    private fun launchBatchDownload(
        items: List<SelectableMediaItem>,
        batchTitle: String,
        quality: DownloadQuality
    ) {
        activeProcessId?.let { coordinator.cancelDownload(it) }
        activeJob?.cancel()

        val jobId = UUID.randomUUID().toString()
        activeProcessId = jobId
        lastUiEmitMs = 0L
        lastUiEmitPercent = -1f
        lastUiEmitSpeed = ""
        lastUiEmitEta = ""
        lastUiEmitStage = null
        lastNotificationUpdateMs = 0L

        val firstItem = items.first()
        val displayTitle = batchTitle.ifBlank { firstItem.title ?: "Galería ${firstItem.platform.displayName}" }
        val batchMeta = MediaMetadata(
            sourceUrl = firstItem.downloadUrl,
            title = displayTitle,
            author = firstItem.author ?: firstItem.platform.displayName,
            thumbnailUrl = firstItem.thumbnailUrl,
            durationSeconds = 0,
            durationFormatted = "--:--",
            platform = firstItem.platform,
            isWatermarkFree = firstItem.platform == MediaPlatform.TIKTOK
        )

        val initialProgress = DownloadProgress(
            stage = DownloadStage.DOWNLOADING,
            progressPercent = 0f,
            speedText = "1 / ${items.size}",
            etaText = "--:--"
        )
        DownloadServiceCoordinator.updateState(
            ServiceDownloadState.Running(
                jobId = jobId,
                metadata = batchMeta,
                format = DownloadFormat.VIDEO,
                quality = quality,
                progress = initialProgress
            )
        )
        startForegroundSafely(
            buildProgressNotification(
                title = displayTitle,
                platform = firstItem.platform,
                progress = initialProgress,
                indeterminate = true
            )
        )

        activeJob = serviceScope.launch {
            val batchCacheDir = File(cacheDir, "downloads/$jobId")
            val wakeLock = acquireWakeLock()
            var lastSaved: DownloadHistoryItem? = null
            var savedCount = 0

            try {
                for ((index, item) in items.withIndex()) {
                    if (activeProcessId != jobId) break
                    val itemCacheDir = File(batchCacheDir, "item_$index")
                    val currentLabel = "${index + 1}/${items.size}"
                    val itemMeta = batchMeta.copy(
                        sourceUrl = item.downloadUrl,
                        title = item.title ?: displayTitle,
                        thumbnailUrl = item.thumbnailUrl ?: batchMeta.thumbnailUrl
                    )

                    val dlResult = coordinator.downloadSelectableItem(
                        item = item,
                        fallbackTitle = displayTitle,
                        quality = quality,
                        outputDir = itemCacheDir,
                        processId = jobId,
                        onProgress = { itemProgress ->
                            val overallPercent = (((index.toFloat() + itemProgress.progressFraction) /
                                items.size.toFloat()) * 100f).coerceIn(0f, 99f)
                            val uiProgress = itemProgress.copy(
                                progressPercent = overallPercent,
                                speedText = "$currentLabel · ${itemProgress.speedText}"
                            )
                            val now = System.currentTimeMillis()
                            if (now - lastUiEmitMs >= UI_THROTTLE_MS || uiProgress.stage != lastUiEmitStage) {
                                lastUiEmitMs = now
                                lastUiEmitStage = uiProgress.stage
                                DownloadServiceCoordinator.updateState(
                                    ServiceDownloadState.Running(
                                        jobId = jobId,
                                        metadata = itemMeta,
                                        format = DownloadFormat.VIDEO,
                                        quality = quality,
                                        progress = uiProgress
                                    )
                                )
                            }
                            maybeUpdateProgressNotification(itemMeta, uiProgress)
                        }
                    )

                    when (dlResult) {
                        is EngineDownloadResult.Cancelled -> {
                            DownloadServiceCoordinator.updateState(ServiceDownloadState.Cancelled(jobId))
                            return@launch
                        }

                        is EngineDownloadResult.Error -> {
                            if (savedCount == 0 && index == items.lastIndex) {
                                DownloadServiceCoordinator.updateState(
                                    ServiceDownloadState.Error(
                                        jobId = jobId,
                                        message = dlResult.message,
                                        fullLog = dlResult.fullLog
                                    )
                                )
                                postTerminalNotification("Error al descargar", dlResult.message)
                                return@launch
                            }
                        }

                        is EngineDownloadResult.Success -> {
                            val subId = "${jobId}_$index"
                            val saved = saveSuccessResultToGalleryAndHistory(
                                itemId = subId,
                                result = dlResult,
                                baseMetadata = itemMeta,
                                format = DownloadFormat.VIDEO,
                                quality = quality
                            ).getOrNull()
                            if (saved != null) {
                                lastSaved = saved
                                savedCount++
                            }
                        }
                    }
                }

                val finalItem = lastSaved
                if (finalItem != null) {
                    DownloadServiceCoordinator.updateState(
                        ServiceDownloadState.Success(
                            jobId = jobId,
                            historyItem = finalItem,
                            batchCount = savedCount
                        )
                    )
                    val noteText = if (savedCount > 1) {
                        "$savedCount archivos guardados en galería"
                    } else {
                        "${finalItem.title} (${finalItem.formatLabel} · ${finalItem.fileSizeFormatted})"
                    }
                    postTerminalNotification("Descarga completada", noteText)
                }
            } finally {
                runCatching { batchCacheDir.deleteRecursively() }
                runCatching {
                    if (wakeLock?.isHeld == true) wakeLock.release()
                }
                if (activeProcessId == jobId) {
                    activeProcessId = null
                    ServiceCompat.stopForeground(this@DownloadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
    }

    private suspend fun saveSuccessResultToGalleryAndHistory(
        itemId: String,
        result: EngineDownloadResult.Success,
        baseMetadata: MediaMetadata,
        format: DownloadFormat,
        quality: DownloadQuality
    ): Result<DownloadHistoryItem> {
        val isImage = result.isImage
        val isAudio = !isImage &&
            (format == DownloadFormat.AUDIO || result.mimeType.startsWith("audio/", ignoreCase = true))
        val exportResult = if (isImage) {
            mediaStoreManager.exportImageToMediaStore(
                sourceFile = result.file,
                mimeType = result.mimeType
            )
        } else {
            mediaStoreManager.exportToMediaStore(
                sourceFile = result.file,
                mimeType = result.mimeType,
                isAudio = isAudio
            )
        }

        return exportResult.map { exported ->
            val resolvedTitle = result.resolvedTitle
                ?.takeIf { it.isNotBlank() && !PlatformDetector.isGenericTitle(it, baseMetadata.platform) }
                ?: if (!PlatformDetector.isGenericTitle(baseMetadata.title, baseMetadata.platform)) {
                    baseMetadata.title.trim()
                } else {
                    PlatformDetector.cleanTitleFromFileName(result.file.name)
                        .ifBlank { PlatformDetector.cleanTitleFromFileName(exported.displayName) }
                        .ifBlank { baseMetadata.title }
                }
            val resolvedAuthor = result.resolvedAuthor
                ?.takeIf { it.isNotBlank() }
                ?: baseMetadata.author
            val resolvedThumbnailUrl = result.resolvedThumbnailUrl
                ?.takeIf { it.isNotBlank() }
                ?: baseMetadata.thumbnailUrl
            val formatBadge = PlatformDetector.resolveExplicitFormatBadge(
                fileName = exported.displayName,
                mimeType = exported.mimeType,
                formatLabel = quality.name,
                isAudio = isAudio,
                isImage = isImage
            )
            val localThumbnailPath = thumbnailManager.saveThumbnailForDownload(
                itemId = itemId,
                thumbnailUrl = resolvedThumbnailUrl,
                cachedMediaFile = result.file,
                contentUri = exported.contentUri,
                isAudio = isAudio,
                isImage = isImage
            )
            val historyItem = DownloadHistoryItem(
                id = itemId,
                title = resolvedTitle,
                author = resolvedAuthor,
                platform = baseMetadata.platform,
                formatLabel = formatBadge,
                fileSizeBytes = exported.fileSizeBytes,
                fileSizeFormatted = PlatformDetector.formatFileSize(exported.fileSizeBytes),
                thumbnailUrl = resolvedThumbnailUrl,
                contentUri = exported.contentUri.toString(),
                fileName = exported.displayName,
                mimeType = exported.mimeType,
                isAudio = isAudio,
                createdAtMillis = System.currentTimeMillis(),
                localThumbnailPath = localThumbnailPath,
                isImage = isImage
            )
            repository.addHistoryItem(historyItem)
            historyItem
        }
    }

    private fun cancelCurrentDownload() {
        val processId = activeProcessId
        if (processId != null) {
            coordinator.cancelDownload(processId)
            DownloadServiceCoordinator.updateState(ServiceDownloadState.Cancelled(processId))
        }
        activeJob?.cancel()
        activeProcessId = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun maybeUpdateProgressNotification(
        metadata: MediaMetadata,
        progress: DownloadProgress
    ) {
        val now = System.currentTimeMillis()
        val isFirstRealProgress = lastNotificationUpdateMs == 0L && progress.progressPercent > 0f
        if (!isFirstRealProgress && now - lastNotificationUpdateMs < 300L && progress.progressPercent < 99f) {
            return
        }
        lastNotificationUpdateMs = now
        notificationManager.notify(
            NOTIFICATION_PROGRESS_ID,
            buildProgressNotification(
                title = metadata.title,
                platform = metadata.platform,
                progress = progress,
                indeterminate = progress.progressPercent <= 0f
            )
        )
    }

    private fun startForegroundSafely(notification: Notification) {
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_PROGRESS_ID, notification, serviceType)
    }

    private fun buildProgressNotification(
        title: String,
        platform: MediaPlatform,
        progress: DownloadProgress,
        indeterminate: Boolean
    ): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, DownloadService::class.java).apply {
                action = ACTION_CANCEL_DOWNLOAD
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val percentInt = progress.progressPercent.toInt().coerceIn(0, 100)
        val contentText = buildString {
            append(progress.stage.label)
            if (!indeterminate) {
                append(" · ")
                append("$percentInt%")
            }
            if (progress.speedText.isNotBlank()) {
                append(" · ")
                append(progress.speedText)
            }
            if (progress.etaText != "--:--" && progress.etaText.isNotBlank()) {
                append(" · ETA ")
                append(progress.etaText)
            }
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("${platform.displayName} · $title")
            .setContentText(contentText)
            .setSubText("VideoPlus")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, percentInt, indeterminate)
            .setContentIntent(openAppIntent)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Cancelar",
                cancelIntent
            )
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun postTerminalNotification(title: String, text: String) {
        val openAppIntent = PendingIntent.getActivity(
            this,
            2,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent)
            .build()

        notificationManager.notify(NOTIFICATION_RESULT_ID, notification)
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Descargas de VideoPlus",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Muestra el progreso en tiempo real de las descargas en segundo plano"
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun acquireWakeLock(): PowerManager.WakeLock? {
        return runCatching {
            val pm = getSystemService(PowerManager::class.java)
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)?.apply {
                acquire(30 * 60 * 1000L)
            }
        }.getOrNull()
    }

    private fun extractMetadata(intent: Intent): MediaMetadata? {
        val url = intent.getStringExtra(EXTRA_URL) ?: return null
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "Video"
        val author = intent.getStringExtra(EXTRA_AUTHOR) ?: ""
        val thumbnailUrl = intent.getStringExtra(EXTRA_THUMBNAIL)
        val durationSeconds = intent.getIntExtra(EXTRA_DURATION_SEC, 0)
        val platformName = intent.getStringExtra(EXTRA_PLATFORM) ?: MediaPlatform.OTHER.name
        val platform = runCatching { MediaPlatform.valueOf(platformName) }.getOrDefault(MediaPlatform.OTHER)
        val isWatermarkFree = intent.getBooleanExtra(EXTRA_IS_WATERMARK_FREE, false)
        val estimatedSize = intent.getLongExtra(EXTRA_ESTIMATED_SIZE, 0L)
        val resolution = intent.getStringExtra(EXTRA_RESOLUTION)

        return MediaMetadata(
            sourceUrl = url,
            title = title,
            author = author,
            thumbnailUrl = thumbnailUrl,
            durationSeconds = durationSeconds,
            durationFormatted = PlatformDetector.formatDuration(durationSeconds),
            platform = platform,
            isWatermarkFree = isWatermarkFree,
            estimatedSizeBytes = estimatedSize,
            resolutionLabel = resolution
        )
    }

    override fun onDestroy() {
        activeProcessId?.let { coordinator.cancelDownload(it) }
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "videoplus_downloads"
        private const val NOTIFICATION_PROGRESS_ID = 1001
        private const val NOTIFICATION_RESULT_ID = 1002
        private const val UI_THROTTLE_MS = 160L
        private const val WAKE_LOCK_TAG = "VideoPlus::DownloadWakeLock"

        const val ACTION_START_DOWNLOAD = "com.example.videoplus.action.START_DOWNLOAD"
        const val ACTION_START_BATCH_DOWNLOAD = "com.example.videoplus.action.START_BATCH_DOWNLOAD"
        const val ACTION_CANCEL_DOWNLOAD = "com.example.videoplus.action.CANCEL_DOWNLOAD"

        private val serviceJson = Json { ignoreUnknownKeys = true }

        private const val EXTRA_URL = "extra_url"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_AUTHOR = "extra_author"
        private const val EXTRA_THUMBNAIL = "extra_thumbnail"
        private const val EXTRA_DURATION_SEC = "extra_duration_sec"
        private const val EXTRA_PLATFORM = "extra_platform"
        private const val EXTRA_IS_WATERMARK_FREE = "extra_is_watermark_free"
        private const val EXTRA_ESTIMATED_SIZE = "extra_estimated_size"
        private const val EXTRA_RESOLUTION = "extra_resolution"
        private const val EXTRA_FORMAT = "extra_format"
        private const val EXTRA_QUALITY = "extra_quality"
        private const val EXTRA_BATCH_JSON = "extra_batch_json"
        private const val EXTRA_BATCH_TITLE = "extra_batch_title"

        fun startDownload(
            context: Context,
            metadata: MediaMetadata,
            format: DownloadFormat,
            quality: DownloadQuality
        ) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_START_DOWNLOAD
                putExtra(EXTRA_URL, metadata.sourceUrl)
                putExtra(EXTRA_TITLE, metadata.title)
                putExtra(EXTRA_AUTHOR, metadata.author)
                putExtra(EXTRA_THUMBNAIL, metadata.thumbnailUrl)
                putExtra(EXTRA_DURATION_SEC, metadata.durationSeconds)
                putExtra(EXTRA_PLATFORM, metadata.platform.name)
                putExtra(EXTRA_IS_WATERMARK_FREE, metadata.isWatermarkFree)
                putExtra(EXTRA_ESTIMATED_SIZE, metadata.estimatedSizeBytes)
                putExtra(EXTRA_RESOLUTION, metadata.resolutionLabel)
                putExtra(EXTRA_FORMAT, format.name)
                putExtra(EXTRA_QUALITY, quality.name)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun startBatchDownload(
            context: Context,
            items: List<SelectableMediaItem>,
            batchTitle: String,
            quality: DownloadQuality
        ) {
            val serialized = serviceJson.encodeToString(items)
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_START_BATCH_DOWNLOAD
                putExtra(EXTRA_BATCH_JSON, serialized)
                putExtra(EXTRA_BATCH_TITLE, batchTitle)
                putExtra(EXTRA_QUALITY, quality.name)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun cancelActiveDownload(context: Context) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_CANCEL_DOWNLOAD
            }
            context.startService(intent)
        }
    }
}
