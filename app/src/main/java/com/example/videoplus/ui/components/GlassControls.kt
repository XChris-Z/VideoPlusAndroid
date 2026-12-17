package com.example.videoplus.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.videoplus.core.theme.VideoPlusTheme

/**
 * Emblema geométrico Play + Descarga coherente con el icono adaptativo de VideoPlus.
 */
@Composable
fun VideoPlusLogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 30.dp
) {
    val accent = VideoPlusTheme.colors.accentPrimary
    val accentSoft = VideoPlusTheme.colors.accentPrimarySoft
    val white = VideoPlusTheme.colors.textPrimary

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val radius = w * 0.26f

        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(accentSoft, accent),
                start = Offset.Zero,
                end = Offset(w, h)
            ),
            cornerRadius = CornerRadius(radius, radius)
        )
        drawRoundRect(
            color = white.copy(alpha = 0.28f),
            cornerRadius = CornerRadius(radius, radius),
            style = Stroke(width = w * 0.045f)
        )

        val playPath = Path().apply {
            moveTo(w * 0.26f, h * 0.26f)
            lineTo(w * 0.56f, h * 0.45f)
            lineTo(w * 0.26f, h * 0.64f)
            close()
        }
        drawPath(path = playPath, color = white)

        val stroke = w * 0.085f
        val ax = w * 0.69f
        drawLine(
            color = white,
            start = Offset(ax, h * 0.30f),
            end = Offset(ax, h * 0.57f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        val arrowHead = Path().apply {
            moveTo(ax - w * 0.10f, h * 0.48f)
            lineTo(ax, h * 0.58f)
            lineTo(ax + w * 0.10f, h * 0.48f)
        }
        drawPath(
            path = arrowHead,
            color = white,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawLine(
            color = white.copy(alpha = 0.85f),
            start = Offset(w * 0.26f, h * 0.74f),
            end = Offset(w * 0.74f, h * 0.74f),
            strokeWidth = stroke * 0.9f,
            cap = StrokeCap.Round
        )
    }
}

/**
 * Cabecera limpia estilo iOS: logo pequeño + `VideoPlus` + pill discreto del estado del motor.
 */
@Composable
fun VideoPlusHeader(
    engineStatusLabel: String,
    engineStatusTone: GlassTone,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            VideoPlusLogoMark(size = 30.dp)
            Text(
                text = "VideoPlus",
                style = VideoPlusTheme.hudTypography.brandWordmark,
                color = VideoPlusTheme.colors.textPrimary
            )
        }
        GlassPill(
            label = engineStatusLabel,
            tone = engineStatusTone
        )
    }
}

/**
 * Botón CTA principal en morado VideoPlus sólido (`#8B2CF5`) con feedback háptico ligero.
 */
@Composable
fun GlassPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    val colors = VideoPlusTheme.colors
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val containerColor by animateColorAsState(
        targetValue = when {
            !enabled -> colors.purpleGlassFill.copy(alpha = 0.35f)
            isPressed -> colors.accentPrimaryPressed
            else -> colors.accentPrimary
        },
        animationSpec = tween(durationMillis = 120),
        label = "glassPrimaryBg"
    )

    Button(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp),
        enabled = enabled,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(VideoPlusTheme.spacing.controlCorner),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = colors.textPrimary,
            disabledContainerColor = colors.glassControlFill,
            disabledContentColor = colors.textMuted
        ),
        contentPadding = PaddingValues(horizontal = 20.dp),
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = 0.dp,
            pressedElevation = 0.dp,
            disabledElevation = 0.dp
        )
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Botón traslúcido de cancelación para descargas en curso.
 */
@Composable
fun GlassDangerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    val colors = VideoPlusTheme.colors
    val haptic = LocalHapticFeedback.current

    OutlinedButton(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            onClick()
        },
        modifier = modifier.height(44.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = colors.errorSurface,
            contentColor = Color(0xFFFCA5A5)
        ),
        border = BorderStroke(0.9.dp, colors.errorBorder),
        contentPadding = PaddingValues(horizontal = 16.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.error,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Barra de progreso líquida animada sobre pista traslúcida.
 */
@Composable
fun GlassProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    barColor: Color = VideoPlusTheme.colors.accentPrimarySoft,
    height: Dp = 8.dp
) {
    val colors = VideoPlusTheme.colors
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "glassProgress"
    )
    val shape = RoundedCornerShape(999.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(colors.glassControlFill)
            .border(0.8.dp, colors.glassDivider, shape)
    ) {
        if (animatedProgress > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animatedProgress)
                    .fillMaxHeight()
                    .clip(shape)
                    .background(barColor)
            )
        }
    }
}
