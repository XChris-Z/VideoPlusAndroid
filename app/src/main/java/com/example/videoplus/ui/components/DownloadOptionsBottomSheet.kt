package com.example.videoplus.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import com.example.videoplus.core.engine.DetectedContent
import com.example.videoplus.core.engine.DownloadFormat
import com.example.videoplus.core.engine.DownloadQuality
import com.example.videoplus.core.engine.MediaItemType
import com.example.videoplus.core.engine.MediaPlatform
import com.example.videoplus.core.engine.MultiMediaExtractionResult
import com.example.videoplus.core.engine.MultiMediaOutcome
import com.example.videoplus.core.engine.SelectableMediaItem
import com.example.videoplus.core.theme.VideoPlusTheme

private const val DEFAULT_MOBILE_UA =
    "Mozilla/5.0 (Linux; Android 13; Redmi Note 12S) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

/**
 * Hoja modal unificada estilo Snaptube en Liquid Glass.
 * Maneja todos los flujos al pulsar Descargar o Cambiar en Inicio:
 *  1) Carga en curso ("Obteniendo archivos y opciones...")
 *  2) Carrusel multi-media (fotos/videos) con selección visual y calidad de video
 *  3) Imagen única en calidad original
 *  4) Video/Audio único con bloques claros de MÚSICA / AUDIO y VIDEO
 *  5) Diagnóstico explícito si Instagram/X falló al listar archivos (sin saltar a yt-dlp en silencio)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadOptionsBottomSheet(
    platform: MediaPlatform,
    detectedContent: DetectedContent,
    previewTitle: String?,
    previewAuthor: String?,
    previewThumbnailUrl: String?,
    previewDuration: String?,
    isInspecting: Boolean,
    mediaExtractionError: MultiMediaOutcome.RequiresLogin?,
    currentQuality: DownloadQuality,
    selectedCarouselIds: Set<String>,
    openedForDownload: Boolean,
    onToggleCarouselItem: (String) -> Unit,
    onSelectAllCarousel: () -> Unit,
    onClearCarouselSelection: () -> Unit,
    onSelectQuality: (DownloadFormat, DownloadQuality) -> Unit,
    onConfirmSingleVideoOrAudio: (DownloadFormat, DownloadQuality) -> Unit,
    onDownloadSingleImage: (SelectableMediaItem) -> Unit,
    onDownloadCarouselSelection: (DownloadQuality) -> Unit,
    onRetryInspection: () -> Unit,
    onOpenSettingsSessions: () -> Unit,
    onFallbackYtDlp: (DownloadFormat, DownloadQuality) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = VideoPlusTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var pendingVideoQuality by remember(currentQuality) {
        mutableStateOf(
            if (currentQuality.format == DownloadFormat.VIDEO) currentQuality else DownloadQuality.MAX
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.glassSheetSurface,
        scrimColor = Color.Black.copy(alpha = 0.65f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 6.dp)
                    .size(width = 40.dp, height = 4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.White.copy(alpha = 0.24f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            when {
                isInspecting && detectedContent !is DetectedContent.Carousel -> {
                    InspectingSheetContent(platform = platform)
                }

                detectedContent is DetectedContent.Carousel -> {
                    CarouselSheetContent(
                        result = detectedContent.result,
                        selectedIds = selectedCarouselIds,
                        selectedVideoQuality = pendingVideoQuality,
                        onSelectVideoQuality = { q -> pendingVideoQuality = q },
                        onToggleItem = onToggleCarouselItem,
                        onSelectAll = onSelectAllCarousel,
                        onClear = onClearCarouselSelection,
                        onDownloadSelected = { onDownloadCarouselSelection(pendingVideoQuality) },
                        onDismiss = onDismiss
                    )
                }

                mediaExtractionError != null -> {
                    ExtractionErrorSheetContent(
                        error = mediaExtractionError,
                        currentQuality = currentQuality,
                        onRetry = onRetryInspection,
                        onOpenSettings = onOpenSettingsSessions,
                        onFallbackYtDlp = {
                            onFallbackYtDlp(currentQuality.format, currentQuality)
                        },
                        onDismiss = onDismiss
                    )
                }

                detectedContent is DetectedContent.SingleImage -> {
                    SingleImageSheetContent(
                        item = detectedContent.item,
                        title = detectedContent.metadata.title,
                        author = detectedContent.metadata.author,
                        onDownloadImage = { onDownloadSingleImage(detectedContent.item) },
                        onDismiss = onDismiss
                    )
                }

                else -> {
                    val readyMeta = (detectedContent as? DetectedContent.SingleVideoOrAudio)?.metadata
                    SingleVideoAudioSheetContent(
                        platform = readyMeta?.platform ?: platform,
                        title = readyMeta?.title ?: previewTitle,
                        author = readyMeta?.author ?: previewAuthor,
                        thumbnailUrl = readyMeta?.thumbnailUrl ?: previewThumbnailUrl,
                        durationLabel = readyMeta?.durationFormatted ?: previewDuration,
                        currentQuality = currentQuality,
                        openedForDownload = openedForDownload,
                        onOptionClick = { quality ->
                            if (openedForDownload) {
                                onConfirmSingleVideoOrAudio(quality.format, quality)
                            } else {
                                onSelectQuality(quality.format, quality)
                            }
                        },
                        onPrimaryButtonClick = { quality ->
                            onConfirmSingleVideoOrAudio(quality.format, quality)
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

@Composable
private fun InspectingSheetContent(platform: MediaPlatform) {
    val colors = VideoPlusTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(colors.purpleGlassFill)
                .border(1.dp, colors.purpleGlassBorder, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(26.dp),
                color = colors.accentPrimarySoft,
                strokeWidth = 2.6.dp
            )
        }
        Text(
            text = "Obteniendo archivos y opciones...",
            style = MaterialTheme.typography.titleMedium,
            color = colors.textPrimary,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = "Analizando ${platform.displayName} para detectar fotos, videos o calidades disponibles.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary
        )
    }
}

@Composable
private fun CarouselSheetContent(
    result: MultiMediaExtractionResult,
    selectedIds: Set<String>,
    selectedVideoQuality: DownloadQuality,
    onSelectVideoQuality: (DownloadQuality) -> Unit,
    onToggleItem: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    onDownloadSelected: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = VideoPlusTheme.colors
    val selectedItems = result.items.filter { it.id in selectedIds }
    val selectedCount = selectedItems.size
    val totalCount = result.items.size
    val hasSelectedVideo = selectedItems.any { it.type == MediaItemType.VIDEO && !it.isAudioTrack }
    val videoQualities = remember {
        DownloadQuality.entries.filter { it.format == DownloadFormat.VIDEO }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Publicación multi-media · ${result.platform.displayName}",
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "$selectedCount de $totalCount seleccionados · ${result.title}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onDismiss) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Cerrar selector",
                tint = colors.textSecondary
            )
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SheetPillButton(
            text = "Seleccionar todo",
            selected = selectedCount == totalCount && totalCount > 0,
            onClick = onSelectAll
        )
        SheetPillButton(
            text = "Limpiar",
            selected = false,
            onClick = onClear
        )
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 180.dp, max = 340.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 2.dp)
    ) {
        items(items = result.items, key = { it.id }) { item ->
            CarouselOptionTile(
                item = item,
                selected = item.id in selectedIds,
                onClick = { onToggleItem(item.id) }
            )
        }
    }

    if (hasSelectedVideo) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "CALIDAD DE VIDEO",
                style = VideoPlusTheme.hudTypography.sectionHeader,
                color = colors.textSecondary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                videoQualities.forEach { quality ->
                    val isSelected = selectedVideoQuality == quality
                    val shortName = when (quality) {
                        DownloadQuality.MAX -> "Máx"
                        DownloadQuality.P1080 -> "1080p"
                        DownloadQuality.P720 -> "720p"
                        DownloadQuality.P480 -> "480p"
                        else -> quality.label
                    }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectVideoQuality(quality) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) colors.purpleGlassFill else colors.glassControlFill,
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) colors.accentPrimarySoft else colors.glassDivider
                        )
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = shortName,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isSelected) colors.textPrimary else colors.textSecondary,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }

    SheetPrimaryCta(
        text = "Descargar seleccionados ($selectedCount)",
        enabled = selectedCount > 0,
        onClick = onDownloadSelected
    )
}

@Composable
private fun CarouselOptionTile(
    item: SelectableMediaItem,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = VideoPlusTheme.colors
    val imageModel = rememberAuthedImageRequest(item)

    Box(
        modifier = Modifier
            .aspectRatio(0.84f)
            .clip(RoundedCornerShape(14.dp))
            .background(colors.glassControlFill)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) colors.accentPrimarySoft else colors.glassDivider,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
    ) {
        if (imageModel != null) {
            AsyncImage(
                model = imageModel,
                contentDescription = item.title ?: "Elemento multimedia",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (item.type == MediaItemType.VIDEO) {
                        Icons.Rounded.VideoFile
                    } else {
                        Icons.Rounded.Image
                    },
                    contentDescription = null,
                    tint = colors.accentPrimarySoft,
                    modifier = Modifier.size(30.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.40f),
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.72f)
                        )
                    )
                )
        )

        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .size(22.dp)
                .clip(CircleShape)
                .background(
                    if (selected) colors.accentPrimary else Color.Black.copy(alpha = 0.55f)
                )
                .border(
                    width = 1.dp,
                    color = if (selected) Color.White else Color.White.copy(alpha = 0.65f),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Seleccionado",
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
            }
        }

        val badgeText = when {
            item.isAudioTrack -> "AUDIO"
            item.type == MediaItemType.VIDEO && !item.durationLabel.isNullOrBlank() ->
                "VIDEO · ${item.durationLabel}"
            item.type == MediaItemType.VIDEO -> "VIDEO"
            else -> "FOTO"
        }

        Surface(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(6.dp),
            shape = RoundedCornerShape(7.dp),
            color = if (item.type == MediaItemType.VIDEO) {
                colors.accentPrimary.copy(alpha = 0.90f)
            } else {
                Color.Black.copy(alpha = 0.72f)
            }
        ) {
            Text(
                text = badgeText,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun SingleImageSheetContent(
    item: SelectableMediaItem,
    title: String,
    author: String,
    onDownloadImage: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = VideoPlusTheme.colors
    val imageModel = rememberAuthedImageRequest(item)
    val formatTag = when {
        item.mimeType.contains("png", ignoreCase = true) -> "PNG"
        item.mimeType.contains("webp", ignoreCase = true) -> "WEBP"
        item.mimeType.contains("gif", ignoreCase = true) -> "GIF"
        else -> "JPG"
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Imagen detectada · $formatTag",
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary
            )
            Text(
                text = author,
                style = MaterialTheme.typography.bodySmall,
                color = colors.accentPrimarySoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onDismiss) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Cerrar",
                tint = colors.textSecondary
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(210.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(colors.glassControlFill)
            .border(1.dp, colors.glassDivider, RoundedCornerShape(18.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (imageModel != null) {
            AsyncImage(
                model = imageModel,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Image,
                contentDescription = null,
                tint = colors.accentPrimarySoft,
                modifier = Modifier.size(42.dp)
            )
        }
        Surface(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(10.dp),
            shape = RoundedCornerShape(8.dp),
            color = Color.Black.copy(alpha = 0.72f)
        ) {
            Text(
                text = "$formatTag · Original",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }

    Text(
        text = title,
        style = MaterialTheme.typography.bodyMedium,
        color = colors.textPrimary,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
    )

    SheetPrimaryCta(
        text = "Descargar imagen (Calidad original)",
        enabled = true,
        onClick = onDownloadImage
    )
}

@Composable
private fun SingleVideoAudioSheetContent(
    platform: MediaPlatform,
    title: String?,
    author: String?,
    thumbnailUrl: String?,
    durationLabel: String?,
    currentQuality: DownloadQuality,
    openedForDownload: Boolean,
    onOptionClick: (DownloadQuality) -> Unit,
    onPrimaryButtonClick: (DownloadQuality) -> Unit
) {
    val colors = VideoPlusTheme.colors
    var selected by remember(currentQuality) { mutableStateOf(currentQuality) }
    val audioOptions = remember {
        DownloadQuality.entries.filter { it.format == DownloadFormat.AUDIO }
    }
    val videoOptions = remember {
        DownloadQuality.entries.filter { it.format == DownloadFormat.VIDEO }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.glassControlFill)
            .border(1.dp, colors.glassDivider, RoundedCornerShape(16.dp))
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(width = 86.dp, height = 56.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.canvas),
            contentAlignment = Alignment.Center
        ) {
            if (!thumbnailUrl.isNullOrBlank()) {
                AsyncImage(
                    model = thumbnailUrl,
                    contentDescription = title ?: "Miniatura",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Videocam,
                    contentDescription = null,
                    tint = colors.accentPrimarySoft
                )
            }
            if (!durationLabel.isNullOrBlank() && durationLabel != "--:--") {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.Black.copy(alpha = 0.78f))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = durationLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title?.ifBlank { null } ?: "${platform.displayName} · Video / Audio",
                style = MaterialTheme.typography.titleSmall,
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = listOfNotNull(author?.takeIf { it.isNotBlank() }, platform.displayName)
                    .joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = colors.accentPrimarySoft,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "MÚSICA / AUDIO",
            style = VideoPlusTheme.hudTypography.sectionHeader,
            color = colors.textSecondary
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            audioOptions.forEach { quality ->
                val icon = if (quality == DownloadQuality.AUDIO_M4A) {
                    Icons.Rounded.MusicNote
                } else {
                    Icons.Rounded.AudioFile
                }
                OptionTile(
                    title = quality.label,
                    subtitle = quality.subtitle,
                    icon = icon,
                    selected = selected == quality,
                    onClick = {
                        selected = quality
                        onOptionClick(quality)
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "VIDEO MP4",
            style = VideoPlusTheme.hudTypography.sectionHeader,
            color = colors.textSecondary
        )
        videoOptions.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                rowItems.forEach { quality ->
                    OptionTile(
                        title = quality.label,
                        subtitle = quality.subtitle,
                        icon = if (quality == DownloadQuality.MAX) {
                            Icons.Rounded.HighQuality
                        } else {
                            Icons.Rounded.Videocam
                        },
                        selected = selected == quality,
                        onClick = {
                            selected = quality
                            onOptionClick(quality)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    SheetPrimaryCta(
        text = if (openedForDownload) {
            "Descargar · ${selected.label}"
        } else {
            "Descargar ahora · ${selected.label}"
        },
        enabled = true,
        onClick = { onPrimaryButtonClick(selected) }
    )
}

@Composable
private fun ExtractionErrorSheetContent(
    error: MultiMediaOutcome.RequiresLogin,
    currentQuality: DownloadQuality,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
    onFallbackYtDlp: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = VideoPlusTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(colors.errorSurface)
                    .border(1.dp, colors.errorBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = colors.error,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column {
                Text(
                    text = "No se pudieron listar los archivos",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = error.platform.displayName,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary
                )
            }
        }
        IconButton(onClick = onDismiss) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Cerrar",
                tint = colors.textSecondary
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.errorSurface)
            .border(1.dp, colors.errorBorder, RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        Text(
            text = error.message,
            style = MaterialTheme.typography.bodySmall,
            color = colors.textPrimary
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onRetry),
            shape = RoundedCornerShape(14.dp),
            color = colors.glassControlFill,
            border = BorderStroke(1.dp, colors.glassDivider)
        ) {
            Row(
                modifier = Modifier.padding(vertical = 12.dp, horizontal = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    tint = colors.textPrimary,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Reintentar",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Surface(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onOpenSettings),
            shape = RoundedCornerShape(14.dp),
            color = colors.purpleGlassFill,
            border = BorderStroke(1.dp, colors.purpleGlassBorder)
        ) {
            Row(
                modifier = Modifier.padding(vertical = 12.dp, horizontal = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = null,
                    tint = colors.accentPrimarySoft,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Revisar sesión",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    HorizontalDivider(color = colors.glassDivider, thickness = 0.8.dp)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onFallbackYtDlp),
        shape = RoundedCornerShape(14.dp),
        color = colors.glassControlFill,
        border = BorderStroke(1.dp, colors.glassDivider)
    ) {
        Row(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 14.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Download,
                contentDescription = null,
                tint = colors.accentPrimarySoft,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Descargar video con motor alternativo (${currentQuality.label})",
                style = MaterialTheme.typography.labelLarge,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun OptionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = VideoPlusTheme.colors
    val haptic = LocalHapticFeedback.current
    val bgColor by animateColorAsState(
        targetValue = if (selected) colors.purpleGlassFill else colors.glassControlFill,
        animationSpec = tween(180),
        label = "optionBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) colors.accentPrimarySoft else colors.glassDivider,
        animationSpec = tween(180),
        label = "optionBorder"
    )

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) colors.accentPrimarySoft else colors.textSecondary,
                modifier = Modifier.size(18.dp)
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Seleccionado",
                    tint = colors.accentPrimarySoft,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SheetPillButton(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = VideoPlusTheme.colors
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(999.dp),
        color = if (selected) colors.purpleGlassFill else colors.glassControlFill,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) colors.purpleGlassBorder else colors.glassDivider
        )
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) colors.accentPrimarySoft else colors.textPrimary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        )
    }
}

@Composable
private fun SheetPrimaryCta(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val colors = VideoPlusTheme.colors
    val haptic = LocalHapticFeedback.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (enabled) {
                    Brush.horizontalGradient(
                        colors = listOf(colors.accentPrimary, colors.accentPrimarySoft)
                    )
                } else {
                    Brush.horizontalGradient(
                        colors = listOf(colors.glassControlFill, colors.glassControlFill)
                    )
                }
            )
            .clickable(enabled = enabled) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Download,
                contentDescription = null,
                tint = if (enabled) Color.White else colors.textMuted,
                modifier = Modifier.size(19.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = if (enabled) Color.White else colors.textMuted,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun rememberAuthedImageRequest(item: SelectableMediaItem): Any? {
    val context = LocalContext.current
    val imageUrl = item.thumbnailUrl ?: item.downloadUrl
    if (imageUrl.isBlank()) return null

    return remember(imageUrl, item.cookieHeader, item.platform) {
        val headersBuilder = NetworkHeaders.Builder()
            .set("User-Agent", DEFAULT_MOBILE_UA)
        when (item.platform) {
            MediaPlatform.INSTAGRAM -> headersBuilder.set("Referer", "https://www.instagram.com/")
            MediaPlatform.X_TWITTER -> headersBuilder.set("Referer", "https://x.com/")
            MediaPlatform.TIKTOK -> headersBuilder.set("Referer", "https://www.tiktok.com/")
            else -> Unit
        }
        val cookies = item.cookieHeader?.trim()?.takeIf { it.isNotEmpty() }
        if (cookies != null) {
            headersBuilder.set("Cookie", cookies)
        }
        ImageRequest.Builder(context)
            .data(imageUrl)
            .httpHeaders(headersBuilder.build())
            .build()
    }
}
