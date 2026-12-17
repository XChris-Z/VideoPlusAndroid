package com.example.videoplus.ui.screens

import android.content.ClipData
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.example.videoplus.EngineInitState
import com.example.videoplus.core.engine.DetectedContent
import com.example.videoplus.core.engine.DownloadFormat
import com.example.videoplus.core.engine.DownloadProgress
import com.example.videoplus.core.engine.DownloadQuality
import com.example.videoplus.core.engine.MediaItemType
import com.example.videoplus.core.engine.MediaMetadata
import com.example.videoplus.core.engine.MediaPlatform
import com.example.videoplus.core.engine.PlatformDetector
import com.example.videoplus.core.engine.SelectableMediaItem
import com.example.videoplus.core.theme.VideoPlusTheme
import com.example.videoplus.core.update.AppUpdateState
import com.example.videoplus.data.DownloadHistoryItem
import com.example.videoplus.ui.components.GlassCard
import com.example.videoplus.ui.components.GlassDangerButton
import com.example.videoplus.ui.components.GlassMonospaceBadge
import com.example.videoplus.ui.components.GlassPill
import com.example.videoplus.ui.components.GlassPrimaryButton
import com.example.videoplus.ui.components.GlassProgressBar
import com.example.videoplus.ui.components.GlassTone
import com.example.videoplus.ui.components.VideoPlusHeader
import com.example.videoplus.ui.utils.MediaIntentHelper
import com.example.videoplus.viewmodel.DownloaderState
import com.example.videoplus.viewmodel.PreviewState
import com.example.videoplus.viewmodel.VideoPlusUiState
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun HomeScreen(
    uiState: VideoPlusUiState,
    onUrlChanged: (String) -> Unit,
    onPasteUrl: (String) -> Unit,
    onClearUrl: () -> Unit,
    onOpenDownloadOptions: (Boolean) -> Unit,
    onCancelDownload: () -> Unit,
    onDismissTerminalState: () -> Unit,
    onPlayMedia: (DownloadHistoryItem) -> Unit,
    modifier: Modifier = Modifier,
    onToggleCarouselItem: (String) -> Unit = {},
    onSelectAllCarousel: () -> Unit = {},
    onClearCarousel: () -> Unit = {},
    onToggleIncludeCarouselAudio: (Boolean) -> Unit = {},
    onOpenUpdateSheet: () -> Unit = {},
    onDismissUpdateBanner: (String) -> Unit = {}
) {
    val colors = VideoPlusTheme.colors
    val spacing = VideoPlusTheme.spacing
    val scrollState = rememberScrollState()

    val (engineLabel, engineTone) = when (uiState.engineInitState) {
        EngineInitState.Initializing -> "Iniciando" to GlassTone.Telemetry
        EngineInitState.Ready -> "Listo" to GlassTone.Success
        is EngineInitState.Error -> "Error" to GlassTone.Error
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(
                start = spacing.screenHorizontal,
                end = spacing.screenHorizontal,
                top = spacing.screenVertical,
                bottom = spacing.bottomBarClearance
            ),
        verticalArrangement = Arrangement.spacedBy(spacing.sectionGap)
    ) {
        VideoPlusHeader(
            engineStatusLabel = engineLabel,
            engineStatusTone = engineTone
        )

        val bannerRelease = (uiState.appUpdateState as? AppUpdateState.Available)?.release
            ?: (uiState.appUpdateState as? AppUpdateState.ReadyToInstall)?.release
        var lastShownRelease by remember { mutableStateOf(bannerRelease) }
        if (bannerRelease != null) {
            lastShownRelease = bannerRelease
        }
        val showUpdatePill = bannerRelease != null &&
            uiState.updateBannerDismissedForVersion != bannerRelease.versionName

        AnimatedVisibility(
            visible = showUpdatePill,
            enter = fadeIn(tween(220)) + slideInVertically(tween(220)) { -it / 3 },
            exit = fadeOut(tween(180)) + shrinkVertically(tween(180))
        ) {
            val activeRelease = bannerRelease ?: lastShownRelease
            if (activeRelease != null) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.glassSurface)
                            .border(
                                width = 0.9.dp,
                                brush = Brush.horizontalGradient(
                                    listOf(
                                        colors.accentPrimary.copy(alpha = 0.72f),
                                        colors.purpleGlassBorder
                                    )
                                ),
                                shape = RoundedCornerShape(999.dp)
                            )
                            .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = colors.accentPrimarySoft,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "v${activeRelease.versionName} disponible",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(onClick = onOpenUpdateSheet),
                            shape = RoundedCornerShape(999.dp),
                            color = colors.purpleGlassFill,
                            border = BorderStroke(0.8.dp, colors.purpleGlassBorder)
                        ) {
                            Text(
                                text = "Actualizar",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        IconButton(
                            onClick = { onDismissUpdateBanner(activeRelease.versionName) },
                            modifier = Modifier.size(22.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Ocultar aviso",
                                tint = colors.textSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }

        // --- Zona principal del enlace ---
        UrlGlassInputCard(
            urlInput = uiState.urlInput,
            detectedPlatform = uiState.detectedPlatform,
            enabled = !uiState.isDownloading,
            onUrlChanged = onUrlChanged,
            onPasteUrl = onPasteUrl,
            onClearUrl = onClearUrl,
            onKeyboardGo = {
                if (uiState.hasValidUrl && !uiState.isDownloading) {
                    onOpenDownloadOptions(true)
                }
            }
        )

        // --- Nota minimalista TikTok ---
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = colors.accentPrimarySoft,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = "TikTok prioriza máxima calidad sin marca de agua · Compatible con YouTube, Instagram y X",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
            )
        }

        // --- Vista previa adaptativa según contenido detectado ---
        val carouselContent = uiState.detectedContent as? DetectedContent.Carousel
        val previewMeta = uiState.activePreviewMetadata
        if (carouselContent != null) {
            CarouselGlassCard(
                carousel = carouselContent,
                selectedIds = uiState.selectedCarouselIds,
                includeAudio = uiState.includeCarouselAudio,
                enabled = !uiState.isDownloading,
                onToggleItem = onToggleCarouselItem,
                onSelectAll = onSelectAllCarousel,
                onClearSelection = onClearCarousel,
                onExpand = { onOpenDownloadOptions(true) },
                onToggleAudio = onToggleIncludeCarouselAudio
            )
        } else if (previewMeta != null) {
            MediaPreviewGlassCard(metadata = previewMeta)
        } else if (uiState.previewState is PreviewState.Loading && !uiState.isDownloading) {
            SilentPreviewLoadingStrip(
                label = if (uiState.isInspectingMedia) {
                    "Analizando publicación..."
                } else {
                    "Cargando vista previa en segundo plano..."
                }
            )
        }

        // --- Telemetría de descarga, éxito o error ---
        AnimatedContent(
            targetState = uiState.downloaderState,
            contentKey = { it::class },
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "downloaderStatusContent"
        ) { dlState ->
            when (dlState) {
                DownloaderState.Idle -> {
                    Spacer(modifier = Modifier.height(0.dp))
                }

                is DownloaderState.Downloading -> {
                    DownloadTelemetryGlassCard(
                        progress = dlState.progress,
                        onCancel = onCancelDownload
                    )
                }

                is DownloaderState.Success -> {
                    SuccessGlassCard(
                        item = dlState.item,
                        batchCount = dlState.batchCount,
                        onPlay = { onPlayMedia(dlState.item) },
                        onDismiss = onDismissTerminalState
                    )
                }

                is DownloaderState.Error -> {
                    ErrorGlassCard(
                        message = dlState.message,
                        fullLog = dlState.fullLog,
                        onRetry = { onOpenDownloadOptions(true) },
                        onDismiss = onDismissTerminalState
                    )
                }
            }
        }

        // --- Selector adaptativo de formato/calidad ---
        val isSingleImage = uiState.detectedContent is DetectedContent.SingleImage
        val needsVideoAudioOptions = carouselContent == null && !isSingleImage ||
            (carouselContent != null && (uiState.hasSelectedVideoInCarousel || (carouselContent.hasAudio && uiState.includeCarouselAudio)))

        if (isSingleImage) {
            ImageOriginalQualityRow(
                title = "Imagen · Calidad original (JPG/PNG)",
                subtitle = "Se guardará directo en Pictures/VideoPlus"
            )
        } else if (carouselContent != null && !needsVideoAudioOptions) {
            ImageOriginalQualityRow(
                title = "Solo fotos · Calidad original (JPG/PNG)",
                subtitle = "Sin compresión extra · Pictures/VideoPlus"
            )
        } else {
            FormatSummaryGlassRow(
                selectedFormat = uiState.selectedFormat,
                selectedQuality = uiState.selectedQuality,
                enabled = !uiState.isDownloading,
                onClick = { onOpenDownloadOptions(false) }
            )
        }

        // --- Botón CTA principal adaptativo ---
        val totalCarouselCount = if (carouselContent != null) {
            uiState.selectedCarouselItems.size +
                if (carouselContent.hasAudio && uiState.includeCarouselAudio) 1 else 0
        } else 0

        val ctaText = when {
            uiState.isDownloading -> "Descargando..."
            carouselContent != null -> "DESCARGAR SELECCIONADOS ($totalCarouselCount)"
            isSingleImage -> "DESCARGAR IMAGEN"
            else -> "INICIAR DESCARGA"
        }
        val ctaEnabled = when {
            uiState.isDownloading -> false
            carouselContent != null -> totalCarouselCount > 0
            else -> uiState.hasValidUrl
        }

        GlassPrimaryButton(
            text = ctaText,
            enabled = ctaEnabled,
            icon = Icons.Rounded.Download,
            onClick = { onOpenDownloadOptions(true) }
        )
    }
}

