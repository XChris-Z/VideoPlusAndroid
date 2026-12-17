package com.example.videoplus

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.videoplus.core.cookies.CookieStoreManager
import com.example.videoplus.core.engine.MediaPlatform
import com.example.videoplus.core.engine.PlatformDetector
import com.example.videoplus.core.theme.CanvasOled
import com.example.videoplus.core.theme.VideoPlusTheme
import com.example.videoplus.core.update.AppUpdateNotificationHelper
import com.example.videoplus.core.update.AppUpdateState
import com.example.videoplus.data.DownloadHistoryItem
import com.example.videoplus.ui.components.DownloadOptionsBottomSheet
import com.example.videoplus.ui.components.GlassPill
import com.example.videoplus.ui.components.GlassTone
import com.example.videoplus.ui.components.LiquidGlassBackground
import com.example.videoplus.ui.components.UpdateAvailableSheet
import com.example.videoplus.ui.components.VideoPlusBottomBar
import com.example.videoplus.ui.components.VideoPlusLogoMark
import com.example.videoplus.ui.components.VideoPlusTab
import com.example.videoplus.ui.player.AudioPlayerSheet
import com.example.videoplus.ui.player.ImageViewerScreen
import com.example.videoplus.ui.player.VideoPlayerScreen
import com.example.videoplus.ui.screens.CookieLoginScreen
import com.example.videoplus.ui.screens.HistoryScreen
import com.example.videoplus.ui.screens.HomeScreen
import com.example.videoplus.ui.screens.SettingsScreen
import com.example.videoplus.viewmodel.VideoPlusViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

class MainActivity : ComponentActivity() {

    private val viewModel: VideoPlusViewModel by viewModels()
    private val pendingShareText = MutableStateFlow<String?>(null)
    private val pendingShareFlow: StateFlow<String?> = pendingShareText.asStateFlow()
    private val pendingOpenUpdateSheet = MutableStateFlow(false)
    private val pendingOpenUpdateFlow: StateFlow<Boolean> = pendingOpenUpdateSheet.asStateFlow()

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        splashScreen.setKeepOnScreenCondition { false }
        splashScreen.setOnExitAnimationListener { splashView ->
            splashView.remove()
        }
        super.onCreate(savedInstanceState)

        val oledArgb = CanvasOled.toArgb()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(oledArgb),
            navigationBarStyle = SystemBarStyle.dark(oledArgb)
        )

        if (savedInstanceState == null) {
            extractSharedText(intent)?.let { pendingShareText.value = it }
            if (shouldOpenUpdateSheet(intent)) {
                pendingOpenUpdateSheet.value = true
            }
        }

        setContent {
            VideoPlusTheme {
                VideoPlusApp(
                    viewModel = viewModel,
                    pendingShareFlow = pendingShareFlow,
                    pendingOpenUpdateFlow = pendingOpenUpdateFlow,
                    onConsumeShare = { pendingShareText.value = null },
                    onConsumeOpenUpdate = { pendingOpenUpdateSheet.value = false }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractSharedText(intent)?.let { pendingShareText.value = it }
        if (shouldOpenUpdateSheet(intent)) {
            pendingOpenUpdateSheet.value = true
        }
    }

    private fun extractSharedText(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_SEND) return null
        if (intent.type?.startsWith("text/") != true) return null
        return intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }
    }

    private fun shouldOpenUpdateSheet(intent: Intent?): Boolean {
        return intent?.getBooleanExtra(AppUpdateNotificationHelper.EXTRA_OPEN_UPDATE_SHEET, false) == true
    }
}

