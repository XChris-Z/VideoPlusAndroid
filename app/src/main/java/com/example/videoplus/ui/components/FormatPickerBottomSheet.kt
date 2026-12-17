package com.example.videoplus.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.videoplus.core.engine.DownloadFormat
import com.example.videoplus.core.engine.DownloadQuality
import com.example.videoplus.core.theme.VideoPlusTheme

/**
 * Hoja deslizable estilo Snaptube en estética Liquid Glass para elegir formato y calidad
 * (bloques claros de Audio y Video) con aplicación inmediata o inicio directo de descarga.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormatPickerBottomSheet(
    currentQuality: DownloadQuality,
    hasReadyMedia: Boolean,
    mediaTitle: String?,
    onDismiss: () -> Unit,
    onConfirmSelection: (DownloadFormat, DownloadQuality, Boolean) -> Unit
) {
    val colors = VideoPlusTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var pendingQuality by remember(currentQuality) { mutableStateOf(currentQuality) }

    val audioOptions = remember {
        DownloadQuality.entries.filter { it.format == DownloadFormat.AUDIO }
    }
    val videoOptions = remember {
        DownloadQuality.entries.filter { it.format == DownloadFormat.VIDEO }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.glassSheetSurface,
        scrimColor = Color.Black.copy(alpha = 0.62f),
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
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Formato y calidad",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.textPrimary
                )
                Text(
                    text = mediaTitle ?: "Selecciona el formato para tus descargas",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // --- Bloque Audio ---
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "AUDIO",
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
                        FormatTile(
                            title = quality.label,
                            subtitle = quality.subtitle,
                            icon = icon,
                            selected = pendingQuality == quality,
                            onClick = { pendingQuality = quality },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // --- Bloque Video (Cuadrícula 2x2) ---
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
                            val icon = if (quality == DownloadQuality.MAX || quality == DownloadQuality.P1080) {
                                Icons.Rounded.HighQuality
                            } else {
                                Icons.Rounded.Videocam
                            }
                            FormatTile(
                                title = quality.label,
                                subtitle = quality.subtitle,
                                icon = icon,
                                selected = pendingQuality == quality,
                                onClick = { pendingQuality = quality },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            val ctaText = if (hasReadyMedia) {
                "Descargar · ${pendingQuality.label}"
            } else {
                "Aplicar · ${pendingQuality.label}"
            }
            GlassPrimaryButton(
                text = ctaText,
                icon = if (hasReadyMedia) Icons.Rounded.Download else Icons.Rounded.CheckCircle,
                onClick = {
                    onConfirmSelection(pendingQuality.format, pendingQuality, hasReadyMedia)
                }
            )

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
private fun FormatTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = VideoPlusTheme.colors
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(18.dp)

    val bgColor by animateColorAsState(
        targetValue = if (selected) colors.purpleGlassFill else colors.glassControlFill,
        animationSpec = tween(150),
        label = "formatTileBg"
    )
    val borderBrush = if (selected) {
        Brush.verticalGradient(listOf(colors.purpleGlassBorder, colors.accentPrimary.copy(alpha = 0.25f)))
    } else {
        Brush.verticalGradient(listOf(colors.glassBorderTop, colors.glassBorderBottom))
    }

    Column(
        modifier = modifier
            .clip(shape)
            .background(bgColor)
            .border(0.9.dp, borderBrush, shape)
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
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
                modifier = Modifier.size(20.dp)
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = colors.accentPrimarySoft,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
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
