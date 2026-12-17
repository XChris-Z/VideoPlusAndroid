package com.example.videoplus.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.videoplus.core.theme.VideoPlusTheme

/**
 * Superficie Liquid Glass sobria en Compose puro:
 * relleno traslúcido (`#16161F` ~70%) y borde fino especular (blanco 18% arriba → 4% abajo)
 * simulando refracción de cristal pulido sin cajas anidadas.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    containerColor: Color = VideoPlusTheme.colors.glassSurface,
    topHighlightColor: Color = VideoPlusTheme.colors.glassBorderTop,
    bottomBorderColor: Color = VideoPlusTheme.colors.glassBorderBottom,
    cornerRadius: Dp = VideoPlusTheme.spacing.cardCorner,
    contentPadding: PaddingValues = PaddingValues(VideoPlusTheme.spacing.cardPadding),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val borderBrush = Brush.verticalGradient(
        colors = listOf(topHighlightColor, bottomBorderColor)
    )

    val clickableModifier = if (onClick != null) {
        Modifier.clickable(onClick = onClick)
    } else {
        Modifier
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(containerColor)
            .border(
                width = VideoPlusTheme.spacing.glassStrokeWidth,
                brush = borderBrush,
                shape = shape
            )
            .then(clickableModifier)
            .padding(contentPadding),
        content = content
    )
}

/**
 * Sección agrupada estilo iOS Liquid Glass con encabezado discreto y un único contenedor de cristal.
 */
@Composable
fun GlassGroupedSection(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title.uppercase(),
            style = VideoPlusTheme.hudTypography.sectionHeader,
            color = VideoPlusTheme.colors.textSecondary,
            modifier = Modifier.padding(horizontal = 6.dp)
        )
        GlassCard(
            contentPadding = PaddingValues(0.dp),
            content = content
        )
    }
}

enum class GlassTone {
    Success,
    Telemetry,
    Purple,
    Warning,
    Error,
    Neutral
}

/**
 * Cápsula Liquid Glass (`999.dp`) para estados del motor, plataformas o filtros.
 */
@Composable
fun GlassPill(
    label: String,
    tone: GlassTone,
    modifier: Modifier = Modifier,
    showLed: Boolean = true,
    onClick: (() -> Unit)? = null
) {
    val colors = VideoPlusTheme.colors
    val (bg, border, ledColor, textColor) = when (tone) {
        GlassTone.Success -> PillPalette(colors.successSurface, colors.successBorder, colors.success, Color(0xFF6EE7B7))
        GlassTone.Telemetry -> PillPalette(colors.telemetrySurface, colors.telemetryBorder, colors.telemetry, Color(0xFF7DD3FC))
        GlassTone.Purple -> PillPalette(colors.purpleGlassFill, colors.purpleGlassBorder, colors.accentPrimarySoft, Color(0xFFE9D5FF))
        GlassTone.Warning -> PillPalette(colors.warningSurface, colors.warningBorder, colors.warning, Color(0xFFFCD34D))
        GlassTone.Error -> PillPalette(colors.errorSurface, colors.errorBorder, colors.error, Color(0xFFFCA5A5))
        GlassTone.Neutral -> PillPalette(colors.glassControlFill, colors.glassBorderTop, colors.textSecondary, colors.textBody)
    }

    val shape = RoundedCornerShape(999.dp)
    Surface(
        modifier = modifier
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = shape,
        color = bg,
        border = BorderStroke(0.8.dp, border),
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (showLed) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(ledColor)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    letterSpacing = androidx.compose.ui.unit.TextUnit(0.3f, androidx.compose.ui.unit.TextUnitType.Sp)
                ),
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Badge monoespaciado compacto de cristal oscuro para duración o resolución sobre miniaturas.
 */
@Composable
fun GlassMonospaceBadge(
    text: String,
    modifier: Modifier = Modifier
) {
    val colors = VideoPlusTheme.colors
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = colors.canvas.copy(alpha = 0.72f),
        border = BorderStroke(0.8.dp, colors.glassBorderTop),
        tonalElevation = 0.dp
    ) {
        Text(
            text = text,
            style = VideoPlusTheme.hudTypography.telemetryCaption,
            color = colors.textPrimary,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}

private data class PillPalette(
    val bg: Color,
    val border: Color,
    val led: Color,
    val text: Color
)
