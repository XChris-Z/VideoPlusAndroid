package com.example.videoplus.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil3.compose.AsyncImage
import com.example.videoplus.core.theme.VideoPlusTheme
import com.example.videoplus.data.DownloadHistoryItem
import com.example.videoplus.ui.components.GlassPill
import com.example.videoplus.ui.components.GlassTone
import com.example.videoplus.ui.utils.MediaIntentHelper
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioPlayerSheet(
    initialItem: DownloadHistoryItem,
    audioPlaylist: List<DownloadHistoryItem>,
    onDismiss: () -> Unit
) {
    val colors = VideoPlusTheme.colors
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val playlist = remember(initialItem, audioPlaylist) {
        if (audioPlaylist.any { it.id == initialItem.id }) {
            audioPlaylist
        } else {
            listOf(initialItem) + audioPlaylist
        }
    }

    var currentIndex by remember(playlist, initialItem.id) {
        mutableIntStateOf(playlist.indexOfFirst { it.id == initialItem.id }.coerceAtLeast(0))
    }
    val activeItem = playlist.getOrElse(currentIndex) { initialItem }

    var isPlaying by remember { mutableStateOf(true) }
    var currentPosMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPosMs by remember { mutableLongStateOf(0L) }
    var repeatMode by remember { mutableIntStateOf(Player.REPEAT_MODE_OFF) }
    var playbackError by remember(activeItem.id) { mutableStateOf<String?>(null) }

    val exoPlayer = remember {
        ExoPlayer.Builder(context).build()
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (exoPlayer.duration > 0L) {
                    durationMs = exoPlayer.duration
                }
                if (playbackState == Player.STATE_ENDED && repeatMode == Player.REPEAT_MODE_ALL && playlist.size > 1) {
                    currentIndex = (currentIndex + 1) % playlist.size
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                playbackError = "Formato o codec de audio no soportado (${activeItem.formatLabel})."
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(activeItem.id) {
        playbackError = null
        currentPosMs = 0L
        durationMs = 0L
        exoPlayer.setMediaItem(MediaItem.fromUri(activeItem.contentUri.toUri()))
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    LaunchedEffect(repeatMode) {
        exoPlayer.repeatMode = if (repeatMode == Player.REPEAT_MODE_ONE) {
            Player.REPEAT_MODE_ONE
        } else {
            Player.REPEAT_MODE_OFF
        }
    }

    LaunchedEffect(exoPlayer, isPlaying, isScrubbing) {
        while (true) {
            if (!isScrubbing) {
                currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                if (exoPlayer.duration > 0L) {
                    durationMs = exoPlayer.duration
                }
            }
            delay(250L)
        }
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
                .padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassPill(
                    label = activeItem.formatLabel,
                    tone = GlassTone.Purple,
                    showLed = false
                )
                GlassPill(
                    label = "${currentIndex + 1} / ${playlist.size}",
                    tone = GlassTone.Neutral,
                    showLed = false
                )
            }

            // Carátula / Miniatura redondeada
            Box(
                modifier = Modifier
                    .size(136.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(colors.purpleGlassFill)
                    .border(
                        width = 0.9.dp,
                        brush = Brush.verticalGradient(listOf(colors.glassBorderTop, colors.glassBorderBottom)),
                        shape = RoundedCornerShape(26.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (!activeItem.thumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = activeItem.thumbnailUrl,
                        contentDescription = activeItem.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = colors.accentPrimarySoft,
                        modifier = Modifier.size(52.dp)
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = activeItem.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = activeItem.author,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.accentPrimarySoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                playbackError?.let { errMsg ->
                    GlassPill(
                        label = "$errMsg · Abrir con app externa",
                        tone = GlassTone.Error,
                        showLed = false,
                        onClick = {
                            MediaIntentHelper.openMedia(context, activeItem.contentUri, activeItem.mimeType)
                        }
                    )
                }
            }

            // Barra de progreso con tiempos
            Column(modifier = Modifier.fillMaxWidth()) {
                val displayedPos = if (isScrubbing) scrubPosMs else currentPosMs
                val maxDuration = durationMs.coerceAtLeast(1L)

                Slider(
                    value = displayedPos.toFloat().coerceIn(0f, maxDuration.toFloat()),
                    onValueChange = { newVal ->
                        isScrubbing = true
                        scrubPosMs = newVal.toLong()
                    },
                    onValueChangeFinished = {
                        exoPlayer.seekTo(scrubPosMs)
                        currentPosMs = scrubPosMs
                        isScrubbing = false
                    },
                    valueRange = 0f..maxDuration.toFloat(),
                    colors = SliderDefaults.colors(
                        thumbColor = colors.accentPrimarySoft,
                        activeTrackColor = colors.accentPrimary,
                        inactiveTrackColor = colors.glassControlFill
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatMillis(displayedPos),
                        style = VideoPlusTheme.hudTypography.telemetryCaption,
                        color = colors.textSecondary
                    )
                    Text(
                        text = formatMillis(durationMs),
                        style = VideoPlusTheme.hudTypography.telemetryCaption,
                        color = colors.textSecondary
                    )
                }
            }

            // Controles: Bucle · Anterior · Play/Pausa · Siguiente
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        repeatMode = when (repeatMode) {
                            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ONE
                            Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL
                            else -> Player.REPEAT_MODE_OFF
                        }
                    }
                ) {
                    Icon(
                        imageVector = if (repeatMode == Player.REPEAT_MODE_ONE) {
                            Icons.Rounded.RepeatOne
                        } else {
                            Icons.Rounded.Repeat
                        },
                        contentDescription = "Repetir",
                        tint = if (repeatMode != Player.REPEAT_MODE_OFF) {
                            colors.accentPrimarySoft
                        } else {
                            colors.textSecondary
                        }
                    )
                }

                IconButton(
                    enabled = playlist.size > 1,
                    onClick = {
                        currentIndex = if (currentIndex == 0) playlist.lastIndex else currentIndex - 1
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = "Anterior",
                        tint = if (playlist.size > 1) colors.textPrimary else colors.textMuted,
                        modifier = Modifier.size(32.dp)
                    )
                }

                IconButton(
                    onClick = {
                        if (exoPlayer.isPlaying) {
                            exoPlayer.pause()
                        } else {
                            if (exoPlayer.playbackState == Player.STATE_ENDED) {
                                exoPlayer.seekTo(0L)
                            }
                            exoPlayer.play()
                        }
                    },
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(colors.accentPrimary)
                        .border(0.9.dp, colors.glassBorderTop, CircleShape)
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pausar" else "Reproducir",
                        tint = Color.White,
                        modifier = Modifier.size(34.dp)
                    )
                }

                IconButton(
                    enabled = playlist.size > 1,
                    onClick = {
                        currentIndex = (currentIndex + 1) % playlist.size
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = "Siguiente",
                        tint = if (playlist.size > 1) colors.textPrimary else colors.textMuted,
                        modifier = Modifier.size(32.dp)
                    )
                }

                Spacer(modifier = Modifier.size(48.dp))
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}
