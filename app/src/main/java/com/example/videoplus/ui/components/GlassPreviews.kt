package com.example.videoplus.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.videoplus.core.theme.VideoPlusTheme

@Preview(name = "Liquid Glass Design System", widthDp = 390)
@Composable
private fun LiquidGlassDesignSystemPreview() {
    VideoPlusTheme {
        LiquidGlassBackground(modifier = Modifier.height(640.dp)) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                VideoPlusHeader(
                    engineStatusLabel = "Listo",
                    engineStatusTone = GlassTone.Success
                )

                GlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Descarga en curso",
                            style = VideoPlusTheme.hudTypography.sectionHeader,
                            color = VideoPlusTheme.colors.textSecondary
                        )
                        GlassPill(label = "Sin marca de agua", tone = GlassTone.Purple)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Text(
                            text = "72.4%",
                            style = VideoPlusTheme.hudTypography.telemetryHero,
                            color = VideoPlusTheme.colors.textPrimary,
                            modifier = Modifier.alignByBaseline()
                        )
                        Text(
                            text = "16.2 MB/s · ETA 00:03",
                            style = VideoPlusTheme.hudTypography.telemetryValue,
                            color = VideoPlusTheme.colors.telemetry,
                            modifier = Modifier.alignByBaseline()
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    GlassProgressBar(progress = 0.724f)
                    Spacer(modifier = Modifier.height(14.dp))
                    GlassDangerButton(
                        text = "Cancelar",
                        onClick = {},
                        icon = Icons.Rounded.Close,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                GlassPrimaryButton(
                    text = "Descargar",
                    onClick = {},
                    icon = Icons.Rounded.Download
                )

                VideoPlusBottomBar(
                    currentTab = VideoPlusTab.Downloader,
                    onSelectTab = {}
                )
            }
        }
    }
}
