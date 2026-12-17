package com.example.videoplus.core.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val VideoPlusShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Immutable
data class VideoPlusSpacing(
    val screenHorizontal: Dp = 18.dp,
    val screenVertical: Dp = 12.dp,
    val sectionGap: Dp = 16.dp,
    val cardPadding: Dp = 18.dp,
    val cardCorner: Dp = 22.dp,
    val controlCorner: Dp = 16.dp,
    val glassStrokeWidth: Dp = 0.9.dp,
    val bottomBarClearance: Dp = 104.dp
)
