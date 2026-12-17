package com.example.videoplus.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.example.videoplus.core.theme.VideoPlusTheme

/**
 * Canvas profundo `#06060A` con dos luces ambientales suaves e indirectas (morado e índigo al 10–13%)
 * para dar sensación real de profundidad detrás de las superficies Liquid Glass sin saturar la vista.
 */
@Composable
fun LiquidGlassBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = VideoPlusTheme.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Luz ambiental superior izquierda (morado muy tenue)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(colors.ambientPurple, Color.Transparent),
                    center = Offset(w * 0.16f, h * 0.10f),
                    radius = w * 0.85f
                ),
                radius = w * 0.85f,
                center = Offset(w * 0.16f, h * 0.10f)
            )

            // Luz ambiental inferior derecha (índigo tenue)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(colors.ambientIndigo, Color.Transparent),
                    center = Offset(w * 0.86f, h * 0.78f),
                    radius = w * 0.90f
                ),
                radius = w * 0.90f,
                center = Offset(w * 0.86f, h * 0.78f)
            )
        }
        content()
    }
}
