package com.example.videoplus.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.videoplus.BuildConfig
import com.example.videoplus.core.engine.PlatformDetector
import com.example.videoplus.core.theme.VideoPlusTheme
import com.example.videoplus.core.update.AppUpdateRelease
import com.example.videoplus.core.update.AppUpdateState
import java.io.File
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateAvailableSheet(
    updateState: AppUpdateState,
    onDownloadAndInstall: (AppUpdateRelease) -> Unit,
    onCancelDownload: () -> Unit,
    onInstallNow: (File, AppUpdateRelease) -> Unit,
    onOpenPermissionSettings: () -> Unit,
    onRetryCheck: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = VideoPlusTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = {
            if (updateState !is AppUpdateState.Downloading) {
                onDismiss()
            }
        },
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
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            when (updateState) {
                is AppUpdateState.Available -> {
                    val release = updateState.release
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(colors.purpleGlassFill)
                                    .border(1.dp, colors.purpleGlassBorder, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SystemUpdate,
                                    contentDescription = null,
                                    tint = colors.accentPrimarySoft,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "Actualización disponible",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "v${BuildConfig.VERSION_NAME} → v${release.versionName}",
                                    style = VideoPlusTheme.hudTypography.telemetryValue,
                                    color = colors.accentPrimarySoft
                                )
                            }
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Cerrar",
                                tint = colors.textSecondary
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlassPill(
                            label = "v${release.versionName}",
                            tone = GlassTone.Purple,
                            showLed = false
                        )
                        if (release.assetSizeBytes > 0L) {
                            GlassPill(
                                label = PlatformDetector.formatFileSize(release.assetSizeBytes),
                                tone = GlassTone.Telemetry,
                                showLed = false
                            )
                        }
                        Text(
                            text = release.assetName,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.glassControlFill)
                            .border(0.8.dp, colors.glassDivider, RoundedCornerShape(16.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NewReleases,
                                contentDescription = null,
                                tint = colors.accentPrimarySoft,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "NOVEDADES DE LA VERSIÓN",
                                style = VideoPlusTheme.hudTypography.sectionHeader,
                                color = colors.textSecondary
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 64.dp, max = 230.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            Text(
                                text = release.releaseNotes,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textBody
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(15.dp))
                                .clickable(onClick = onDismiss),
                            shape = RoundedCornerShape(15.dp),
                            color = colors.glassControlFill,
                            border = BorderStroke(0.9.dp, colors.glassDivider)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "Más tarde",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.textPrimary
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1.5f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(15.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(colors.accentPrimary, colors.accentPrimarySoft)
                                    )
                                )
                                .clickable { onDownloadAndInstall(release) },
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Descargar e instalar",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                is AppUpdateState.Downloading -> {
                    val smoothFraction by animateFloatAsState(
                        targetValue = (updateState.progressPercent / 100f).coerceIn(0f, 1f),
                        animationSpec = tween(180),
                        label = "apkUpdateProgress"
                    )
                    val downloadedText = PlatformDetector.formatFileSize(updateState.bytesDownloaded)
                    val totalText = if (updateState.totalBytes > 0L) {
                        PlatformDetector.formatFileSize(updateState.totalBytes)
                    } else {
                        "--"
                    }
                    val percentText = String.format(Locale.US, "%.1f%%", updateState.progressPercent)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Descargando VideoPlus v${updateState.release.versionName}",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = updateState.release.assetName,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = percentText,
                            style = VideoPlusTheme.hudTypography.telemetryHero.copy(
                                fontFeatureSettings = "tnum"
                            ),
                            color = colors.accentPrimarySoft
                        )
                    }

                    LinearProgressIndicator(
                        progress = { smoothFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = colors.accentPrimarySoft,
                        trackColor = colors.glassControlFill,
                        strokeCap = StrokeCap.Round
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "$downloadedText / $totalText",
                            style = VideoPlusTheme.hudTypography.telemetryValue.copy(
                                fontFeatureSettings = "tnum"
                            ),
                            color = colors.textSecondary
                        )
                        Text(
                            text = "GitHub Releases",
                            style = VideoPlusTheme.hudTypography.telemetryCaption,
                            color = colors.textMuted
                        )
                    }

                    GlassDangerButton(
                        text = "Cancelar",
                        onClick = onCancelDownload
                    )
                }

                is AppUpdateState.ReadyToInstall -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (updateState.permissionRequired) colors.warningSurface
                                        else colors.successSurface
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (updateState.permissionRequired) colors.warningBorder
                                        else colors.successBorder,
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (updateState.permissionRequired) {
                                        Icons.Rounded.Security
                                    } else {
                                        Icons.Rounded.InstallMobile
                                    },
                                    contentDescription = null,
                                    tint = if (updateState.permissionRequired) colors.warning else colors.success,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = if (updateState.permissionRequired) {
                                        "Permiso necesario"
                                    } else {
                                        "Actualización lista para instalar"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "VideoPlus v${updateState.release.versionName}",
                                    style = VideoPlusTheme.hudTypography.telemetryValue,
                                    color = colors.textSecondary
                                )
                            }
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Cerrar",
                                tint = colors.textSecondary
                            )
                        }
                    }

                    if (updateState.permissionRequired) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.warningSurface)
                                .border(1.dp, colors.warningBorder, RoundedCornerShape(14.dp))
                                .padding(12.dp)
                        ) {
                            Text(
                                text = "Activa 'Permitir desde esta fuente' para instalar la actualización.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textPrimary
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(15.dp))
                                .clickable(onClick = onDismiss),
                            shape = RoundedCornerShape(15.dp),
                            color = colors.glassControlFill,
                            border = BorderStroke(0.9.dp, colors.glassDivider)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "Más tarde",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.textPrimary
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1.4f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(15.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(colors.accentPrimary, colors.accentPrimarySoft)
                                    )
                                )
                                .clickable {
                                    if (updateState.permissionRequired) {
                                        onOpenPermissionSettings()
                                    } else {
                                        onInstallNow(updateState.apkFile, updateState.release)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (updateState.permissionRequired) {
                                        Icons.Rounded.Security
                                    } else {
                                        Icons.Rounded.InstallMobile
                                    },
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (updateState.permissionRequired) {
                                        "Permitir e instalar"
                                    } else {
                                        "Instalar ahora"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                is AppUpdateState.Error -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = colors.error
                            )
                            Text(
                                text = "Error al actualizar",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Cerrar",
                                tint = colors.textSecondary
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.errorSurface)
                            .border(1.dp, colors.errorBorder, RoundedCornerShape(14.dp))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = updateState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textPrimary
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onDismiss),
                            shape = RoundedCornerShape(14.dp),
                            color = colors.glassControlFill,
                            border = BorderStroke(0.9.dp, colors.glassDivider)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "Cerrar",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.textPrimary
                                )
                            }
                        }
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onRetryCheck),
                            shape = RoundedCornerShape(14.dp),
                            color = colors.purpleGlassFill,
                            border = BorderStroke(1.dp, colors.purpleGlassBorder)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    tint = colors.accentPrimarySoft,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Reintentar",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.textPrimary
                                )
                            }
                        }
                    }
                }

                else -> {
                    Text(
                        text = "Ya tienes la última versión instalada (v${BuildConfig.VERSION_NAME}).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}