@Composable
private fun VideoPlusApp(
    viewModel: VideoPlusViewModel,
    pendingShareFlow: StateFlow<String?>,
    pendingOpenUpdateFlow: StateFlow<Boolean>,
    onConsumeShare: () -> Unit,
    onConsumeOpenUpdate: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val pendingShare by pendingShareFlow.collectAsStateWithLifecycle()
    val pendingOpenUpdate by pendingOpenUpdateFlow.collectAsStateWithLifecycle()
    val pendingDeleteIntentSender by viewModel.pendingDeleteRequest.collectAsStateWithLifecycle()
    val deleteFeedback by viewModel.deleteFeedbackMessage.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val currentTab = VideoPlusTab.entries.find { it.route == currentRoute } ?: VideoPlusTab.Downloader
    val context = LocalContext.current

    var showEntranceSplash by remember { mutableStateOf(true) }
    var pendingDownloadAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var playingVideoItem by remember { mutableStateOf<DownloadHistoryItem?>(null) }
    var playingAudioItem by remember { mutableStateOf<DownloadHistoryItem?>(null) }
    var viewingImageItem by remember { mutableStateOf<DownloadHistoryItem?>(null) }
    var activeCookiePlatform by remember { mutableStateOf<MediaPlatform?>(null) }

    val openMediaPlayer: (DownloadHistoryItem) -> Unit = { item ->
        when {
            item.isImage -> viewingImageItem = item
            item.isAudio -> playingAudioItem = item
            else -> playingVideoItem = item
        }
    }

    LaunchedEffect(pendingShare) {
        if (pendingShare != null) {
            showEntranceSplash = false
        }
    }

    LaunchedEffect(Unit) {
        if (!showEntranceSplash) return@LaunchedEffect
        val startMs = System.currentTimeMillis()
        withTimeoutOrNull(750L) {
            viewModel.uiState.first { it.engineInitState !is EngineInitState.Initializing }
        }
        val elapsedMs = System.currentTimeMillis() - startMs
        val remainingMs = (560L - elapsedMs).coerceAtLeast(0L)
        if (remainingMs > 0L) {
            delay(remainingMs)
        }
        showEntranceSplash = false
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        val action = pendingDownloadAction
        pendingDownloadAction = null
        action?.invoke()
    }

    val runWithNotificationPermission: (() -> Unit) -> Unit = { action ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                action()
            } else {
                pendingDownloadAction = action
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            action()
        }
    }

    val navigateToTab: (VideoPlusTab) -> Unit = { tab ->
        navController.navigate(tab.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onAppResumed()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val updatePermissionNotice =
        (uiState.appUpdateState as? AppUpdateState.ReadyToInstall)?.permissionRequired == true
    LaunchedEffect(updatePermissionNotice) {
        if (updatePermissionNotice) {
            Toast.makeText(
                context,
                "Activa 'Permitir desde esta fuente' para instalar la actualización",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    val scopedDeleteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.onScopedDeletePermissionResult(result.resultCode == Activity.RESULT_OK)
    }

    LaunchedEffect(pendingDeleteIntentSender) {
        val sender = pendingDeleteIntentSender ?: return@LaunchedEffect
        scopedDeleteLauncher.launch(IntentSenderRequest.Builder(sender).build())
    }

    LaunchedEffect(deleteFeedback) {
        val msg = deleteFeedback ?: return@LaunchedEffect
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        viewModel.consumeDeleteFeedback()
    }

    LaunchedEffect(pendingOpenUpdate) {
        if (!pendingOpenUpdate) return@LaunchedEffect
        showEntranceSplash = false
        viewModel.openAppUpdateSheet()
        if (uiState.appUpdateState !is AppUpdateState.Available &&
            uiState.appUpdateState !is AppUpdateState.Downloading &&
            uiState.appUpdateState !is AppUpdateState.ReadyToInstall
        ) {
            viewModel.checkForAppUpdates()
        }
        onConsumeOpenUpdate()
    }

    LaunchedEffect(pendingShare) {
        val shared = pendingShare ?: return@LaunchedEffect
        navigateToTab(VideoPlusTab.Downloader)
        viewModel.onIncomingShareText(shared)
        onConsumeShare()
    }

    LiquidGlassBackground {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing.only(
                WindowInsetsSides.Top + WindowInsetsSides.Horizontal
            ),
            bottomBar = {
                if (!showEntranceSplash &&
                    playingVideoItem == null &&
                    viewingImageItem == null &&
                    activeCookiePlatform == null
                ) {
                    VideoPlusBottomBar(
                        currentTab = currentTab,
                        onSelectTab = navigateToTab,
                        showSettingsBadge = uiState.hasAvailableAppUpdate
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                NavHost(
                    navController = navController,
                    startDestination = VideoPlusTab.Downloader.route
                ) {
                    composable(VideoPlusTab.Downloader.route) {
                        HomeScreen(
                            uiState = uiState,
                            onUrlChanged = viewModel::onUrlChanged,
                            onPasteUrl = viewModel::onPasteUrl,
                            onClearUrl = viewModel::onClearUrl,
                            onOpenDownloadOptions = viewModel::openDownloadOptions,
                            onCancelDownload = viewModel::cancelDownload,
                            onDismissTerminalState = viewModel::dismissTerminalState,
                            onPlayMedia = openMediaPlayer,
                            onToggleCarouselItem = viewModel::toggleCarouselItem,
                            onSelectAllCarousel = viewModel::selectAllCarouselItems,
                            onClearCarousel = viewModel::clearCarouselSelection,
                            onToggleIncludeCarouselAudio = viewModel::toggleIncludeCarouselAudio,
                            onOpenUpdateSheet = viewModel::openAppUpdateSheet,
                            onDismissUpdateBanner = viewModel::dismissUpdateBanner
                        )
                    }

                    composable(VideoPlusTab.History.route) {
                        HistoryScreen(
                            history = uiState.history,
                            onPlayItem = openMediaPlayer,
                            onDeleteItem = viewModel::deleteHistoryItem,
                            onClearListOnly = viewModel::clearHistoryListOnly,
                            onClearAllWithFiles = viewModel::clearHistoryAndDeleteFiles,
                            onNavigateToDownloader = { navigateToTab(VideoPlusTab.Downloader) },
                            onEnsureItemHydrated = viewModel::ensureHistoryItemHydrated
                        )
                    }

                    composable(VideoPlusTab.Settings.route) {
                        SettingsScreen(
                            uiState = uiState,
                            onToggleAutoDownloadOnShare = viewModel::setAutoDownloadOnShare,
                            onToggleAutoLoadPreview = viewModel::setAutoLoadPreview,
                            onSelectDefaultFormatAndQuality = viewModel::onSelectFormatAndQuality,
                            onToggleWifiOnly = viewModel::setWifiOnlyDownloads,
                            onClearTempCache = viewModel::clearTempCache,
                            onToggleAutoUpdateEngine = viewModel::setAutoUpdateEngine,
                            onUpdateEngine = viewModel::updateYtDlpEngine,
                            onDismissUpdateFeedback = viewModel::dismissEngineUpdateFeedback,
                            onLoginWithCookies = { platform -> activeCookiePlatform = platform },
                            onLogoutCookies = viewModel::clearCookieSession,
                            onCheckAppUpdates = viewModel::checkForAppUpdates,
                            onOpenAppUpdateSheet = viewModel::openAppUpdateSheet
                        )
                    }
                }
            }
        }

        // Reproductor de Música integrado
        playingAudioItem?.let { audioItem ->
            val audioList = remember(uiState.history) {
                uiState.history.filter { it.isAudio }
            }
            AudioPlayerSheet(
                initialItem = audioItem,
                audioPlaylist = audioList,
                onDismiss = { playingAudioItem = null }
            )
        }

        // Reproductor de Video integrado estilo YouTube
        playingVideoItem?.let { videoItem ->
            VideoPlayerScreen(
                item = videoItem,
                onClose = { playingVideoItem = null },
                onDeleteItem = viewModel::deleteHistoryItem
            )
        }

        // Visor nativo de Imágenes (JPG, PNG, WEBP, GIF animado) con pinch-to-zoom y pager
        viewingImageItem?.let { imageItem ->
            val imageList = remember(uiState.history) {
                uiState.history.filter { it.isImage }
            }
            ImageViewerScreen(
                initialItem = imageItem,
                imagePlaylist = imageList,
                onDeleteItem = viewModel::deleteHistoryItem,
                onClose = { viewingImageItem = null }
            )
        }

        // Hoja modal estilo Snaptube unificada (calidad / audio / carrusel / diagnóstico)
        if (uiState.showDownloadOptionsSheet) {
            val activeUrl = uiState.extractedUrl ?: PlatformDetector.extractUrl(uiState.urlInput)
            val sheetPlatform = uiState.detectedPlatform
                ?: activeUrl?.let { PlatformDetector.detectPlatform(it) }
                ?: MediaPlatform.OTHER
            DownloadOptionsBottomSheet(
                platform = sheetPlatform,
                detectedContent = uiState.detectedContent,
                previewTitle = uiState.activePreviewMetadata?.title,
                previewAuthor = uiState.activePreviewMetadata?.author,
                previewThumbnailUrl = uiState.activePreviewMetadata?.thumbnailUrl,
                previewDuration = uiState.activePreviewMetadata?.durationFormatted,
                isInspecting = uiState.isInspectingMedia,
                mediaExtractionError = uiState.mediaExtractionError,
                currentQuality = uiState.selectedQuality,
                selectedCarouselIds = uiState.selectedCarouselIds,
                openedForDownload = uiState.optionsSheetOpenedForDownload,
                onToggleCarouselItem = viewModel::toggleCarouselItem,
                onSelectAllCarousel = viewModel::selectAllCarouselItems,
                onClearCarouselSelection = viewModel::clearCarouselSelection,
                onSelectQuality = { format, quality ->
                    viewModel.onSelectFormatAndQuality(format, quality)
                    viewModel.dismissDownloadOptions()
                },
                onConfirmSingleVideoOrAudio = { format, quality ->
                    runWithNotificationPermission {
                        viewModel.confirmFormatAndDownload(format, quality)
                    }
                },
                onDownloadSingleImage = { item ->
                    runWithNotificationPermission {
                        viewModel.downloadSingleImageFromSheet(item)
                    }
                },
                onDownloadCarouselSelection = { videoQuality ->
                    runWithNotificationPermission {
                        viewModel.downloadCarouselFromSheet(videoQuality)
                    }
                },
                onRetryInspection = viewModel::retryMediaInspection,
                onOpenSettingsSessions = {
                    viewModel.dismissDownloadOptions()
                    navigateToTab(VideoPlusTab.Settings)
                },
                onFallbackYtDlp = { format, quality ->
                    runWithNotificationPermission {
                        viewModel.forceFallbackYtDlpDownload(format, quality)
                    }
                },
                onDismiss = viewModel::dismissDownloadOptions
            )
        }

        // Hoja modal de actualización desde GitHub Releases
        if (uiState.showAppUpdateSheet) {
            UpdateAvailableSheet(
                updateState = uiState.appUpdateState,
                onDownloadAndInstall = viewModel::downloadAppUpdate,
                onCancelDownload = viewModel::cancelAppUpdateDownload,
                onInstallNow = viewModel::installDownloadedAppUpdate,
                onOpenPermissionSettings = viewModel::openUnknownSourcesSettings,
                onRetryCheck = viewModel::checkForAppUpdates,
                onDismiss = viewModel::dismissAppUpdateSheet
            )
        }

        // Gestor de inicio de sesión WebView 100% local (Cookies Netscape)
        activeCookiePlatform?.let { platform ->
            val config = remember(platform) {
                CookieStoreManager.getInstance(context).getConfig(platform)
            }
            if (config != null) {
                CookieLoginScreen(
                    config = config,
                    hasAuthCookies = { viewModel.hasAuthCookiesInWebView(platform) },
                    onAutoSaveSession = {
                        viewModel.saveCookieSession(platform) { }
                    },
                    onSaveAndClose = {
                        viewModel.saveCookieSession(platform) { result ->
                            result.onSuccess {
                                Toast.makeText(
                                    context,
                                    "Sesión guardada localmente para ${config.displayName}",
                                    Toast.LENGTH_SHORT
                                ).show()
                                activeCookiePlatform = null
                            }.onFailure { err ->
                                Toast.makeText(
                                    context,
                                    err.localizedMessage ?: "No se pudieron guardar las cookies",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    },
                    onClose = { activeCookiePlatform = null }
                )
            }
        }

        AnimatedVisibility(
            visible = showEntranceSplash,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(220))
        ) {
            AnimatedSplashOverlay(engineInitState = uiState.engineInitState)
        }
    }
}

@Composable
private fun AnimatedSplashOverlay(engineInitState: EngineInitState) {
    val contentFade = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        contentFade.animateTo(1f, animationSpec = tween(250))
    }

    LiquidGlassBackground {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center
                ) {
                    val glowColor = VideoPlusTheme.colors.accentPrimary.copy(alpha = 0.28f)
                    Canvas(
                        modifier = Modifier
                            .size(164.dp)
                            .alpha(contentFade.value)
                    ) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(glowColor, Color.Transparent),
                                radius = size.minDimension / 2f
                            )
                        )
                    }
                    VideoPlusLogoMark(size = 80.dp)
                }

                Text(
                    text = "VideoPlus",
                    style = MaterialTheme.typography.headlineMedium,
                    color = VideoPlusTheme.colors.textPrimary,
                    modifier = Modifier.alpha(contentFade.value)
                )

                val statusLabel = when (engineInitState) {
                    EngineInitState.Initializing -> "Inicializando motor..."
                    EngineInitState.Ready -> "Motor listo"
                    is EngineInitState.Error -> "Iniciando modo seguro"
                }
                val tone = when (engineInitState) {
                    EngineInitState.Initializing -> GlassTone.Telemetry
                    EngineInitState.Ready -> GlassTone.Success
                    is EngineInitState.Error -> GlassTone.Warning
                }
                GlassPill(
                    label = statusLabel,
                    tone = tone,
                    modifier = Modifier.alpha(contentFade.value)
                )
            }
        }
    }
}