@Composable
private fun UrlGlassInputCard(
    urlInput: String,
    detectedPlatform: MediaPlatform?,
    enabled: Boolean,
    onUrlChanged: (String) -> Unit,
    onPasteUrl: (String) -> Unit,
    onClearUrl: () -> Unit,
    onKeyboardGo: () -> Unit
) {
    val colors = VideoPlusTheme.colors
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val keyboard = LocalSoftwareKeyboardController.current
    val context = LocalContext.current

    GlassCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "ENLACE",
                style = VideoPlusTheme.hudTypography.sectionHeader,
                color = colors.textSecondary
            )
            if (detectedPlatform != null) {
                val tone = when (detectedPlatform) {
                    MediaPlatform.TIKTOK -> GlassTone.Purple
                    MediaPlatform.YOUTUBE -> GlassTone.Error
                    MediaPlatform.INSTAGRAM -> GlassTone.Warning
                    MediaPlatform.X_TWITTER -> GlassTone.Telemetry
                    MediaPlatform.OTHER -> GlassTone.Neutral
                }
                GlassPill(label = detectedPlatform.displayName, tone = tone)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Caja limpia del enlace con botón X integrado y centrado al extremo derecho
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.glassControlFill)
                .border(0.8.dp, colors.glassDivider, RoundedCornerShape(14.dp))
                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (urlInput.isEmpty()) {
                    Text(
                        text = "Pega un enlace aquí...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = urlInput,
                    onValueChange = onUrlChanged,
                    enabled = enabled,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary),
                    cursorBrush = SolidColor(colors.accentPrimarySoft),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Go
                    ),
                    keyboardActions = KeyboardActions(
                        onGo = {
                            keyboard?.hide()
                            onKeyboardGo()
                        }
                    )
                )
            }

            if (urlInput.isNotEmpty() && enabled) {
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClearUrl()
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Limpiar",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Fila separada y equilibrada para Pegar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (urlInput.isBlank()) "Listo para pegar desde el portapapeles" else "Enlace detectado",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            GlassPillButton(
                label = "Pegar",
                icon = Icons.Rounded.ContentPaste,
                enabled = enabled,
                onClick = {
                    scope.launch {
                        val clipText = clipboard.getClipEntry()
                            ?.clipData
                            ?.takeIf { it.itemCount > 0 }
                            ?.getItemAt(0)
                            ?.coerceToText(context)
                            ?.toString()
                            .orEmpty()
                        if (clipText.isNotBlank()) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            keyboard?.hide()
                            onPasteUrl(clipText)
                        } else {
                            Toast.makeText(context, "El portapapeles está vacío", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun SilentPreviewLoadingStrip(
    label: String = "Cargando vista previa en segundo plano..."
) {
    val colors = VideoPlusTheme.colors
    GlassCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        LinearProgressIndicator(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(999.dp)),
            color = colors.accentPrimarySoft,
            trackColor = colors.glassControlFill
        )
    }
}

@Composable
private fun FormatSummaryGlassRow(
    selectedFormat: DownloadFormat,
    selectedQuality: DownloadQuality,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val colors = VideoPlusTheme.colors
    val icon = if (selectedFormat == DownloadFormat.AUDIO) {
        Icons.Rounded.MusicNote
    } else {
        Icons.Rounded.HighQuality
    }

    GlassCard(
        onClick = if (enabled) onClick else null,
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.purpleGlassFill)
                        .border(0.8.dp, colors.purpleGlassBorder, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = colors.accentPrimarySoft,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "${selectedFormat.label} · ${selectedQuality.label}",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = selectedQuality.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            GlassPill(
                label = "Cambiar",
                tone = GlassTone.Neutral,
                showLed = false
            )
        }
    }
}

@Composable
private fun MediaPreviewGlassCard(metadata: MediaMetadata) {
    val colors = VideoPlusTheme.colors
    GlassCard(contentPadding = PaddingValues(14.dp)) {
        if (!metadata.thumbnailUrl.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.glassControlFill)
            ) {
                AsyncImage(
                    model = metadata.thumbnailUrl,
                    contentDescription = metadata.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                if (metadata.isWatermarkFree) {
                    GlassPill(
                        label = "Sin marca de agua",
                        tone = GlassTone.Purple,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                    )
                }
                if (metadata.resolutionLabel != null) {
                    GlassMonospaceBadge(
                        text = metadata.resolutionLabel,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.dp)
                    )
                }
                if (metadata.durationFormatted != "--:--") {
                    GlassMonospaceBadge(
                        text = metadata.durationFormatted,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }

        Text(
            text = metadata.title,
            style = MaterialTheme.typography.titleMedium,
            color = colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = metadata.author,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = colors.accentPrimarySoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (metadata.thumbnailUrl.isNullOrBlank() && metadata.isWatermarkFree) {
                GlassPill(label = "Sin marca de agua", tone = GlassTone.Purple)
            }
        }
    }
}

@Composable
private fun ImageOriginalQualityRow(
    title: String,
    subtitle: String
) {
    val colors = VideoPlusTheme.colors
    GlassCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.successSurface)
                    .border(0.8.dp, colors.successBorder, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Image,
                    contentDescription = null,
                    tint = Color(0xFF6EE7B7),
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun CarouselGlassCard(
    carousel: DetectedContent.Carousel,
    selectedIds: Set<String>,
    includeAudio: Boolean,
    enabled: Boolean,
    onToggleItem: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onExpand: () -> Unit,
    onToggleAudio: (Boolean) -> Unit
) {
    val colors = VideoPlusTheme.colors
    val result = carousel.result
    val selectedCount = result.items.count { selectedIds.contains(it.id) }

    GlassCard(contentPadding = PaddingValues(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = result.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${result.author} · $selectedCount de ${result.items.size} seleccionados",
                    style = VideoPlusTheme.hudTypography.telemetryCaption,
                    color = colors.accentPrimarySoft
                )
            }

            OutlinedButton(
                onClick = onExpand,
                enabled = enabled,
                shape = RoundedCornerShape(999.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                border = BorderStroke(0.8.dp, colors.purpleGlassBorder),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = colors.purpleGlassFill,
                    contentColor = Color(0xFFE9D5FF)
                ),
                modifier = Modifier.height(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.OpenInFull,
                    contentDescription = null,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = "Expandir selector",
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassPill(
                label = "Seleccionar todo",
                tone = GlassTone.Purple,
                showLed = false,
                onClick = if (enabled) onSelectAll else null
            )
            GlassPill(
                label = "Ninguno",
                tone = GlassTone.Neutral,
                showLed = false,
                onClick = if (enabled) onClearSelection else null
            )
            if (carousel.hasAudio) {
                GlassPill(
                    label = if (includeAudio) "Audio MP3 ✓" else "+ Audio",
                    tone = if (includeAudio) GlassTone.Success else GlassTone.Neutral,
                    showLed = includeAudio,
                    onClick = if (enabled) { { onToggleAudio(!includeAudio) } } else null
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(horizontal = 2.dp)
        ) {
            items(items = result.items, key = { it.id }) { item ->
                val isSelected = selectedIds.contains(item.id)
                CarouselInlineThumbTile(
                    item = item,
                    selected = isSelected,
                    enabled = enabled,
                    onClick = { onToggleItem(item.id) }
                )
            }
        }
    }
}

@Composable
private fun CarouselInlineThumbTile(
    item: SelectableMediaItem,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val colors = VideoPlusTheme.colors
    val shape = RoundedCornerShape(14.dp)
    val borderColor = if (selected) colors.accentPrimarySoft else colors.glassBorderTop

    Box(
        modifier = Modifier
            .size(width = 96.dp, height = 114.dp)
            .clip(shape)
            .background(colors.glassControlFill)
            .border(if (selected) 1.6.dp else 0.8.dp, borderColor, shape)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        val thumb = item.thumbnailUrl ?: if (item.type == MediaItemType.IMAGE) item.downloadUrl else null
        if (!thumb.isNullOrBlank()) {
            AsyncImage(
                model = thumb,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = if (item.type == MediaItemType.IMAGE) Icons.Rounded.Image else Icons.Rounded.VideoFile,
                contentDescription = null,
                tint = colors.accentPrimarySoft,
                modifier = Modifier
                    .size(26.dp)
                    .align(Alignment.Center)
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .size(20.dp)
                .clip(CircleShape)
                .background(if (selected) colors.accentPrimary else Color.Black.copy(alpha = 0.55f))
                .border(0.9.dp, Color.White.copy(alpha = 0.75f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(13.dp)
                )
            }
        }

        val badgeText = when (item.type) {
            MediaItemType.IMAGE -> "FOTO"
            MediaItemType.VIDEO -> item.durationLabel?.let { "VIDEO · $it" } ?: "VIDEO"
        }
        val badgeColor = if (item.type == MediaItemType.IMAGE) {
            colors.success.copy(alpha = 0.88f)
        } else {
            colors.accentPrimary.copy(alpha = 0.90f)
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(6.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(badgeColor)
                .padding(horizontal = 5.dp, vertical = 2.dp)
        ) {
            Text(
                text = badgeText,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun DownloadTelemetryGlassCard(
    progress: DownloadProgress,
    onCancel: () -> Unit
) {
    val colors = VideoPlusTheme.colors
    GlassCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = progress.stage.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary
                )
                progress.engineLabel?.takeIf { it.isNotBlank() }?.let { engineTag ->
                    val engineTone = if (engineTag.contains("rápido", ignoreCase = true)) {
                        GlassTone.Success
                    } else {
                        GlassTone.Neutral
                    }
                    GlassPill(
                        label = engineTag,
                        tone = engineTone,
                        showLed = false
                    )
                }
            }
            GlassPill(
                label = "${progress.speedText} · ETA ${progress.etaText}",
                tone = GlassTone.Telemetry
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = "${String.format(Locale.US, "%.1f", progress.progressPercent)}%",
            style = VideoPlusTheme.hudTypography.telemetryHero,
            color = colors.textPrimary
        )

        Spacer(modifier = Modifier.height(10.dp))
        GlassProgressBar(progress = progress.progressFraction)
        Spacer(modifier = Modifier.height(14.dp))

        GlassDangerButton(
            text = "Cancelar",
            onClick = onCancel,
            icon = Icons.Rounded.Close,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun SuccessGlassCard(
    item: DownloadHistoryItem,
    batchCount: Int,
    onPlay: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = VideoPlusTheme.colors
    val context = LocalContext.current
    val formatBadge = remember(item.fileName, item.mimeType, item.formatLabel, item.isAudio, item.isImage) {
        PlatformDetector.resolveExplicitFormatBadge(
            fileName = item.fileName,
            mimeType = item.mimeType,
            formatLabel = item.formatLabel,
            isAudio = item.isAudio,
            isImage = item.isImage
        )
    }

    GlassCard(
        topHighlightColor = colors.successBorder,
        bottomBorderColor = colors.glassBorderBottom
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = colors.success,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (batchCount > 1) "$batchCount archivos guardados" else item.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (batchCount > 1) {
                        "Guardados en galería · Último: $formatBadge · ${item.fileSizeFormatted}"
                    } else {
                        "Guardado en galería · $formatBadge · ${item.fileSizeFormatted}"
                    },
                    style = VideoPlusTheme.hudTypography.telemetryCaption,
                    color = Color(0xFF6EE7B7)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GlassActionButton(
                label = if (item.isImage) "Ver" else "Reproducir",
                icon = Icons.Rounded.PlayArrow,
                containerColor = colors.successSurface,
                borderColor = colors.successBorder,
                contentColor = Color(0xFF6EE7B7),
                modifier = Modifier.weight(1f),
                onClick = onPlay
            )
            GlassActionButton(
                label = "Compartir",
                icon = Icons.Rounded.Share,
                containerColor = colors.glassControlFill,
                borderColor = colors.glassBorderTop,
                contentColor = colors.textBody,
                modifier = Modifier.weight(1f),
                onClick = { MediaIntentHelper.shareMedia(context, item.contentUri, item.mimeType, item.title) }
            )
            GlassActionButton(
                label = "Cerrar",
                icon = Icons.Rounded.Close,
                containerColor = colors.glassControlFill,
                borderColor = colors.glassDivider,
                contentColor = colors.textSecondary,
                modifier = Modifier.weight(0.75f),
                onClick = onDismiss
            )
        }
    }
}

@Composable
private fun ErrorGlassCard(
    message: String,
    fullLog: String,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = VideoPlusTheme.colors
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var showTechnicalDetails by remember(fullLog) { mutableStateOf(false) }

    GlassCard(
        containerColor = colors.errorSurface,
        topHighlightColor = colors.errorBorder,
        bottomBorderColor = colors.errorBorder.copy(alpha = 0.25f)
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = colors.error,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFFFCA5A5)
            )
        }

        if (fullLog.isNotBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { showTechnicalDetails = !showTechnicalDetails }
                    .padding(vertical = 4.dp, horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = if (showTechnicalDetails) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (showTechnicalDetails) "Ocultar detalles técnicos" else "Ver detalles técnicos",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary
                )
            }

            AnimatedVisibility(visible = showTechnicalDetails) {
                Box(
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .fillMaxWidth()
                        .heightIn(max = 140.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black.copy(alpha = 0.35f))
                        .padding(10.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = fullLog,
                        style = VideoPlusTheme.hudTypography.logOutput,
                        color = colors.textBody
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GlassActionButton(
                label = "Copiar Logs",
                icon = Icons.Rounded.ContentCopy,
                enabled = fullLog.isNotBlank(),
                containerColor = colors.glassControlFill,
                borderColor = colors.errorBorder,
                contentColor = Color(0xFFFCA5A5),
                modifier = Modifier.weight(1f),
                onClick = {
                    scope.launch {
                        val logText = fullLog.ifBlank { message }
                        clipboard.setClipEntry(
                            ClipEntry(ClipData.newPlainText("VideoPlus Logs", logText))
                        )
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        Toast.makeText(context, "Logs copiados al portapapeles", Toast.LENGTH_SHORT).show()
                    }
                }
            )
            GlassActionButton(
                label = "Reintentar",
                icon = Icons.Rounded.Refresh,
                containerColor = colors.purpleGlassFill,
                borderColor = colors.purpleGlassBorder,
                contentColor = Color(0xFFE9D5FF),
                modifier = Modifier.weight(1f),
                onClick = onRetry
            )
            GlassActionButton(
                label = "Cerrar",
                icon = Icons.Rounded.Close,
                containerColor = colors.glassControlFill,
                borderColor = colors.glassDivider,
                contentColor = colors.textSecondary,
                modifier = Modifier.weight(0.75f),
                onClick = onDismiss
            )
        }
    }
}

@Composable
private fun GlassPillButton(
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val colors = VideoPlusTheme.colors
    val shape = RoundedCornerShape(999.dp)
    val bg = colors.purpleGlassFill
    val border = colors.purpleGlassBorder
    val textColor = Color(0xFFE9D5FF)

    Row(
        modifier = Modifier
            .clip(shape)
            .background(if (enabled) bg else colors.glassControlFill)
            .border(0.8.dp, if (enabled) border else colors.glassDivider, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) textColor else colors.textMuted,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (enabled) textColor else colors.textMuted,
            maxLines = 1
        )
    }
}

@Composable
private fun GlassActionButton(
    label: String,
    icon: ImageVector,
    containerColor: Color,
    borderColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colors = VideoPlusTheme.colors
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(38.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = colors.glassControlFill,
            disabledContentColor = colors.textMuted
        ),
        border = BorderStroke(0.8.dp, if (enabled) borderColor else colors.glassDivider),
        contentPadding = PaddingValues(horizontal = 10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
