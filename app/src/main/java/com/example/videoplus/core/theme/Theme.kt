package com.example.videoplus.core.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

private val VideoPlusLiquidColorScheme = darkColorScheme(
    primary = ElectricPurple,
    onPrimary = TextPrimary,
    primaryContainer = Color(0xFF281544),
    onPrimaryContainer = ElectricPurpleSoft,
    secondary = TelemetrySky,
    onSecondary = TextPrimary,
    secondaryContainer = Color(0xFF0C2636),
    onSecondaryContainer = TelemetrySky,
    tertiary = StatusSuccess,
    onTertiary = TextPrimary,
    background = CanvasOled,
    onBackground = TextPrimary,
    surface = Color(0xFF16161F),
    onSurface = TextPrimary,
    surfaceVariant = Color(0xFF1E1E2A),
    onSurfaceVariant = TextSecondary,
    outline = Color(0x2EFFFFFF),
    outlineVariant = Color(0x14FFFFFF),
    error = StatusError,
    onError = TextPrimary,
    errorContainer = Color(0xFF2B1216),
    onErrorContainer = Color(0xFFFCA5A5)
)

val LocalVideoPlusColors = staticCompositionLocalOf { VideoPlusColors() }
val LocalVideoPlusHudTypography = staticCompositionLocalOf { VideoPlusHudTypography() }
val LocalVideoPlusSpacing = staticCompositionLocalOf { VideoPlusSpacing() }

object VideoPlusTheme {
    val colors: VideoPlusColors
        @Composable
        @ReadOnlyComposable
        get() = LocalVideoPlusColors.current

    val hudTypography: VideoPlusHudTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalVideoPlusHudTypography.current

    val spacing: VideoPlusSpacing
        @Composable
        @ReadOnlyComposable
        get() = LocalVideoPlusSpacing.current
}

/**
 * Tema Liquid Glass sobrio en modo oscuro OLED.
 */
@Composable
fun VideoPlusTheme(
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(
        LocalVideoPlusColors provides VideoPlusColors(),
        LocalVideoPlusHudTypography provides VideoPlusHudTypography(),
        LocalVideoPlusSpacing provides VideoPlusSpacing()
    ) {
        MaterialTheme(
            colorScheme = VideoPlusLiquidColorScheme,
            typography = VideoPlusTypography,
            shapes = VideoPlusShapes,
            content = content
        )
    }
}
