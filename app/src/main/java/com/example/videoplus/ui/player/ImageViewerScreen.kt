package com.example.videoplus.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.example.videoplus.core.engine.PlatformDetector
import com.example.videoplus.core.theme.VideoPlusTheme
import com.example.videoplus.data.DownloadHistoryItem
import com.example.videoplus.ui.components.DeleteFileConfirmDialog
import com.example.videoplus.ui.components.GlassPill
import com.example.videoplus.ui.components.GlassTone
import com.example.videoplus.ui.utils.MediaIntentHelper
import java.io.File

/**
 * Visor nativo de imágenes a pantalla completa (JPG, PNG, WEBP, GIF animados) con soporte de
 * pinch-to-zoom, doble toque, desplazamiento horizontal entre imágenes del Historial y overlay
 * Liquid Glass auto-ocultable.
 */
@Composable
fun ImageViewerScreen(
    initialItem: DownloadHistoryItem,
    imagePlaylist: List<DownloadHistoryItem>,
    onDeleteItem: (DownloadHistoryItem) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = VideoPlusTheme.colors
    val context = LocalContext.current

    val items = remember(initialItem, imagePlaylist) {
        if (imagePlaylist.any { it.id == initialItem.id }) {
            imagePlaylist
        } else {
            listOf(initialItem) + imagePlaylist
        }
    }

    val initialPage = remember(items, initialItem.id) {
        items.indexOfFirst { it.id == initialItem.id }.coerceAtLeast(0)
    }

    val pagerState = rememberPagerState(initialPage = initialPage) { items.size }
    var overlayVisible by remember { mutableStateOf(true) }
    var currentPageZoomed by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val activeItem = items.getOrElse(pagerState.currentPage) { initialItem }
    val activeFormatBadge = remember(activeItem) {
        PlatformDetector.resolveExplicitFormatBadge(
            fileName = activeItem.fileName,
            mimeType = activeItem.mimeType,
            formatLabel = activeItem.formatLabel,
            isAudio = activeItem.isAudio,
            isImage = true
        )
    }

    BackHandler(onBack = onClose)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !currentPageZoomed,
            key = { index -> items[index].id },
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val pageItem = items[page]
            var scale by remember(pageItem.id) { mutableFloatStateOf(1f) }
            var offset by remember(pageItem.id) { mutableStateOf(Offset.Zero) }

            val transformState = rememberTransformableState { zoomChange, panChange, _ ->
                val nextScale = (scale * zoomChange).coerceIn(1f, 5f)
                scale = nextScale
                if (nextScale > 1.02f) {
                    offset += panChange
                    if (page == pagerState.currentPage) currentPageZoomed = true
                } else {
                    offset = Offset.Zero
                    if (page == pagerState.currentPage) currentPageZoomed = false
                }
            }

            val model: Any = remember(pageItem.contentUri, pageItem.localThumbnailPath, pageItem.thumbnailUrl) {
                pageItem.contentUri.takeIf { it.isNotBlank() }?.toUri()
                    ?: pageItem.localThumbnailPath?.takeIf { it.isNotBlank() }?.let(::File)
                    ?: pageItem.thumbnailUrl.orEmpty()
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(pageItem.id) {
                        detectTapGestures(
                            onTap = { overlayVisible = !overlayVisible },
                            onDoubleTap = {
                                if (scale > 1.2f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                    currentPageZoomed = false
                                } else {
                                    scale = 2.5f
                                    currentPageZoomed = true
                                }
                            }
                        )
                    }
                    .transformable(
                        state = transformState,
                        canPan = { scale > 1.02f }
                    ),
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(model)
                        .build(),
                    contentDescription = pageItem.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }
                )
            }
        }

        // Overlay superior e inferior Liquid Glass
        AnimatedVisibility(
            visible = overlayVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Barra superior
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)
                            )
                        )
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .align(Alignment.TopCenter),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(onClick = onClose) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Cerrar visor",
                            tint = Color.White
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeItem.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "$activeFormatBadge · ${activeItem.fileSizeFormatted}",
                            style = VideoPlusTheme.hudTypography.telemetryCaption,
                            color = Color.White.copy(alpha = 0.78f)
                        )
                    }

                    if (items.size > 1) {
                        GlassPill(
                            label = "${pagerState.currentPage + 1} / ${items.size}",
                            tone = GlassTone.Neutral,
                            showLed = false
                        )
                    }
                }

                // Barra inferior de acciones rápidas
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.80f))
                            )
                        )
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.glassSurfaceElevated)
                            .border(0.8.dp, colors.glassBorderTop, RoundedCornerShape(999.dp))
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                            .pointerInput(activeItem.id) {
                                detectTapGestures {
                                    MediaIntentHelper.shareMedia(
                                        context = context,
                                        contentUri = activeItem.contentUri,
                                        mimeType = activeItem.mimeType,
                                        title = activeItem.title
                                    )
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Compartir",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White
                        )
                    }

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.errorSurface)
                            .border(0.8.dp, colors.errorBorder, RoundedCornerShape(999.dp))
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                            .pointerInput(activeItem.id) {
                                detectTapGestures {
                                    showDeleteConfirm = true
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            tint = Color(0xFFFCA5A5),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Eliminar",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color(0xFFFCA5A5)
                        )
                    }
                }
            }
        }

        if (showDeleteConfirm) {
            DeleteFileConfirmDialog(
                fileTitle = activeItem.title,
                onConfirmDelete = {
                    showDeleteConfirm = false
                    onDeleteItem(activeItem)
                    if (items.size <= 1) {
                        onClose()
                    }
                },
                onDismiss = { showDeleteConfirm = false }
            )
        }
    }
}
