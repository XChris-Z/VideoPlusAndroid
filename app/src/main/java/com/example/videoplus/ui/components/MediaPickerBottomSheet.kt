package com.example.videoplus.ui.components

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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.example.videoplus.core.engine.MediaItemType
import com.example.videoplus.core.engine.MultiMediaExtractionResult
import com.example.videoplus.core.engine.SelectableMediaItem
import com.example.videoplus.core.theme.VideoPlusTheme

/**
 * Selector visual estilo Liquid Glass para publicaciones multi-media (fotos y/o videos en carrusel
 * de X/Twitter, Instagram o TikTok).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaPickerBottomSheet(
    result: MultiMediaExtractionResult,
    selectedIds: Set<String> = result.items.map { it.id }.toSet(),
    onToggleItem: (String) -> Unit = {},
    onSelectAll: () -> Unit = {},
    onClearSelection: () -> Unit = {},
    onDismiss: () -> Unit,
    onConfirmSelection: (List<SelectableMediaItem>) -> Unit
) {
    val colors = VideoPlusTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.glassSheetSurface,
        scrimColor = Color.Black.copy(alpha = 0.65f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 4.dp)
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
                .padding(horizontal = 20.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Encabezado
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    GlassPill(
                        label = "${result.platform.displayName} · ${result.items.size} archivos",
                        tone = GlassTone.Purple,
                        showLed = false
                    )
                    Text(
                        text = result.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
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

            // Controles rápidos + contador
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassPill(
                        label = "Seleccionar todo",
                        tone = GlassTone.Purple,
                        showLed = false,
                        onClick = onSelectAll
                    )
                    GlassPill(
                        label = "Ninguno",
                        tone = GlassTone.Neutral,
                        showLed = false,
                        onClick = onClearSelection
                    )
                }

                Text(
                    text = "${selectedIds.size} de ${result.items.size} seleccionados",
                    style = VideoPlusTheme.hudTypography.telemetryCaption,
                    color = colors.textSecondary
                )
            }

            // Cuadrícula de selección
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 380.dp),
                contentPadding = PaddingValues(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(items = result.items, key = { it.id }) { item ->
                    val isSelected = selectedIds.contains(item.id)
                    MediaPickerTile(
                        item = item,
                        selected = isSelected,
                        onToggle = { onToggleItem(item.id) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            val chosenItems = result.items.filter { selectedIds.contains(it.id) }
            GlassPrimaryButton(
                text = "Descargar seleccionados (${chosenItems.size})",
                enabled = chosenItems.isNotEmpty(),
                icon = Icons.Rounded.Download,
                onClick = { onConfirmSelection(chosenItems) }
            )
        }
    }
}

@Composable
private fun MediaPickerTile(
    item: SelectableMediaItem,
    selected: Boolean,
    onToggle: () -> Unit
) {
    val colors = VideoPlusTheme.colors
    val shape = RoundedCornerShape(16.dp)
    val borderColor = if (selected) colors.accentPrimarySoft else colors.glassBorderTop

    Surface(
        shape = shape,
        color = colors.glassControlFill,
        border = BorderStroke(if (selected) 1.6.dp else 0.8.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.86f)
            .clip(shape)
            .clickable(onClick = onToggle)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val thumb = item.thumbnailUrl ?: if (item.type == MediaItemType.IMAGE) item.downloadUrl else null
            if (!thumb.isNullOrBlank()) {
                AsyncImage(
                    model = thumb,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (item.type == MediaItemType.IMAGE) {
                            Icons.Rounded.Image
                        } else {
                            Icons.Rounded.VideoFile
                        },
                        contentDescription = null,
                        tint = colors.accentPrimarySoft,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            // Gradiente sutil superior/inferior para legibilidad de badges
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.35f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.55f)
                            )
                        )
                    )
            )

            // Casilla de selección
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(7.dp)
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
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            // Badge inferior: FOTO o VIDEO + duración
            val badgeText = when (item.type) {
                MediaItemType.IMAGE -> "FOTO"
                MediaItemType.VIDEO -> item.durationLabel?.let { "VIDEO · $it" } ?: "VIDEO"
            }
            val badgeBg = if (item.type == MediaItemType.IMAGE) {
                colors.success.copy(alpha = 0.85f)
            } else {
                colors.accentPrimary.copy(alpha = 0.88f)
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(7.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(badgeBg)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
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
}
