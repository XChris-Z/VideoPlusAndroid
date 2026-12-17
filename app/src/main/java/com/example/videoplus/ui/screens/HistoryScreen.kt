package com.example.videoplus.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import android.util.Log
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.example.videoplus.core.engine.MediaPlatform
import com.example.videoplus.core.engine.PlatformDetector
import com.example.videoplus.core.theme.VideoPlusTheme
import com.example.videoplus.data.DownloadHistoryItem
import com.example.videoplus.ui.components.ClearHistoryConfirmDialog
import com.example.videoplus.ui.components.DeleteFileConfirmDialog
import com.example.videoplus.ui.components.GlassCard
import com.example.videoplus.ui.components.GlassPill
import com.example.videoplus.ui.components.GlassTone
import com.example.videoplus.ui.utils.MediaIntentHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private enum class HistoryFilter(val label: String) {
    ALL("Todos"),
    VIDEO("Videos"),
    AUDIO("Audio"),
    IMAGE("Imágenes")
}

@Composable
fun HistoryScreen(
    history: List<DownloadHistoryItem>,
    onPlayItem: (DownloadHistoryItem) -> Unit,
    onDeleteItem: (DownloadHistoryItem) -> Unit,
    onClearListOnly: () -> Unit,
    onClearAllWithFiles: () -> Unit,
    onNavigateToDownloader: () -> Unit,
    modifier: Modifier = Modifier,
    onEnsureItemHydrated: (DownloadHistoryItem) -> Unit = {}
) {
    val colors = VideoPlusTheme.colors
    val spacing = VideoPlusTheme.spacing
    val context = LocalContext.current

    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(HistoryFilter.ALL) }
    var itemPendingDelete by remember { mutableStateOf<DownloadHistoryItem?>(null) }
    var showClearDialog by remember { mutableStateOf(false) }

    val filteredHistory = remember(history, searchQuery, activeFilter) {
        history.filter { item ->
            val matchesFilter = when (activeFilter) {
                HistoryFilter.ALL -> true
                HistoryFilter.VIDEO -> !item.isAudio && !item.isImage
                HistoryFilter.AUDIO -> item.isAudio
                HistoryFilter.IMAGE -> item.isImage
            }
            val matchesQuery = searchQuery.isBlank() ||
                item.title.contains(searchQuery, ignoreCase = true) ||
                item.author.contains(searchQuery, ignoreCase = true) ||
                item.platform.displayName.contains(searchQuery, ignoreCase = true)
            matchesFilter && matchesQuery
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(
                start = spacing.screenHorizontal,
                end = spacing.screenHorizontal,
                top = spacing.screenVertical
            )
    ) {
        // --- Encabezado limpio ---
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Historial",
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.textPrimary
                )
                GlassPill(
                    label = "${history.size}",
                    tone = if (history.isEmpty()) GlassTone.Neutral else GlassTone.Purple,
                    showLed = false
                )
            }

            if (history.isNotEmpty()) {
                TextButton(onClick = { showClearDialog = true }) {
                    Text(
                        text = "Vaciar",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textSecondary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // --- Barra de búsqueda compacta + chips de filtro ---
        GlassCard(
            cornerRadius = 18.dp,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)
        ) {
            TextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { searchQuery = "" },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Limpiar búsqueda",
                                tint = colors.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                },
                placeholder = {
                    Text(
                        text = "Buscar por título, autor o plataforma...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    cursorColor = colors.accentPrimarySoft
                )
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            HistoryFilter.entries.forEach { filter ->
                val isSelected = activeFilter == filter
                GlassPill(
                    label = filter.label,
                    tone = if (isSelected) GlassTone.Purple else GlassTone.Neutral,
                    showLed = isSelected,
                    onClick = { activeFilter = filter }
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // --- Contenido a pantalla completa ---
        if (filteredHistory.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(bottom = spacing.bottomBarClearance),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 24.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(colors.glassSurface)
                            .border(
                                width = 0.9.dp,
                                brush = Brush.verticalGradient(
                                    listOf(colors.glassBorderTop, colors.glassBorderBottom)
                                ),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = colors.accentPrimarySoft,
                            modifier = Modifier.size(32.dp)
                        )
                    }

                    Text(
                        text = if (history.isEmpty()) {
                            "Aún no hay descargas"
                        } else {
                            "Sin coincidencias"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary
                    )
                    Text(
                        text = if (history.isEmpty()) {
                            "Tus videos se guardan en Movies/VideoPlus y el audio en Music/VideoPlus."
                        } else {
                            "Prueba con otro filtro o término de búsqueda."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        textAlign = TextAlign.Center
                    )

                    if (history.isEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedButton(
                            onClick = onNavigateToDownloader,
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = colors.purpleGlassFill,
                                contentColor = Color(0xFFE9D5FF)
                            ),
                            border = BorderStroke(0.9.dp, colors.purpleGlassBorder)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Home,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Ir a Inicio",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(bottom = spacing.bottomBarClearance),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(items = filteredHistory, key = { it.id }) { item ->
                    HistoryGlassItemCard(
                        item = item,
                        onPlay = { onPlayItem(item) },
                        onShare = {
                            MediaIntentHelper.shareMedia(
                                context,
                                item.contentUri,
                                item.mimeType,
                                item.title
                            )
                        },
                        onDelete = { itemPendingDelete = item },
                        onEnsureItemHydrated = onEnsureItemHydrated
                    )
                }
            }
        }
    }

    itemPendingDelete?.let { target ->
        DeleteFileConfirmDialog(
            fileTitle = target.title,
            onConfirmDelete = {
                itemPendingDelete = null
                onDeleteItem(target)
            },
            onDismiss = { itemPendingDelete = null }
        )
    }

    if (showClearDialog) {
        ClearHistoryConfirmDialog(
            itemCount = history.size,
            onKeepFilesClearList = {
                showClearDialog = false
                onClearListOnly()
            },
            onDeleteFilesAndList = {
                showClearDialog = false
                onClearAllWithFiles()
            },
            onDismiss = { showClearDialog = false }
        )
    }
}

private val knownFormatBadges = setOf(
    "MP4", "MKV", "WEBM", "MOV", "3GP",
    "MP3", "M4A", "OPUS", "OGG", "WAV", "FLAC", "AAC",
    "JPG", "PNG", "WEBP", "GIF"
)

@Composable
private fun HistoryGlassItemCard(
    item: DownloadHistoryItem,
    onPlay: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onEnsureItemHydrated: (DownloadHistoryItem) -> Unit
) {
    val colors = VideoPlusTheme.colors
    val context = LocalContext.current
    val platformTone = when (item.platform) {
        MediaPlatform.TIKTOK -> GlassTone.Purple
        MediaPlatform.YOUTUBE -> GlassTone.Error
        MediaPlatform.INSTAGRAM -> GlassTone.Warning
        MediaPlatform.X_TWITTER -> GlassTone.Telemetry
        MediaPlatform.OTHER -> GlassTone.Neutral
    }

    val formatBadge = remember(item.fileName, item.mimeType, item.formatLabel, item.isAudio, item.isImage) {
        PlatformDetector.resolveExplicitFormatBadge(
            fileName = item.fileName,
            mimeType = item.mimeType,
            formatLabel = item.formatLabel,
            isAudio = item.isAudio,
            isImage = item.isImage
        )
    }
    val formatTone = when (formatBadge) {
        "MP4", "MKV", "WEBM", "MOV", "3GP" -> GlassTone.Telemetry
        "MP3" -> GlassTone.Purple
        "JPG", "PNG", "WEBP", "GIF" -> GlassTone.Warning
        else -> GlassTone.Success
    }
    val displayTitle = remember(item.title, item.fileName, item.platform) {
        if (!PlatformDetector.isGenericTitle(item.title, item.platform)) {
            item.title
        } else {
            PlatformDetector.cleanTitleFromFileName(item.fileName).ifBlank { item.title }
        }
    }

    val thumbState by produceState<Pair<Boolean, File?>>(
        initialValue = false to null,
        key1 = item.id,
        key2 = item.localThumbnailPath
    ) {
        val path = item.localThumbnailPath
        val file = if (!path.isNullOrBlank()) {
            withContext(Dispatchers.IO) {
                File(path).takeIf { it.exists() && it.length() > 0L }
            }
        } else {
            null
        }
        value = true to file
    }
    val (thumbChecked, localThumbFile) = thumbState

    val needsRepair = (thumbChecked && localThumbFile == null) ||
        PlatformDetector.isGenericTitle(item.title, item.platform) ||
        item.formatLabel !in knownFormatBadges

    LaunchedEffect(item.id, needsRepair, thumbChecked) {
        if (thumbChecked && needsRepair) {
            onEnsureItemHydrated(item)
        }
    }

    val imageModel: Any? = localThumbFile ?: item.thumbnailUrl?.takeIf { it.isNotBlank() }
    var imageLoadFailed by remember(imageModel) { mutableStateOf(false) }

    GlassCard(
        onClick = onPlay,
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 88.dp, height = 62.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.glassControlFill)
                    .border(
                        width = 0.7.dp,
                        color = colors.glassBorderTop.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(14.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (imageModel != null && !imageLoadFailed) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(imageModel)
                            .crossfade(true)
                            .build(),
                        contentDescription = displayTitle,
                        contentScale = ContentScale.Crop,
                        onError = { state ->
                            Log.e(
                                "HistoryScreen",
                                "Error al cargar miniatura Coil (id=${item.id}, model=$imageModel)",
                                state.result.throwable
                            )
                            imageLoadFailed = true
                        },
                        onSuccess = { imageLoadFailed = false },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = when {
                            item.isImage -> Icons.Rounded.Image
                            item.isAudio -> Icons.Rounded.AudioFile
                            else -> Icons.Rounded.VideoFile
                        },
                        contentDescription = null,
                        tint = colors.accentPrimarySoft,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GlassPill(
                        label = item.platform.shortTag,
                        tone = platformTone,
                        showLed = false
                    )
                    GlassPill(
                        label = formatBadge,
                        tone = formatTone,
                        showLed = false
                    )
                    Text(
                        text = item.fileSizeFormatted,
                        style = VideoPlusTheme.hudTypography.telemetryCaption,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            HistoryGlassActionButton(
                label = if (item.isImage) "Ver" else "Reproducir",
                icon = if (item.isImage) Icons.Rounded.Image else Icons.Rounded.PlayArrow,
                containerColor = colors.purpleGlassFill,
                borderColor = colors.purpleGlassBorder,
                contentColor = Color(0xFFE9D5FF),
                modifier = Modifier.weight(1f),
                onClick = onPlay
            )
            HistoryGlassActionButton(
                label = "Compartir",
                icon = Icons.Rounded.Share,
                containerColor = colors.glassControlFill,
                borderColor = colors.glassBorderTop,
                contentColor = colors.textBody,
                modifier = Modifier.weight(1f),
                onClick = onShare
            )
            HistoryGlassActionButton(
                label = "Eliminar",
                icon = Icons.Rounded.DeleteOutline,
                containerColor = colors.errorSurface,
                borderColor = colors.errorBorder,
                contentColor = Color(0xFFFCA5A5),
                modifier = Modifier.weight(0.95f),
                onClick = onDelete
            )
        }
    }
}

@Composable
private fun HistoryGlassActionButton(
    label: String,
    icon: ImageVector,
    containerColor: Color,
    borderColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(36.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = containerColor,
            contentColor = contentColor
        ),
        border = BorderStroke(0.8.dp, borderColor),
        contentPadding = PaddingValues(horizontal = 8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(14.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                letterSpacing = androidx.compose.ui.unit.TextUnit(0.1f, androidx.compose.ui.unit.TextUnitType.Sp)
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
