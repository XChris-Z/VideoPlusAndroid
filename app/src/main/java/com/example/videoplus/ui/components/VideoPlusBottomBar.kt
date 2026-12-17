package com.example.videoplus.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import com.example.videoplus.core.theme.VideoPlusTheme

enum class VideoPlusTab(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    Downloader(route = "downloader", label = "Inicio", icon = Icons.Rounded.Home),
    History(route = "history", label = "Historial", icon = Icons.Rounded.History),
    Settings(route = "settings", label = "Ajustes", icon = Icons.Rounded.Tune)
}

/**
 * Barra inferior flotante tipo cápsula Liquid Glass con indicador deslizante animado por física spring.
 */
@Composable
fun VideoPlusBottomBar(
    currentTab: VideoPlusTab,
    onSelectTab: (VideoPlusTab) -> Unit,
    modifier: Modifier = Modifier,
    showSettingsBadge: Boolean = false
) {
    val colors = VideoPlusTheme.colors
    val haptic = LocalHapticFeedback.current
    val capsuleShape = RoundedCornerShape(999.dp)
    val borderBrush = Brush.verticalGradient(
        colors = listOf(colors.glassBorderTop, colors.glassBorderBottom)
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .clip(capsuleShape)
                .background(colors.glassSurfaceElevated)
                .border(0.9.dp, borderBrush, capsuleShape)
                .padding(5.dp)
        ) {
            val tabCount = VideoPlusTab.entries.size
            val tabWidth = maxWidth / tabCount
            val selectedIndex = VideoPlusTab.entries.indexOf(currentTab).coerceAtLeast(0)

            val indicatorOffset by animateDpAsState(
                targetValue = tabWidth * selectedIndex,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "bottomBarCapsuleOffset"
            )

            // Indicador tipo cápsula Liquid Glass deslizante
            Box(
                modifier = Modifier
                    .offset(x = indicatorOffset)
                    .width(tabWidth)
                    .fillMaxHeight()
                    .clip(capsuleShape)
                    .background(colors.purpleGlassFill)
                    .border(
                        width = 0.8.dp,
                        brush = Brush.verticalGradient(
                            listOf(
                                colors.purpleGlassBorder,
                                Color.White.copy(alpha = 0.08f)
                            )
                        ),
                        shape = capsuleShape
                    )
            )

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                VideoPlusTab.entries.forEach { tab ->
                    val selected = tab == currentTab
                    val contentColor by animateColorAsState(
                        targetValue = if (selected) colors.textPrimary else colors.textSecondary,
                        animationSpec = tween(160),
                        label = "tabContentColor"
                    )
                    val iconTint by animateColorAsState(
                        targetValue = if (selected) colors.accentPrimarySoft else colors.textSecondary,
                        animationSpec = tween(160),
                        label = "tabIconTint"
                    )
                    val interactionSource = remember { MutableInteractionSource() }

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(capsuleShape)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null
                            ) {
                                if (!selected) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectTab(tab)
                                }
                            }
                            .padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(contentAlignment = Alignment.TopEnd) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = iconTint,
                                modifier = Modifier.size(17.dp)
                            )
                            if (tab == VideoPlusTab.Settings && showSettingsBadge) {
                                Box(
                                    modifier = Modifier
                                        .offset(x = 3.dp, y = (-2).dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(colors.accentPrimarySoft)
                                )
                            }
                        }
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = androidx.compose.ui.unit.TextUnit(11.5f, androidx.compose.ui.unit.TextUnitType.Sp),
                                letterSpacing = androidx.compose.ui.unit.TextUnit(0.1f, androidx.compose.ui.unit.TextUnitType.Sp),
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 5.dp)
                        )
                    }
                }
            }
        }
    }
}
