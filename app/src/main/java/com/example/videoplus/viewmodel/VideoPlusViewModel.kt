package com.example.videoplus.viewmodel

import android.app.Application
import android.content.IntentSender
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.videoplus.EngineInitState
import com.example.videoplus.VideoPlusApplication
import com.example.videoplus.core.cookies.CookieStoreManager
import com.example.videoplus.core.engine.DetectedContent
import com.example.videoplus.core.engine.DownloadFormat
import com.example.videoplus.core.engine.DownloadProgress
import com.example.videoplus.core.engine.DownloadQuality
import com.example.videoplus.core.engine.DownloadStage
import com.example.videoplus.core.engine.EngineUpdateResult
import com.example.videoplus.core.engine.FastMetadataFetcher
import com.example.videoplus.core.engine.MediaItemType
import com.example.videoplus.core.engine.MediaMetadata
import com.example.videoplus.core.engine.MediaPlatform
import com.example.videoplus.core.engine.MultiMediaExtractionResult
import com.example.videoplus.core.engine.MultiMediaOutcome
import com.example.videoplus.core.engine.PlatformDetector
import com.example.videoplus.core.engine.SelectableMediaItem
import com.example.videoplus.core.engine.fast.HybridDownloadCoordinator
import com.example.videoplus.core.update.AppUpdateManager
import com.example.videoplus.core.update.AppUpdateNotificationHelper
import com.example.videoplus.core.update.AppUpdateRelease
import com.example.videoplus.core.update.AppUpdateState
import com.example.videoplus.data.DownloadHistoryItem
import com.example.videoplus.data.MediaDeleteResult
import com.example.videoplus.data.MediaStoreManager
import com.example.videoplus.data.ThumbnailManager
import com.example.videoplus.data.UserPreferences
import com.example.videoplus.data.VideoPlusRepository
import com.example.videoplus.service.DownloadService
import com.example.videoplus.service.DownloadServiceCoordinator
import com.example.videoplus.service.ServiceDownloadState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface PreviewState {
    data object None : PreviewState
    data class Loading(val url: String) : PreviewState
    data class Loaded(val metadata: MediaMetadata) : PreviewState
}

sealed interface DownloaderState {
    data object Idle : DownloaderState
    data class Downloading(
        val metadata: MediaMetadata,
        val progress: DownloadProgress
    ) : DownloaderState
    data class Success(
        val item: DownloadHistoryItem,
        val batchCount: Int = 1
    ) : DownloaderState
    data class Error(
        val message: String,
        val fullLog: String
    ) : DownloaderState
}

sealed interface EngineUpdateUiState {
    data object Idle : EngineUpdateUiState
    data object Updating : EngineUpdateUiState
    data class Feedback(val message: String, val isError: Boolean) : EngineUpdateUiState
}

data class VideoPlusUiState(
    val engineInitState: EngineInitState = EngineInitState.Initializing,
    val engineVersion: String? = null,
    val urlInput: String = "",
    val extractedUrl: String? = null,
    val detectedPlatform: MediaPlatform? = null,
    val selectedFormat: DownloadFormat = DownloadFormat.VIDEO,
    val selectedQuality: DownloadQuality = DownloadQuality.MAX,
    val previewState: PreviewState = PreviewState.None,
    val downloaderState: DownloaderState = DownloaderState.Idle,
    val history: List<DownloadHistoryItem> = emptyList(),
    val preferences: UserPreferences = UserPreferences(),
    val engineUpdateState: EngineUpdateUiState = EngineUpdateUiState.Idle,
    val tempCacheSizeBytes: Long = 0L,
    val cookieSessions: Map<MediaPlatform, Boolean> = emptyMap(),
    val detectedContent: DetectedContent = DetectedContent.None,
    val isInspectingMedia: Boolean = false,
    val selectedCarouselIds: Set<String> = emptySet(),
    val includeCarouselAudio: Boolean = false,
    val pendingCarouselPicker: MultiMediaExtractionResult? = null,
    val showDownloadOptionsSheet: Boolean = false,
    val optionsSheetOpenedForDownload: Boolean = true,
    val mediaExtractionError: MultiMediaOutcome.RequiresLogin? = null,
    val appUpdateState: AppUpdateState = AppUpdateState.Idle,
    val hasAvailableAppUpdate: Boolean = false,
    val showAppUpdateSheet: Boolean = false,
    val updateBannerDismissedForVersion: String? = null
) {
    val hasValidUrl: Boolean
        get() = extractedUrl != null

    val isDownloading: Boolean
        get() = downloaderState is DownloaderState.Downloading

    val activePreviewMetadata: MediaMetadata?
        get() = (previewState as? PreviewState.Loaded)?.metadata
            ?: (downloaderState as? DownloaderState.Downloading)?.metadata

    val selectedCarouselItems: List<SelectableMediaItem>
        get() = (detectedContent as? DetectedContent.Carousel)
            ?.result?.items
            ?.filter { selectedCarouselIds.contains(it.id) }
            ?: emptyList()

    val hasSelectedVideoInCarousel: Boolean
        get() = selectedCarouselItems.any { it.type == MediaItemType.VIDEO }

    val tempCacheSizeFormatted: String
        get() = if (tempCacheSizeBytes <= 0L) "0 B" else PlatformDetector.formatFileSize(tempCacheSizeBytes)
}

class VideoPlusViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as VideoPlusApplication
    private val coordinator = HybridDownloadCoordinator(application)
    private val fastMetadataFetcher = FastMetadataFetcher()
    private val repository = VideoPlusRepository.getInstance(application)
    private val cookieStore = CookieStoreManager.getInstance(application)
    private val thumbnailManager = ThumbnailManager(application)
    private val mediaStoreManager = MediaStoreManager(application)
    private val appUpdateManager = AppUpdateManager(application)

    private val _uiState = MutableStateFlow(VideoPlusUiState())
    val uiState: StateFlow<VideoPlusUiState> = _uiState.asStateFlow()

    private val _pendingDeleteRequest = MutableStateFlow<IntentSender?>(null)
    val pendingDeleteRequest: StateFlow<IntentSender?> = _pendingDeleteRequest.asStateFlow()

    private val _deleteFeedbackMessage = MutableStateFlow<String?>(null)
    val deleteFeedbackMessage: StateFlow<String?> = _deleteFeedbackMessage.asStateFlow()

    private sealed interface PendingDeletionAction {
        data class Single(val item: DownloadHistoryItem) : PendingDeletionAction
        data class Batch(val items: List<DownloadHistoryItem>) : PendingDeletionAction
    }
    private var pendingDeletionAction: PendingDeletionAction? = null

    private var previewJob: Job? = null
    private var shareMetadataJob: Job? = null
    private var multiMediaProbeJob: Job? = null
    private var preferencesInitialized = false
    private var autoUpdateChecked = false
    private val hydratedItemIds = mutableSetOf<String>()
    private val multiMediaCache = mutableMapOf<String, MultiMediaExtractionResult>()

    init {
        observeEngineInit()
        observeRepository()
        observeCookieSessions()
        observeServiceDownloads()
        observeAppUpdates()
        refreshTempCacheSize()
        launchSilentAppUpdateCheck()
    }

    private fun observeEngineInit() {
        viewModelScope.launch {
            app.engineInitState.collect { initState ->
                val version = if (initState is EngineInitState.Ready) {
                    withContext(Dispatchers.IO) { coordinator.getEngineVersion() }
                } else {
                    null
                }
                _uiState.update { state ->
                    state.copy(
                        engineInitState = initState,
                        engineVersion = version ?: state.engineVersion
                    )
                }
                if (initState is EngineInitState.Ready) {
                    maybeRunAutoEngineUpdate()
                }
            }
        }
    }

    private fun observeRepository() {
        viewModelScope.launch {
            repository.historyFlow.collect { historyItems ->
                _uiState.update { it.copy(history = historyItems) }
                refreshTempCacheSize()
                historyItems.forEach { item ->
                    if (needsHistoryRepair(item)) {
                        ensureHistoryItemHydrated(item)
                    }
                }
            }
        }
        viewModelScope.launch {
            repository.preferencesFlow.collect { prefs ->
                _uiState.update { state ->
                    if (!preferencesInitialized) {
                        preferencesInitialized = true
                        val alignedQuality = if (prefs.lastQuality.format == prefs.lastFormat) {
                            prefs.lastQuality
                        } else {
                            defaultQualityFor(prefs.lastFormat)
                        }
                        state.copy(
                            preferences = prefs,
                            selectedFormat = prefs.lastFormat,
                            selectedQuality = alignedQuality
                        )
                    } else {
                        state.copy(preferences = prefs)
                    }
                }
                if (_uiState.value.engineInitState is EngineInitState.Ready) {
                    maybeRunAutoEngineUpdate()
                }
            }
        }
    }

    private fun observeCookieSessions() {
        viewModelScope.launch {
            cookieStore.sessionMap.collect { sessions ->
                _uiState.update { it.copy(cookieSessions = sessions) }
            }
        }
    }

    private fun observeServiceDownloads() {
        viewModelScope.launch {
            DownloadServiceCoordinator.state.collect { serviceState ->
                when (serviceState) {
                    ServiceDownloadState.Idle -> Unit

                    is ServiceDownloadState.Running -> {
                        _uiState.update { state ->
                            val rich = (state.previewState as? PreviewState.Loaded)?.metadata
                                ?.takeIf { it.sourceUrl == serviceState.metadata.sourceUrl }
                            val mergedMeta = if (rich != null) {
                                serviceState.metadata.copy(
                                    title = rich.title.takeUnless { PlatformDetector.isGenericTitle(it, rich.platform) }
                                        ?: serviceState.metadata.title,
                                    author = rich.author.ifBlank { serviceState.metadata.author },
                                    thumbnailUrl = rich.thumbnailUrl ?: serviceState.metadata.thumbnailUrl,
                                    durationSeconds = if (rich.durationSeconds > 0) rich.durationSeconds else serviceState.metadata.durationSeconds,
                                    durationFormatted = if (rich.durationFormatted != "--:--") rich.durationFormatted else serviceState.metadata.durationFormatted
                                )
                            } else {
                                serviceState.metadata
                            }
                            state.copy(
                                downloaderState = DownloaderState.Downloading(
                                    metadata = mergedMeta,
                                    progress = serviceState.progress
                                )
                            )
                        }
                    }

                    is ServiceDownloadState.Success -> {
                        _uiState.update { state ->
                            state.copy(
                                downloaderState = DownloaderState.Success(
                                    item = serviceState.historyItem,
                                    batchCount = serviceState.batchCount
                                )
                            )
                        }
                        refreshTempCacheSize()
                    }

                    is ServiceDownloadState.Cancelled -> {
                        _uiState.update { state ->
                            state.copy(downloaderState = DownloaderState.Idle)
                        }
                        refreshTempCacheSize()
                    }

                    is ServiceDownloadState.Error -> {
                        _uiState.update { state ->
                            state.copy(
                                downloaderState = DownloaderState.Error(
                                    message = serviceState.message,
                                    fullLog = serviceState.fullLog
                                )
                            )
                        }
                        refreshTempCacheSize()
                    }
                }
            }
        }
    }

    fun onUrlChanged(newValue: String) {
        val extracted = PlatformDetector.extractUrl(newValue)
        val platform = extracted?.let { PlatformDetector.detectPlatform(it) }
        val previousUrl = _uiState.value.extractedUrl
        val urlChanged = extracted != previousUrl

        if (urlChanged) {
            multiMediaProbeJob?.cancel()
        }

        _uiState.update { state ->
            val nextDownloaderState = when (state.downloaderState) {
                is DownloaderState.Downloading -> state.downloaderState
                else -> DownloaderState.Idle
            }
            val nextPreview = if (extracted == null || urlChanged) {
                PreviewState.None
            } else {
                state.previewState
            }
            state.copy(
                urlInput = newValue,
                extractedUrl = extracted,
                detectedPlatform = platform,
                previewState = nextPreview,
                detectedContent = if (extracted == null || urlChanged) DetectedContent.None else state.detectedContent,
                isInspectingMedia = if (extracted == null || urlChanged) false else state.isInspectingMedia,
                selectedCarouselIds = if (extracted == null || urlChanged) emptySet() else state.selectedCarouselIds,
                includeCarouselAudio = if (extracted == null || urlChanged) false else state.includeCarouselAudio,
                pendingCarouselPicker = if (extracted == null || urlChanged) null else state.pendingCarouselPicker,
                mediaExtractionError = if (extracted == null || urlChanged) null else state.mediaExtractionError,
                downloaderState = nextDownloaderState
            )
        }

        val shouldInspectPlatform = platform == MediaPlatform.INSTAGRAM || platform == MediaPlatform.X_TWITTER
        if (extracted != null && urlChanged &&
            (_uiState.value.preferences.autoLoadPreview || shouldInspectPlatform)
        ) {
            launchBackgroundPreview(url = extracted, debounceMs = if (shouldInspectPlatform) 200L else 450L)
        } else if (extracted == null) {
            previewJob?.cancel()
        }
    }

    fun onPasteUrl(clipboardText: String) {
        val cleaned = PlatformDetector.extractUrl(clipboardText) ?: clipboardText.trim()
        if (cleaned.isBlank()) return
        updateUrlImmediate(cleaned)
        val extracted = _uiState.value.extractedUrl ?: return
        val platform = PlatformDetector.detectPlatform(extracted)
        if (_uiState.value.preferences.autoLoadPreview ||
            platform == MediaPlatform.INSTAGRAM ||
            platform == MediaPlatform.X_TWITTER
        ) {
            launchBackgroundPreview(url = extracted, debounceMs = 0L)
        }
    }

    fun onIncomingShareText(sharedText: String) {
        val extracted = PlatformDetector.extractUrl(sharedText) ?: sharedText.trim()
        if (extracted.isBlank()) return
        updateUrlImmediate(extracted)

        val state = _uiState.value
        val validUrl = state.extractedUrl ?: return
        val platform = state.detectedPlatform ?: PlatformDetector.detectPlatform(validUrl)

        launchParallelShareMetadata(url = validUrl, platform = platform)

        if (state.preferences.autoDownloadOnShare && platform != MediaPlatform.OTHER) {
            startDownload()
        } else if (state.preferences.autoLoadPreview ||
            platform == MediaPlatform.INSTAGRAM ||
            platform == MediaPlatform.X_TWITTER
        ) {
            launchBackgroundPreview(url = validUrl, debounceMs = 0L)
        }
    }

    private fun launchParallelShareMetadata(url: String, platform: MediaPlatform) {
        shareMetadataJob?.cancel()

        // Para YouTube aplica miniatura instantánea en 0 ms antes de completar el oEmbed
        val quickYtThumb = if (platform == MediaPlatform.YOUTUBE) {
            PlatformDetector.extractYouTubeVideoId(url)?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
        } else {
            null
        }
        if (quickYtThumb != null) {
            val optimisticMeta = MediaMetadata(
                sourceUrl = url,
                title = "Video de YouTube",
                author = "YouTube",
                thumbnailUrl = quickYtThumb,
                durationSeconds = 0,
                durationFormatted = "--:--",
                platform = MediaPlatform.YOUTUBE,
                isWatermarkFree = false
            )
            _uiState.update { state ->
                if (state.extractedUrl == url && state.previewState !is PreviewState.Loaded) {
                    state.copy(previewState = PreviewState.Loaded(optimisticMeta))
                } else {
                    state
                }
            }
        }

        shareMetadataJob = viewModelScope.launch {
            val result = fastMetadataFetcher.fetch(url)
            result.onSuccess { meta ->
                _uiState.update { state ->
                    if (state.extractedUrl != url) return@update state
                    val updatedDownloading = when (val dl = state.downloaderState) {
                        is DownloaderState.Downloading -> dl.copy(metadata = meta)
                        else -> dl
                    }
                    state.copy(
                        detectedPlatform = meta.platform,
                        previewState = PreviewState.Loaded(meta),
                        downloaderState = updatedDownloading
                    )
                }
            }
        }
    }

    private fun updateUrlImmediate(value: String) {
        val extracted = PlatformDetector.extractUrl(value)
        val platform = extracted?.let { PlatformDetector.detectPlatform(it) }
        val changed = extracted != _uiState.value.extractedUrl
        _uiState.update { state ->
            val nextDownloaderState = when (state.downloaderState) {
                is DownloaderState.Downloading -> state.downloaderState
                else -> DownloaderState.Idle
            }
            if (changed) {
                multiMediaProbeJob?.cancel()
            }
            state.copy(
                urlInput = value,
                extractedUrl = extracted,
                detectedPlatform = platform,
                previewState = if (changed) PreviewState.None else state.previewState,
                detectedContent = if (changed) DetectedContent.None else state.detectedContent,
                isInspectingMedia = if (changed) false else state.isInspectingMedia,
                selectedCarouselIds = if (changed) emptySet() else state.selectedCarouselIds,
                includeCarouselAudio = if (changed) false else state.includeCarouselAudio,
                pendingCarouselPicker = if (changed) null else state.pendingCarouselPicker,
                mediaExtractionError = if (changed) null else state.mediaExtractionError,
                downloaderState = nextDownloaderState
            )
        }
    }

    fun onClearUrl() {
        if (_uiState.value.isDownloading) return
        previewJob?.cancel()
        shareMetadataJob?.cancel()
        multiMediaProbeJob?.cancel()
        DownloadServiceCoordinator.resetToIdle()
        _uiState.update { state ->
            state.copy(
                urlInput = "",
                extractedUrl = null,
                detectedPlatform = null,
                previewState = PreviewState.None,
                detectedContent = DetectedContent.None,
                isInspectingMedia = false,
                selectedCarouselIds = emptySet(),
                includeCarouselAudio = false,
                downloaderState = DownloaderState.Idle,
                pendingCarouselPicker = null,
                showDownloadOptionsSheet = false,
                mediaExtractionError = null
            )
        }
    }

    private fun launchBackgroundPreview(url: String, debounceMs: Long) {
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            if (debounceMs > 0L) {
                delay(debounceMs)
            }
            if (_uiState.value.extractedUrl != url || _uiState.value.isDownloading) return@launch

            val platform = PlatformDetector.detectPlatform(url)
            val isSocialRich = platform == MediaPlatform.INSTAGRAM || platform == MediaPlatform.X_TWITTER
            _uiState.update { state ->
                if (state.extractedUrl == url) {
                    state.copy(
                        previewState = PreviewState.Loading(url),
                        isInspectingMedia = isSocialRich
                    )
                } else {
                    state
                }
            }

            if (platform in setOf(
                    MediaPlatform.X_TWITTER,
                    MediaPlatform.INSTAGRAM,
                    MediaPlatform.TIKTOK,
                    MediaPlatform.OTHER
                )
            ) {
                when (val outcome = coordinator.inspectMultiMedia(url)) {
                    is MultiMediaOutcome.RequiresLogin -> {
                        _uiState.update { state ->
                            if (state.extractedUrl == url) {
                                state.copy(
                                    previewState = PreviewState.None,
                                    isInspectingMedia = false,
                                    mediaExtractionError = outcome
                                )
                            } else {
                                state
                            }
                        }
                        return@launch
                    }

                    is MultiMediaOutcome.Success -> {
                        val multi = outcome.result
                        multiMediaCache[url] = multi
                        _uiState.update { state ->
                            if (state.extractedUrl == url) {
                                state.copy(mediaExtractionError = null)
                            } else {
                                state
                            }
                        }
                        applyMultiMediaDetected(url, multi, outcome.treatAsSingleVideo)
                        return@launch
                    }

                    MultiMediaOutcome.NotMultiMedia -> Unit
                }
            }

            val result = coordinator.fetchFastPreview(url)
            result.onSuccess { metadata ->
                _uiState.update { state ->
                    if (state.extractedUrl == url) {
                        val updatedDownloading = when (val dl = state.downloaderState) {
                            is DownloaderState.Downloading -> dl.copy(metadata = metadata)
                            else -> dl
                        }
                        state.copy(
                            detectedPlatform = metadata.platform,
                            previewState = PreviewState.Loaded(metadata),
                            isInspectingMedia = false,
                            detectedContent = DetectedContent.SingleVideoOrAudio(metadata),
                            downloaderState = updatedDownloading
                        )
                    } else {
                        state
                    }
                }
            }.onFailure {
                _uiState.update { state ->
                    if (state.extractedUrl == url && state.previewState is PreviewState.Loading) {
                        state.copy(previewState = PreviewState.None, isInspectingMedia = false)
                    } else {
                        state.copy(isInspectingMedia = false)
                    }
                }
            }
        }
    }

    private fun applyMultiMediaDetected(
        url: String,
        multi: MultiMediaExtractionResult,
        treatAsSingleVideo: Boolean = false
    ) {
        val firstThumb = multi.items.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl
            ?: multi.items.firstOrNull { it.type == MediaItemType.IMAGE }?.downloadUrl
        val meta = MediaMetadata(
            sourceUrl = url,
            title = multi.title,
            author = multi.author,
            thumbnailUrl = firstThumb,
            durationSeconds = 0,
            durationFormatted = if (multi.items.size > 1) "${multi.items.size} ítems" else "--:--",
            platform = multi.platform,
            isWatermarkFree = multi.platform == MediaPlatform.TIKTOK
        )

        val content: DetectedContent = when {
            multi.items.size > 1 -> DetectedContent.Carousel(
                result = multi,
                hasAudio = !multi.backgroundAudioUrl.isNullOrBlank()
            )
            multi.items.size == 1 && multi.items.first().type == MediaItemType.IMAGE -> DetectedContent.SingleImage(
                metadata = meta,
                item = multi.items.first()
            )
            treatAsSingleVideo -> DetectedContent.SingleVideoOrAudio(metadata = meta)
            else -> DetectedContent.SingleVideoOrAudio(metadata = meta)
        }

        _uiState.update { state ->
            if (state.extractedUrl == url) {
                state.copy(
                    detectedPlatform = multi.platform,
                    previewState = PreviewState.Loaded(meta),
                    isInspectingMedia = false,
                    detectedContent = content,
                    selectedCarouselIds = if (content is DetectedContent.Carousel) {
                        multi.items.map { it.id }.toSet()
                    } else {
                        emptySet()
                    },
                    includeCarouselAudio = false
                )
            } else {
                state
            }
        }
    }

    fun onSelectFormatAndQuality(format: DownloadFormat, quality: DownloadQuality) {
        val current = _uiState.value
        if (current.isDownloading) return
        val alignedQuality = if (quality.format == format) quality else defaultQualityFor(format)
        _uiState.update {
            it.copy(
                selectedFormat = format,
                selectedQuality = alignedQuality
            )
        }
        viewModelScope.launch {
            repository.setLastFormatAndQuality(format, alignedQuality)
        }
    }

    /**
     * Abre SIEMPRE la hoja modal estilo Snaptube al pulsar Descargar o Cambiar en Inicio.
     * Nunca salta en silencio a yt-dlp si es un enlace de Instagram/X que aún necesita inspección.
     */
    fun openDownloadOptions(forDownload: Boolean = true) {
        val state = _uiState.value
        if (forDownload && state.isDownloading) return

        val url = state.extractedUrl ?: PlatformDetector.extractUrl(state.urlInput)
        if (url == null) {
            _uiState.update {
                it.copy(
                    downloaderState = DownloaderState.Error(
                        message = "Ingresa un enlace válido de TikTok, YouTube, Instagram o X.",
                        fullLog = "URL inválida o vacía: '${state.urlInput}'"
                    )
                )
            }
            return
        }

        if (forDownload && state.preferences.wifiOnlyDownloads && !isOnWifiNetwork()) {
            _uiState.update {
                it.copy(
                    downloaderState = DownloaderState.Error(
                        message = "Descarga pausada: la opción «Solo con Wi-Fi» está activada en Ajustes.",
                        fullLog = "wifiOnlyDownloads=true y la red actual no es Wi-Fi."
                    )
                )
            }
            return
        }

        val platform = state.detectedPlatform ?: PlatformDetector.detectPlatform(url)
        val cachedMulti = multiMediaCache[url]

        _uiState.update {
            it.copy(
                extractedUrl = url,
                detectedPlatform = platform,
                showDownloadOptionsSheet = true,
                optionsSheetOpenedForDownload = forDownload,
                downloaderState = if (it.downloaderState is DownloaderState.Error) {
                    DownloaderState.Idle
                } else {
                    it.downloaderState
                }
            )
        }

        if (cachedMulti != null && state.detectedContent is DetectedContent.None) {
            applyMultiMediaDetected(url, cachedMulti, cachedMulti.items.size == 1 && cachedMulti.items.first().type == MediaItemType.VIDEO)
            return
        }

        val needsSocialInspection = platform in setOf(
            MediaPlatform.INSTAGRAM,
            MediaPlatform.X_TWITTER,
            MediaPlatform.TIKTOK,
            MediaPlatform.OTHER
        ) && state.detectedContent is DetectedContent.None && state.mediaExtractionError == null

        if (needsSocialInspection && !state.isInspectingMedia) {
            inspectForSheet(url)
        } else if (state.previewState is PreviewState.None && !state.isInspectingMedia) {
            launchBackgroundPreview(url = url, debounceMs = 0L)
        }
    }

    fun dismissDownloadOptions() {
        multiMediaProbeJob?.cancel()
        _uiState.update {
            it.copy(
                showDownloadOptionsSheet = false,
                isInspectingMedia = false
            )
        }
    }

    fun retryMediaInspection() {
        val state = _uiState.value
        val url = state.extractedUrl ?: PlatformDetector.extractUrl(state.urlInput) ?: return
        _uiState.update {
            it.copy(
                mediaExtractionError = null,
                detectedContent = DetectedContent.None
            )
        }
        inspectForSheet(url)
    }

    private fun inspectForSheet(url: String) {
        previewJob?.cancel()
        multiMediaProbeJob?.cancel()
        _uiState.update {
            it.copy(
                isInspectingMedia = true,
                mediaExtractionError = null
            )
        }
        multiMediaProbeJob = viewModelScope.launch {
            when (val outcome = coordinator.inspectMultiMedia(url)) {
                is MultiMediaOutcome.RequiresLogin -> {
                    _uiState.update { current ->
                        if (current.extractedUrl == url) {
                            current.copy(
                                isInspectingMedia = false,
                                mediaExtractionError = outcome
                            )
                        } else {
                            current
                        }
                    }
                }

                is MultiMediaOutcome.Success -> {
                    val multi = outcome.result
                    multiMediaCache[url] = multi
                    _uiState.update { current ->
                        if (current.extractedUrl == url) {
                            current.copy(mediaExtractionError = null)
                        } else {
                            current
                        }
                    }
                    applyMultiMediaDetected(url, multi, outcome.treatAsSingleVideo)
                }

                MultiMediaOutcome.NotMultiMedia -> {
                    // Carga rápida de metadatos si está disponible para mostrar opciones de calidad
                    val fastMeta = coordinator.fetchFastPreview(url).getOrNull()
                    _uiState.update { current ->
                        if (current.extractedUrl == url) {
                            current.copy(
                                isInspectingMedia = false,
                                previewState = if (fastMeta != null) PreviewState.Loaded(fastMeta) else current.previewState,
                                detectedContent = if (fastMeta != null) {
                                    DetectedContent.SingleVideoOrAudio(fastMeta)
                                } else {
                                    current.detectedContent
                                }
                            )
                        } else {
                            current
                        }
                    }
                }
            }
        }
    }

    fun confirmFormatAndDownload(format: DownloadFormat, quality: DownloadQuality) {
        val state = _uiState.value
        val url = state.extractedUrl ?: PlatformDetector.extractUrl(state.urlInput) ?: return
        onSelectFormatAndQuality(format, quality)
        _uiState.update { it.copy(showDownloadOptionsSheet = false) }
        if (state.isDownloading) return

        val loaded = (state.previewState as? PreviewState.Loaded)?.metadata
            ?.takeIf { it.sourceUrl == url }
        val platform = loaded?.platform ?: state.detectedPlatform ?: PlatformDetector.detectPlatform(url)

        val cachedMulti = multiMediaCache[url]
        if (cachedMulti != null &&
            cachedMulti.items.size == 1 &&
            cachedMulti.items.first().type == MediaItemType.VIDEO &&
            format == DownloadFormat.VIDEO &&
            quality == DownloadQuality.MAX
        ) {
            dispatchBatchOrImageDownload(cachedMulti.items, cachedMulti.title, quality, loaded)
            return
        }

        previewJob?.cancel()
        DownloadServiceCoordinator.resetToIdle()
        launchSingleDownload(url, platform, loaded, format, quality)
    }

    fun downloadSingleImageFromSheet(item: SelectableMediaItem) {
        val state = _uiState.value
        _uiState.update { it.copy(showDownloadOptionsSheet = false) }
        if (state.isDownloading) return
        val loaded = (state.previewState as? PreviewState.Loaded)?.metadata
        dispatchBatchOrImageDownload(
            items = listOf(item),
            title = item.title ?: loaded?.title ?: "Imagen",
            quality = state.selectedQuality,
            loaded = loaded
        )
    }

    fun downloadCarouselFromSheet(videoQuality: DownloadQuality) {
        val state = _uiState.value
        val carousel = state.detectedContent as? DetectedContent.Carousel ?: return
        val itemsToDownload = buildCarouselDownloadQueue(carousel, state)
        _uiState.update { it.copy(showDownloadOptionsSheet = false) }
        if (itemsToDownload.isEmpty() || state.isDownloading) return

        if (itemsToDownload.any { it.type == MediaItemType.VIDEO && !it.isAudioTrack }) {
            onSelectFormatAndQuality(DownloadFormat.VIDEO, videoQuality)
        }
        val loaded = (state.previewState as? PreviewState.Loaded)?.metadata
        dispatchBatchOrImageDownload(
            items = itemsToDownload,
            title = carousel.result.title,
            quality = videoQuality,
            loaded = loaded
        )
    }

    fun forceFallbackYtDlpDownload(format: DownloadFormat, quality: DownloadQuality) {
        val state = _uiState.value
        val url = state.extractedUrl ?: PlatformDetector.extractUrl(state.urlInput) ?: return
        onSelectFormatAndQuality(format, quality)
        _uiState.update {
            it.copy(
                showDownloadOptionsSheet = false,
                mediaExtractionError = null
            )
        }
        if (state.isDownloading) return
        val loaded = (state.previewState as? PreviewState.Loaded)?.metadata
            ?.takeIf { it.sourceUrl == url }
        val platform = loaded?.platform ?: state.detectedPlatform ?: PlatformDetector.detectPlatform(url)
        previewJob?.cancel()
        DownloadServiceCoordinator.resetToIdle()
        launchSingleDownload(url, platform, loaded, format, quality)
    }

    fun startDownload(overrideFormat: DownloadFormat? = null, overrideQuality: DownloadQuality? = null) {
        val state = _uiState.value
        if (state.isDownloading) return

        val format = overrideFormat ?: state.selectedFormat
        val quality = overrideQuality ?: state.selectedQuality
        if (overrideFormat != null || overrideQuality != null) {
            onSelectFormatAndQuality(format, quality)
        }

        val url = state.extractedUrl ?: PlatformDetector.extractUrl(state.urlInput)
        if (url == null) {
            _uiState.update {
                it.copy(
                    downloaderState = DownloaderState.Error(
                        message = "Ingresa un enlace válido de TikTok, YouTube, Instagram o X.",
                        fullLog = "URL inválida o vacía: '${state.urlInput}'"
                    )
                )
            }
            return
        }

        if (state.preferences.wifiOnlyDownloads && !isOnWifiNetwork()) {
            _uiState.update {
                it.copy(
                    downloaderState = DownloaderState.Error(
                        message = "Descarga pausada: la opción «Solo con Wi-Fi» está activada en Ajustes.",
                        fullLog = "wifiOnlyDownloads=true y la red actual no es Wi-Fi."
                    )
                )
            }
            return
        }

        // Cancela vista previa de YouTube para no competir, conservando shareMetadataJob ligero si existe
        previewJob?.cancel()
        DownloadServiceCoordinator.resetToIdle()

        val loaded = (state.previewState as? PreviewState.Loaded)?.metadata
            ?.takeIf { it.sourceUrl == url }
        val platform = loaded?.platform ?: state.detectedPlatform ?: PlatformDetector.detectPlatform(url)

        when (val detected = state.detectedContent) {
            is DetectedContent.SingleImage -> {
                dispatchBatchOrImageDownload(
                    items = listOf(detected.item),
                    title = detected.metadata.title,
                    quality = quality,
                    loaded = detected.metadata
                )
                return
            }

            is DetectedContent.Carousel -> {
                val itemsToDownload = buildCarouselDownloadQueue(detected, state)
                if (itemsToDownload.isNotEmpty()) {
                    dispatchBatchOrImageDownload(
                        items = itemsToDownload,
                        title = detected.result.title,
                        quality = quality,
                        loaded = loaded
                    )
                }
                return
            }

            else -> Unit
        }

        // Si es enlace de Instagram/X/TikTok y aún no terminó la inspección multi-media,
        // ejecutar MultiMediaExtractor antes de llamar a DownloadService/yt-dlp.
        if (format == DownloadFormat.VIDEO &&
            platform in setOf(
                MediaPlatform.X_TWITTER,
                MediaPlatform.INSTAGRAM,
                MediaPlatform.TIKTOK,
                MediaPlatform.OTHER
            )
        ) {
            val cachedMulti = multiMediaCache[url]
            if (cachedMulti != null) {
                if (cachedMulti.items.size > 1) {
                    applyMultiMediaDetected(url, cachedMulti)
                    _uiState.update { it.copy(pendingCarouselPicker = cachedMulti) }
                    return
                } else if (cachedMulti.items.size == 1 && cachedMulti.items.first().type == MediaItemType.IMAGE) {
                    dispatchBatchOrImageDownload(cachedMulti.items, cachedMulti.title, quality, loaded)
                    return
                } else if (cachedMulti.items.size == 1 && cachedMulti.items.first().type == MediaItemType.VIDEO) {
                    // Video único con stream directo de Instagram/X -> arranque directo sin Python
                    dispatchBatchOrImageDownload(cachedMulti.items, cachedMulti.title, quality, loaded)
                    return
                }
            } else {
                multiMediaProbeJob?.cancel()
                val baseMeta = loaded ?: buildPlaceholderMeta(url, platform)
                _uiState.update { current ->
                    current.copy(
                        isInspectingMedia = true,
                        downloaderState = DownloaderState.Downloading(
                            metadata = baseMeta,
                            progress = DownloadProgress(
                                stage = DownloadStage.ANALYZING,
                                progressPercent = 0f,
                                speedText = "Analizando...",
                                etaText = "--:--",
                                engineLabel = "Motor rápido"
                            )
                        )
                    )
                }
                multiMediaProbeJob = viewModelScope.launch {
                    when (val outcome = coordinator.inspectMultiMedia(url)) {
                        is MultiMediaOutcome.RequiresLogin -> {
                            _uiState.update {
                                it.copy(
                                    isInspectingMedia = false,
                                    downloaderState = DownloaderState.Error(
                                        message = outcome.message,
                                        fullLog = "MultiMediaExtractor: RequiresLogin(${outcome.platform})"
                                    )
                                )
                            }
                        }

                        is MultiMediaOutcome.Success -> {
                            val multi = outcome.result
                            multiMediaCache[url] = multi
                            applyMultiMediaDetected(url, multi, outcome.treatAsSingleVideo)
                            if (multi.items.size > 1) {
                                _uiState.update {
                                    it.copy(
                                        downloaderState = DownloaderState.Idle,
                                        pendingCarouselPicker = multi
                                    )
                                }
                            } else {
                                // 1 imagen o 1 video directo por OkHttp (nunca manda fotos a yt-dlp)
                                dispatchBatchOrImageDownload(multi.items, multi.title, quality, loaded)
                            }
                        }

                        MultiMediaOutcome.NotMultiMedia -> {
                            _uiState.update { it.copy(isInspectingMedia = false) }
                            launchSingleDownload(url, platform, loaded, format, quality)
                        }
                    }
                }
                return
            }
        }

        launchSingleDownload(url, platform, loaded, format, quality)
    }

    fun toggleCarouselItem(itemId: String) {
        _uiState.update { state ->
            val current = state.selectedCarouselIds
            val next = if (current.contains(itemId)) current - itemId else current + itemId
            state.copy(selectedCarouselIds = next)
        }
    }

    fun selectAllCarouselItems() {
        val carousel = (_uiState.value.detectedContent as? DetectedContent.Carousel)?.result ?: return
        _uiState.update { state ->
            state.copy(selectedCarouselIds = carousel.items.map { it.id }.toSet())
        }
    }

    fun clearCarouselSelection() {
        _uiState.update { it.copy(selectedCarouselIds = emptySet()) }
    }

    fun toggleIncludeCarouselAudio(include: Boolean) {
        _uiState.update { it.copy(includeCarouselAudio = include) }
    }

    fun expandCarouselPicker() {
        val carousel = (_uiState.value.detectedContent as? DetectedContent.Carousel)?.result ?: return
        _uiState.update { it.copy(pendingCarouselPicker = carousel) }
    }

    fun dismissMediaPicker() {
        _uiState.update { it.copy(pendingCarouselPicker = null) }
    }

    fun downloadSelectedMediaItems(items: List<SelectableMediaItem>) {
        val state = _uiState.value
        val picker = state.pendingCarouselPicker
        _uiState.update { it.copy(pendingCarouselPicker = null) }
        if (items.isEmpty()) return

        val carousel = state.detectedContent as? DetectedContent.Carousel
        val queue = items.toMutableList()
        if (carousel != null && state.includeCarouselAudio) {
            buildCarouselBackgroundAudioItem(carousel.result)?.let { queue.add(it) }
        }

        val quality = state.selectedQuality
        val title = picker?.title ?: items.first().title ?: "Descarga múltiple"
        val loaded = (state.previewState as? PreviewState.Loaded)?.metadata
        dispatchBatchOrImageDownload(queue, title, quality, loaded)
    }

    private fun buildCarouselDownloadQueue(
        carousel: DetectedContent.Carousel,
        state: VideoPlusUiState
    ): List<SelectableMediaItem> {
        val list = carousel.result.items
            .filter { state.selectedCarouselIds.contains(it.id) }
            .toMutableList()
        if (state.includeCarouselAudio && carousel.hasAudio) {
            buildCarouselBackgroundAudioItem(carousel.result)?.let { list.add(it) }
        }
        return list
    }

    private fun buildCarouselBackgroundAudioItem(
        multi: MultiMediaExtractionResult
    ): SelectableMediaItem? {
        val audioUrl = multi.backgroundAudioUrl?.takeIf { it.isNotBlank() } ?: return null
        return SelectableMediaItem(
            id = "bg_audio",
            type = MediaItemType.VIDEO,
            downloadUrl = audioUrl,
            thumbnailUrl = multi.items.firstOrNull()?.thumbnailUrl,
            mimeType = "audio/mpeg",
            title = multi.backgroundAudioTitle ?: multi.title,
            author = multi.author,
            platform = multi.platform,
            isAudioTrack = true
        )
    }

    private fun dispatchBatchOrImageDownload(
        items: List<SelectableMediaItem>,
        title: String,
        quality: DownloadQuality,
        loaded: MediaMetadata?
    ) {
        val first = items.first()
        val meta = loaded ?: MediaMetadata(
            sourceUrl = first.downloadUrl,
            title = title,
            author = first.author ?: first.platform.displayName,
            thumbnailUrl = first.thumbnailUrl,
            durationSeconds = 0,
            durationFormatted = "--:--",
            platform = first.platform,
            isWatermarkFree = first.platform == MediaPlatform.TIKTOK
        )

        _uiState.update { current ->
            current.copy(
                previewState = PreviewState.Loaded(meta),
                downloaderState = DownloaderState.Downloading(
                    metadata = meta,
                    progress = DownloadProgress(
                        stage = DownloadStage.DOWNLOADING,
                        progressPercent = 0f,
                        speedText = if (items.size > 1) "1/${items.size} · Conectando" else "Conectando...",
                        etaText = "--:--"
                    )
                )
            )
        }

        DownloadService.startBatchDownload(
            context = app,
            items = items,
            batchTitle = title,
            quality = quality
        )
    }

    private fun launchSingleDownload(
        url: String,
        platform: MediaPlatform,
        loaded: MediaMetadata?,
        format: DownloadFormat,
        quality: DownloadQuality
    ) {
        val metadata = loaded ?: buildPlaceholderMeta(url, platform)

        // Si no había vista previa cargada (descarga rápida), busca en paralelo el título/miniatura
        if (loaded == null && shareMetadataJob?.isActive != true) {
            launchParallelShareMetadata(url, platform)
        }

        _uiState.update { current ->
            val clearedPreview = if (current.previewState is PreviewState.Loading) {
                if (!metadata.thumbnailUrl.isNullOrBlank()) {
                    PreviewState.Loaded(metadata)
                } else {
                    PreviewState.None
                }
            } else {
                current.previewState
            }
            current.copy(
                previewState = clearedPreview,
                downloaderState = DownloaderState.Downloading(
                    metadata = metadata,
                    progress = DownloadProgress(
                        stage = DownloadStage.DOWNLOADING,
                        progressPercent = 0f,
                        speedText = "Conectando...",
                        etaText = "--:--"
                    )
                )
            )
        }

        DownloadService.startDownload(
            context = app,
            metadata = metadata,
            format = format,
            quality = quality
        )
    }

    private fun buildPlaceholderMeta(url: String, platform: MediaPlatform): MediaMetadata {
        val quickYtThumb = if (platform == MediaPlatform.YOUTUBE) {
            PlatformDetector.extractYouTubeVideoId(url)?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
        } else {
            null
        }
        return MediaMetadata(
            sourceUrl = url,
            title = if (platform == MediaPlatform.YOUTUBE) "Video de YouTube" else "${platform.displayName} · Media",
            author = platform.displayName,
            thumbnailUrl = quickYtThumb,
            durationSeconds = 0,
            durationFormatted = "--:--",
            platform = platform,
            isWatermarkFree = (platform == MediaPlatform.TIKTOK)
        )
    }

    fun cancelDownload() {
        multiMediaProbeJob?.cancel()
        DownloadService.cancelActiveDownload(app)
        if (_uiState.value.downloaderState is DownloaderState.Downloading) {
            DownloadServiceCoordinator.resetToIdle()
            _uiState.update { it.copy(downloaderState = DownloaderState.Idle) }
        }
    }

    fun dismissTerminalState() {
        DownloadServiceCoordinator.resetToIdle()
        _uiState.update { state ->
            state.copy(downloaderState = DownloaderState.Idle)
        }
    }

    fun deleteHistoryItem(item: DownloadHistoryItem) {
        viewModelScope.launch {
            when (val res = mediaStoreManager.deleteMediaItem(item.contentUri)) {
                MediaDeleteResult.Deleted -> {
                    repository.removeHistoryItem(item.id)
                    _deleteFeedbackMessage.value = "Archivo eliminado del teléfono"
                }
                is MediaDeleteResult.RecoverablePermissionRequired -> {
                    pendingDeletionAction = PendingDeletionAction.Single(item)
                    _pendingDeleteRequest.value = res.intentSender
                }
                is MediaDeleteResult.Error -> {
                    _deleteFeedbackMessage.value = res.message
                }
            }
        }
    }

    fun clearHistoryListOnly() {
        viewModelScope.launch {
            repository.clearHistory()
            _deleteFeedbackMessage.value = "Lista del historial limpiada"
        }
    }

    fun clearHistoryAndDeleteFiles() {
        val snapshot = _uiState.value.history
        if (snapshot.isEmpty()) return
        viewModelScope.launch {
            when (val res = mediaStoreManager.deleteMediaItems(snapshot.map { it.contentUri })) {
                MediaDeleteResult.Deleted -> {
                    repository.clearHistory()
                    _deleteFeedbackMessage.value = "Archivos e historial eliminados del teléfono"
                }
                is MediaDeleteResult.RecoverablePermissionRequired -> {
                    pendingDeletionAction = PendingDeletionAction.Batch(snapshot)
                    _pendingDeleteRequest.value = res.intentSender
                }
                is MediaDeleteResult.Error -> {
                    _deleteFeedbackMessage.value = res.message
                }
            }
        }
    }

    fun onScopedDeletePermissionResult(granted: Boolean) {
        _pendingDeleteRequest.value = null
        val action = pendingDeletionAction
        pendingDeletionAction = null
        if (!granted || action == null) {
            if (!granted) {
                _deleteFeedbackMessage.value = "Permiso denegado; el archivo no se eliminó"
            }
            return
        }

        viewModelScope.launch {
            when (action) {
                is PendingDeletionAction.Single -> {
                    repository.removeHistoryItem(action.item.id)
                    _deleteFeedbackMessage.value = "Archivo eliminado del teléfono"
                }
                is PendingDeletionAction.Batch -> {
                    if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
                        when (val next = mediaStoreManager.deleteMediaItems(action.items.map { it.contentUri })) {
                            MediaDeleteResult.Deleted -> {
                                repository.clearHistory()
                                _deleteFeedbackMessage.value = "Archivos e historial eliminados del teléfono"
                            }
                            is MediaDeleteResult.RecoverablePermissionRequired -> {
                                pendingDeletionAction = action
                                _pendingDeleteRequest.value = next.intentSender
                            }
                            is MediaDeleteResult.Error -> {
                                _deleteFeedbackMessage.value = next.message
                            }
                        }
                    } else {
                        repository.clearHistory()
                        _deleteFeedbackMessage.value = "Archivos e historial eliminados del teléfono"
                    }
                }
            }
        }
    }

    fun consumeDeleteFeedback() {
        _deleteFeedbackMessage.value = null
    }

    fun setAutoDownloadOnShare(enabled: Boolean) {
        viewModelScope.launch {
            repository.setAutoDownloadOnShare(enabled)
        }
    }

    fun setAutoLoadPreview(enabled: Boolean) {
        viewModelScope.launch {
            repository.setAutoLoadPreview(enabled)
            if (!enabled) {
                previewJob?.cancel()
                _uiState.update { it.copy(previewState = PreviewState.None) }
            } else {
                val url = _uiState.value.extractedUrl
                if (url != null && !_uiState.value.isDownloading && _uiState.value.previewState is PreviewState.None) {
                    launchBackgroundPreview(url = url, debounceMs = 0L)
                }
            }
        }
    }

    fun setWifiOnlyDownloads(enabled: Boolean) {
        viewModelScope.launch {
            repository.setWifiOnlyDownloads(enabled)
        }
    }

    fun setAutoUpdateEngine(enabled: Boolean) {
        viewModelScope.launch {
            repository.setAutoUpdateEngine(enabled)
        }
    }

    fun saveCookieSession(platform: MediaPlatform, onResult: (Result<Unit>) -> Unit) {
        viewModelScope.launch {
            val result = cookieStore.saveNetscapeCookies(platform).map { Unit }
            onResult(result)
        }
    }

    fun clearCookieSession(platform: MediaPlatform) {
        viewModelScope.launch {
            cookieStore.clearSession(platform)
        }
    }

    fun hasAuthCookiesInWebView(platform: MediaPlatform): Boolean {
        return cookieStore.hasAuthCookiesInWebView(platform)
    }

    fun refreshTempCacheSize() {
        viewModelScope.launch {
            val size = repository.getTempCacheSizeBytes()
            _uiState.update { it.copy(tempCacheSizeBytes = size) }
        }
    }

    fun clearTempCache(onCompleted: (String) -> Unit = {}) {
        viewModelScope.launch {
            val freed = _uiState.value.tempCacheSizeBytes
            val remaining = repository.clearTempCache()
            _uiState.update { it.copy(tempCacheSizeBytes = remaining) }
            val freedText = if (freed <= 0L) "0 B" else PlatformDetector.formatFileSize(freed)
            onCompleted(freedText)
        }
    }

    fun updateYtDlpEngine() {
        if (_uiState.value.engineUpdateState is EngineUpdateUiState.Updating) return
        _uiState.update { it.copy(engineUpdateState = EngineUpdateUiState.Updating) }
        viewModelScope.launch {
            val feedback = when (val result = coordinator.updateEngine()) {
                is EngineUpdateResult.Updated -> {
                    repository.setLastEngineAutoUpdateMs(System.currentTimeMillis())
                    val ver = result.version?.let { " ($it)" }.orEmpty()
                    _uiState.update { it.copy(engineVersion = result.version ?: it.engineVersion) }
                    EngineUpdateUiState.Feedback("Motor actualizado$ver", isError = false)
                }

                is EngineUpdateResult.AlreadyUpToDate -> {
                    repository.setLastEngineAutoUpdateMs(System.currentTimeMillis())
                    val ver = result.version?.let { " ($it)" }.orEmpty()
                    _uiState.update { it.copy(engineVersion = result.version ?: it.engineVersion) }
                    EngineUpdateUiState.Feedback("yt-dlp al día$ver", isError = false)
                }

                is EngineUpdateResult.Error -> {
                    EngineUpdateUiState.Feedback(result.message, isError = true)
                }
            }
            _uiState.update { it.copy(engineUpdateState = feedback) }
        }
    }

    fun dismissEngineUpdateFeedback() {
        _uiState.update { it.copy(engineUpdateState = EngineUpdateUiState.Idle) }
    }

    private fun observeAppUpdates() {
        viewModelScope.launch {
            appUpdateManager.updateState.collect { updateState ->
                _uiState.update { it.copy(appUpdateState = updateState) }
            }
        }
        viewModelScope.launch {
            appUpdateManager.hasAvailableUpdate.collect { hasUpdate ->
                _uiState.update { it.copy(hasAvailableAppUpdate = hasUpdate) }
            }
        }
    }

    private fun launchSilentAppUpdateCheck() {
        viewModelScope.launch(Dispatchers.IO) {
            val result = appUpdateManager.checkForUpdates(silent = true)
            if (result is AppUpdateState.Available) {
                AppUpdateNotificationHelper.notifyIfNewVersion(app, result.release)
            }
        }
    }

    fun dismissUpdateBanner(versionName: String) {
        _uiState.update { it.copy(updateBannerDismissedForVersion = versionName) }
    }

    fun checkForAppUpdates() {
        if (_uiState.value.appUpdateState is AppUpdateState.Checking ||
            _uiState.value.appUpdateState is AppUpdateState.Downloading
        ) {
            _uiState.update { it.copy(showAppUpdateSheet = true) }
            return
        }
        viewModelScope.launch {
            val result = appUpdateManager.checkForUpdates(silent = false)
            if (result is AppUpdateState.Available || result is AppUpdateState.ReadyToInstall) {
                _uiState.update { it.copy(showAppUpdateSheet = true) }
            }
        }
    }

    fun openAppUpdateSheet() {
        _uiState.update { it.copy(showAppUpdateSheet = true) }
    }

    fun dismissAppUpdateSheet() {
        _uiState.update { it.copy(showAppUpdateSheet = false) }
    }

    fun downloadAppUpdate(release: AppUpdateRelease) {
        appUpdateManager.startDownload(release)
    }

    fun cancelAppUpdateDownload() {
        appUpdateManager.cancelDownload()
    }

    fun installDownloadedAppUpdate(apkFile: File, release: AppUpdateRelease) {
        appUpdateManager.launchInstaller(apkFile, release)
    }

    fun openUnknownSourcesSettings() {
        appUpdateManager.openUnknownSourcesSettings()
    }

    fun onAppResumed() {
        appUpdateManager.retryPendingInstallIfPermitted()
    }

    fun ensureHistoryItemHydrated(item: DownloadHistoryItem) {
        if (!hydratedItemIds.add(item.id)) return
        viewModelScope.launch {
            val needsTitle = PlatformDetector.isGenericTitle(item.title, item.platform)
            val needsFormat = item.formatLabel !in EXPLICIT_FORMAT_BADGES

            var resolvedDisplayName: String? = null
            var repairedTitle: String? = null
            var repairedFormat: String? = null

            if (needsTitle || needsFormat) {
                resolvedDisplayName = thumbnailManager.resolveDisplayNameFromContentUri(item.contentUri)
                    ?.takeIf { it.isNotBlank() }
                    ?: item.fileName.takeIf { it.isNotBlank() }

                if (needsTitle && !resolvedDisplayName.isNullOrBlank()) {
                    val cleaned = PlatformDetector.cleanTitleFromFileName(resolvedDisplayName)
                    if (cleaned.isNotBlank() && !PlatformDetector.isGenericTitle(cleaned, item.platform)) {
                        repairedTitle = cleaned
                    }
                }
                if (needsFormat) {
                    repairedFormat = PlatformDetector.resolveExplicitFormatBadge(
                        fileName = resolvedDisplayName ?: item.fileName,
                        mimeType = item.mimeType,
                        formatLabel = item.formatLabel,
                        isAudio = item.isAudio,
                        isImage = item.isImage
                    )
                }
            }

            val recoveredThumbPath = thumbnailManager.recoverThumbnailForHistoryItem(item)

            if (repairedTitle != null ||
                repairedFormat != null ||
                (recoveredThumbPath != null && recoveredThumbPath != item.localThumbnailPath)
            ) {
                repository.updateHistoryItemRepair(
                    id = item.id,
                    title = repairedTitle,
                    formatLabel = repairedFormat,
                    fileName = resolvedDisplayName,
                    localThumbnailPath = recoveredThumbPath
                )
            }
        }
    }

    private fun needsHistoryRepair(item: DownloadHistoryItem): Boolean {
        return item.localThumbnailPath.isNullOrBlank() ||
            PlatformDetector.isGenericTitle(item.title, item.platform) ||
            item.formatLabel !in EXPLICIT_FORMAT_BADGES
    }

    companion object {
        private val EXPLICIT_FORMAT_BADGES = setOf(
            "MP4", "MKV", "WEBM", "MOV", "3GP",
            "MP3", "M4A", "OPUS", "OGG", "WAV", "FLAC", "AAC",
            "JPG", "PNG", "WEBP", "GIF"
        )
    }

    private fun maybeRunAutoEngineUpdate() {
        if (autoUpdateChecked || !preferencesInitialized) return
        val prefs = _uiState.value.preferences
        if (!prefs.autoUpdateEngine || !isInternetAvailable()) return

        val fifteenDaysMs = 15L * 24L * 60L * 60L * 1000L
        val neverUpdated = prefs.lastEngineAutoUpdateMs == 0L
        val elapsed = System.currentTimeMillis() - prefs.lastEngineAutoUpdateMs
        if (!neverUpdated && elapsed < fifteenDaysMs) return

        autoUpdateChecked = true
        viewModelScope.launch {
            when (val result = coordinator.updateEngine()) {
                is EngineUpdateResult.Updated -> {
                    repository.setLastEngineAutoUpdateMs(System.currentTimeMillis())
                    _uiState.update { it.copy(engineVersion = result.version ?: it.engineVersion) }
                }
                is EngineUpdateResult.AlreadyUpToDate -> {
                    repository.setLastEngineAutoUpdateMs(System.currentTimeMillis())
                    _uiState.update { it.copy(engineVersion = result.version ?: it.engineVersion) }
                }
                is EngineUpdateResult.Error -> Unit
            }
        }
    }

    private fun isInternetAvailable(): Boolean {
        val cm = app.getSystemService(ConnectivityManager::class.java) ?: return false
        val network = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun isOnWifiNetwork(): Boolean {
        val cm = app.getSystemService(ConnectivityManager::class.java) ?: return false
        val network = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(network) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    private fun defaultQualityFor(format: DownloadFormat): DownloadQuality {
        return when (format) {
            DownloadFormat.VIDEO -> DownloadQuality.MAX
            DownloadFormat.AUDIO -> DownloadQuality.AUDIO_M4A
        }
    }
}
