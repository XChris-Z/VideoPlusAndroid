package com.example.videoplus.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.example.videoplus.BuildConfig
import com.example.videoplus.EngineInitState
import com.example.videoplus.core.engine.DownloadFormat
import com.example.videoplus.core.engine.DownloadQuality
import com.example.videoplus.core.engine.MediaPlatform
import com.example.videoplus.core.theme.VideoPlusTheme
import com.example.videoplus.core.update.AppUpdateState
import com.example.videoplus.ui.components.FormatPickerBottomSheet
import com.example.videoplus.ui.components.GlassGroupedSection
import com.example.videoplus.ui.components.GlassPill
import com.example.videoplus.ui.components.GlassTone
import com.example.videoplus.viewmodel.EngineUpdateUiState
import com.example.videoplus.viewmodel.VideoPlusUiState

private const val AUTHOR_NAME = "XChris-Z"
private const val AUTHOR_GITHUB_URL = "https://github.com/XChris-Z"

@Composable
fun SettingsScreen(
    uiState: VideoPlusUiState,
    onToggleAutoDownloadOnShare: (Boolean) -> Unit,
    onToggleAutoLoadPreview: (Boolean) -> Unit,
    onSelectDefaultFormatAndQuality: (DownloadFormat, DownloadQuality) -> Unit,
    onToggleWifiOnly: (Boolean) -> Unit,
    onClearTempCache: ((String) -> Unit) -> Unit,
    onToggleAutoUpdateEngine: (Boolean) -> Unit,
    onUpdateEngine: () -> Unit,
    onDismissUpdateFeedback: () -> Unit,
    onLoginWithCookies: (MediaPlatform) -> Unit,
    onLogoutCookies: (MediaPlatform) -> Unit,
    modifier: Modifier = Modifier,
    onCheckAppUpdates: () -> Unit = {},
    onOpenAppUpdateSheet: () -> Unit = {}
) {
    val colors = VideoPlusTheme.colors
    val spacing = VideoPlusTheme.spacing
    val context = LocalContext.current

    var showChangelogDialog by remember { mutableStateOf(false) }
    var showDefaultFormatSheet by remember { mutableStateOf(false) }

    val notificationsGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                start = spacing.screenHorizontal,
                end = spacing.screenHorizontal,
                top = spacing.screenVertical,
                bottom = spacing.bottomBarClearance
            ),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Ajustes",
                style = MaterialTheme.typography.headlineMedium,
                color = colors.textPrimary
            )
            GlassPill(
                label = "v${BuildConfig.VERSION_NAME}",
                tone = GlassTone.Purple,
                showLed = false
            )
        }

        // --- Sección 1: Descargas (General) ---
        GlassGroupedSection(title = "Descargas") {
            SettingsSwitchRow(
                icon = Icons.Rounded.Share,
                title = "Descarga automática al compartir",
                subtitle = "Inicia descargas automáticamente desde TikTok, YouTube, Instagram o X",
                checked = uiState.preferences.autoDownloadOnShare,
                onCheckedChange = onToggleAutoDownloadOnShare
            )
            GlassDividerLine()
            SettingsSwitchRow(
                icon = Icons.Rounded.Preview,
                title = "Cargar vista previa automáticamente",
                subtitle = "Obtiene miniatura y título en segundo plano sin bloquear el botón descargar",
                checked = uiState.preferences.autoLoadPreview,
                onCheckedChange = onToggleAutoLoadPreview
            )
            GlassDividerLine()
            SettingsNavigationRow(
                icon = Icons.Rounded.HighQuality,
                title = "Formato y calidad por defecto",
                subtitle = "${uiState.preferences.lastFormat.label} · ${uiState.preferences.lastQuality.label}",
                onClick = { showDefaultFormatSheet = true }
            )
            GlassDividerLine()
            SettingsSwitchRow(
                icon = Icons.Rounded.Wifi,
                title = "Descargar solo con Wi-Fi",
                subtitle = "Evita el consumo de datos móviles al iniciar descargas",
                checked = uiState.preferences.wifiOnlyDownloads,
                onCheckedChange = onToggleWifiOnly
            )
            GlassDividerLine()
            SettingsActionRow(
                icon = Icons.Rounded.CleaningServices,
                title = "Limpiar caché temporal",
                subtitle = "Espacio temporal actual: ${uiState.tempCacheSizeFormatted}",
                trailingBadge = uiState.tempCacheSizeFormatted,
                onClick = {
                    onClearTempCache { freed ->
                        Toast.makeText(
                            context,
                            "Caché liberada ($freed)",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            )
        }

        // --- Sección 2: Cuentas y Cookies (100% Privado y Local) ---
        GlassGroupedSection(title = "Cuentas y Cookies") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = colors.success,
                    modifier = Modifier.size(17.dp)
                )
                Text(
                    text = "Inicias sesión directamente en el sitio oficial. Las cookies se guardan solo en almacenamiento privado local y nunca se envían a servidores externos.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            }
            GlassDividerLine()
            CookieSessionRow(
                platform = MediaPlatform.X_TWITTER,
                isConnected = uiState.cookieSessions[MediaPlatform.X_TWITTER] == true,
                onLogin = { onLoginWithCookies(MediaPlatform.X_TWITTER) },
                onLogout = {
                    onLogoutCookies(MediaPlatform.X_TWITTER)
                    Toast.makeText(context, "Sesión de X / Twitter cerrada", Toast.LENGTH_SHORT).show()
                }
            )
            GlassDividerLine()
            CookieSessionRow(
                platform = MediaPlatform.INSTAGRAM,
                isConnected = uiState.cookieSessions[MediaPlatform.INSTAGRAM] == true,
                onLogin = { onLoginWithCookies(MediaPlatform.INSTAGRAM) },
                onLogout = {
                    onLogoutCookies(MediaPlatform.INSTAGRAM)
                    Toast.makeText(context, "Sesión de Instagram cerrada", Toast.LENGTH_SHORT).show()
                }
            )
            GlassDividerLine()
            CookieSessionRow(
                platform = MediaPlatform.YOUTUBE,
                isConnected = uiState.cookieSessions[MediaPlatform.YOUTUBE] == true,
                onLogin = { onLoginWithCookies(MediaPlatform.YOUTUBE) },
                onLogout = {
                    onLogoutCookies(MediaPlatform.YOUTUBE)
                    Toast.makeText(context, "Sesión de YouTube cerrada", Toast.LENGTH_SHORT).show()
                }
            )
        }

        // --- Sección 3: Motor yt-dlp ---
        GlassGroupedSection(title = "Motor yt-dlp") {
            SettingsSwitchRow(
                icon = Icons.Rounded.AutoMode,
                title = "Actualizar automáticamente",
                subtitle = "Comprueba actualizaciones silenciosas en segundo plano al iniciar con internet",
                checked = uiState.preferences.autoUpdateEngine,
                onCheckedChange = onToggleAutoUpdateEngine
            )
            GlassDividerLine()
            EngineStatusAndUpdateRow(
                initState = uiState.engineInitState,
                engineVersion = uiState.engineVersion,
                updateState = uiState.engineUpdateState,
                onUpdateClick = onUpdateEngine,
                onDismissFeedback = onDismissUpdateFeedback
            )
        }

        // --- Sección 4: Actualizaciones de VideoPlus (GitHub Releases) ---
        GlassGroupedSection(title = "Actualizaciones") {
            AppUpdatesSectionContent(
                appUpdateState = uiState.appUpdateState,
                onCheckUpdates = onCheckAppUpdates,
                onOpenUpdateSheet = onOpenAppUpdateSheet
            )
        }

        // --- Sección 5: Acerca de VideoPlus ---
        GlassGroupedSection(title = "Acerca de VideoPlus") {
            SettingsNavigationRow(
                icon = Icons.Rounded.Code,
                title = "Desarrollado por $AUTHOR_NAME",
                subtitle = AUTHOR_GITHUB_URL,
                trailingPill = {
                    GlassPill(
                        label = "GitHub",
                        tone = GlassTone.Purple,
                        showLed = false
                    )
                },
                onClick = {
                    val intent = Intent(Intent.ACTION_VIEW, AUTHOR_GITHUB_URL.toUri())
                    runCatching { context.startActivity(intent) }
                }
            )
            GlassDividerLine()
            SettingsNavigationRow(
                icon = Icons.Rounded.NewReleases,
                title = "Novedades (Changelog)",
                subtitle = "Consulta los cambios de v${BuildConfig.VERSION_NAME} y el esquema SemVer",
                onClick = { showChangelogDialog = true }
            )
            GlassDividerLine()
            SettingsNavigationRow(
                icon = Icons.Rounded.NotificationsActive,
                title = "Permisos de notificaciones",
                subtitle = if (notificationsGranted) {
                    "Permitidas · Progreso en segundo plano activo"
                } else {
                    "Desactivadas · Toca para habilitarlas en el sistema"
                },
                trailingPill = {
                    GlassPill(
                        label = if (notificationsGranted) "Activas" else "Revisar",
                        tone = if (notificationsGranted) GlassTone.Success else GlassTone.Warning
                    )
                },
                onClick = {
                    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        }
                    } else {
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", context.packageName, null)
                        }
                    }
                    runCatching { context.startActivity(intent) }
                }
            )
            GlassDividerLine()
            SettingsInfoRow(
                icon = Icons.Rounded.Info,
                title = "Versión actual",
                value = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
            )
        }

        // Pie discreto de autoría
        Text(
            text = "VideoPlus · $AUTHOR_NAME",
            style = VideoPlusTheme.hudTypography.telemetryCaption,
            color = colors.textMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 8.dp)
        )
    }

    if (showDefaultFormatSheet) {
        FormatPickerBottomSheet(
            currentQuality = uiState.preferences.lastQuality,
            hasReadyMedia = false,
            mediaTitle = "Predeterminado para nuevas descargas",
            onDismiss = { showDefaultFormatSheet = false },
            onConfirmSelection = { format, quality, _ ->
                showDefaultFormatSheet = false
                onSelectDefaultFormatAndQuality(format, quality)
            }
        )
    }

    if (showChangelogDialog) {
        LiquidChangelogDialog(onDismiss = { showChangelogDialog = false })
    }
}

@Composable
private fun CookieSessionRow(
    platform: MediaPlatform,
    isConnected: Boolean,
    onLogin: () -> Unit,
    onLogout: () -> Unit
) {
    val colors = VideoPlusTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsIconBox(Icons.Rounded.AccountCircle)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = if (platform == MediaPlatform.YOUTUBE) {
                    "${platform.displayName} (Opcional)"
                } else {
                    platform.displayName
                },
                style = MaterialTheme.typography.titleSmall,
                color = colors.textPrimary
            )
            if (platform == MediaPlatform.YOUTUBE) {
                Text(
                    text = "Opcional · Solo para videos privados, de miembros o +18",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            }
            GlassPill(
                label = if (isConnected) "Conectado" else "Sin sesión",
                tone = if (isConnected) GlassTone.Success else GlassTone.Neutral
            )
        }

        if (isConnected) {
            GlassPill(
                label = "Cerrar sesión",
                tone = GlassTone.Error,
                showLed = false,
                onClick = onLogout
            )
        } else {
            GlassPill(
                label = "Iniciar sesión",
                tone = GlassTone.Purple,
                showLed = false,
                onClick = onLogin
            )
        }
    }
}

@Composable
private fun GlassDividerLine() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 54.dp, end = 16.dp),
        thickness = 0.7.dp,
        color = VideoPlusTheme.colors.glassDivider
    )
}

@Composable
private fun SettingsIconBox(icon: ImageVector) {
    val colors = VideoPlusTheme.colors
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(colors.glassControlFill),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.accentPrimarySoft,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = VideoPlusTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsIconBox(icon)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = colors.textPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.textPrimary,
                checkedTrackColor = colors.accentPrimary,
                uncheckedThumbColor = colors.textSecondary,
                uncheckedTrackColor = colors.glassControlFill,
                uncheckedBorderColor = colors.glassBorderTop
            )
        )
    }
}

@Composable
private fun SettingsNavigationRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    trailingPill: (@Composable () -> Unit)? = null
) {
    val colors = VideoPlusTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsIconBox(icon)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = colors.textPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
            )
        }
        if (trailingPill != null) {
            trailingPill()
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = colors.textSecondary,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    trailingBadge: String,
    onClick: () -> Unit
) {
    val colors = VideoPlusTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsIconBox(icon)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = colors.textPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
            )
        }
        GlassPill(
            label = trailingBadge,
            tone = GlassTone.Neutral,
            showLed = false
        )
    }
}

@Composable
private fun SettingsInfoRow(
    icon: ImageVector,
    title: String,
    value: String
) {
    val colors = VideoPlusTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsIconBox(icon)
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = VideoPlusTheme.hudTypography.telemetryCaption,
            color = colors.textSecondary
        )
    }
}

@Composable
private fun EngineStatusAndUpdateRow(
    initState: EngineInitState,
    engineVersion: String?,
    updateState: EngineUpdateUiState,
    onUpdateClick: () -> Unit,
    onDismissFeedback: () -> Unit
) {
    val colors = VideoPlusTheme.colors
    val isUpdating = updateState is EngineUpdateUiState.Updating
    val canUpdate = !isUpdating && initState is EngineInitState.Ready

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val statusLabel = when (initState) {
                EngineInitState.Ready -> "yt-dlp ${engineVersion ?: "Integrado"}"
                EngineInitState.Initializing -> "Inicializando núcleo..."
                is EngineInitState.Error -> "Error al inicializar"
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "Estado del núcleo",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary
                )
                Text(
                    text = "$statusLabel · FFmpeg · Aria2c",
                    style = VideoPlusTheme.hudTypography.telemetryCaption,
                    color = colors.telemetry,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isUpdating) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = colors.accentPrimarySoft
                )
            } else {
                GlassPill(
                    label = "Actualizar motor yt-dlp",
                    tone = if (canUpdate) GlassTone.Purple else GlassTone.Neutral,
                    showLed = false,
                    onClick = if (canUpdate) onUpdateClick else null
                )
            }
        }

        if (updateState is EngineUpdateUiState.Feedback) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (updateState.isError) colors.errorSurface else colors.successSurface)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = updateState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (updateState.isError) Color(0xFFFCA5A5) else Color(0xFF6EE7B7),
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "OK",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    modifier = Modifier
                        .clickable(onClick = onDismissFeedback)
                        .padding(start = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun AppUpdatesSectionContent(
    appUpdateState: AppUpdateState,
    onCheckUpdates: () -> Unit,
    onOpenUpdateSheet: () -> Unit
) {
    val colors = VideoPlusTheme.colors
    val isChecking = appUpdateState is AppUpdateState.Checking
    val isDownloading = appUpdateState is AppUpdateState.Downloading

    val statusText = when (appUpdateState) {
        AppUpdateState.Idle -> "Comprueba nuevas versiones oficiales en GitHub Releases"
        AppUpdateState.Checking -> "Consultando última versión en GitHub..."
        is AppUpdateState.UpToDate ->
            "Ya tienes la última versión instalada (v${appUpdateState.currentVersion})."
        is AppUpdateState.Available ->
            "Nueva versión disponible: v${appUpdateState.release.versionName}"
        is AppUpdateState.Downloading ->
            "Descargando v${appUpdateState.release.versionName} (${appUpdateState.progressPercent.toInt()}%)"
        is AppUpdateState.ReadyToInstall ->
            if (appUpdateState.permissionRequired) {
                "Activa 'Permitir desde esta fuente' para instalar v${appUpdateState.release.versionName}"
            } else {
                "APK v${appUpdateState.release.versionName} listo para instalar"
            }
        is AppUpdateState.Error -> appUpdateState.message
    }

    val statusColor = when (appUpdateState) {
        is AppUpdateState.Available, is AppUpdateState.Downloading -> colors.accentPrimarySoft
        is AppUpdateState.ReadyToInstall -> if (appUpdateState.permissionRequired) colors.warning else colors.success
        is AppUpdateState.UpToDate -> colors.success
        is AppUpdateState.Error -> colors.error
        else -> colors.textSecondary
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsIconBox(Icons.Rounded.SystemUpdate)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "VideoPlus v${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = statusColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(enabled = !isChecking && !isDownloading, onClick = onCheckUpdates),
                shape = RoundedCornerShape(14.dp),
                color = colors.purpleGlassFill,
                border = BorderStroke(1.dp, colors.purpleGlassBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isChecking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = colors.accentPrimarySoft
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Buscando...",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.textPrimary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = null,
                            tint = colors.accentPrimarySoft,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Buscar actualizaciones",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            val actionLabel = when (appUpdateState) {
                is AppUpdateState.ReadyToInstall -> "Instalar"
                is AppUpdateState.Downloading -> "Progreso"
                is AppUpdateState.Available -> "Ver v${appUpdateState.release.versionName}"
                else -> null
            }
            if (actionLabel != null) {
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onOpenUpdateSheet),
                    shape = RoundedCornerShape(14.dp),
                    color = colors.successSurface,
                    border = BorderStroke(1.dp, colors.successBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.InstallMobile,
                            contentDescription = null,
                            tint = colors.success,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = actionLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.textPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LiquidChangelogDialog(onDismiss: () -> Unit) {
    val colors = VideoPlusTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.glassSheetSurface,
        shape = RoundedCornerShape(24.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Novedades",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.textPrimary
                )
                GlassPill(label = "v${BuildConfig.VERSION_NAME}", tone = GlassTone.Purple, showLed = false)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "v1.4.4 · Audio YouTube nativo (M4A/MP3) y corrección de sesiones",
                        style = VideoPlusTheme.hudTypography.telemetryValue,
                        color = colors.accentPrimarySoft
                    )
                    Text(
                        text = "• Audio M4A y MP3 de YouTube descargado primero por motor nativo rápido (NewPipeExtractor + OkHttp + FFmpeg embebido) sin depender de cookies.\n• yt-dlp para YouTube ejecuta siempre el primer intento anónimo sin --cookies y solo reintenta con cookies (clientes tv/web_safari/web) ante errores reales de acceso.\n• Clasificador de errores basado solo en líneas ERROR:, validación estricta de cookies de sesión en YouTube (opcional) e Inicio más limpio sin la tarjeta Cambiar.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textBody
                    )
                }

                HorizontalDivider(thickness = 0.7.dp, color = colors.glassDivider)

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "v1.4.3 · Blindaje de actualizaciones, aviso sutil y galería README",
                        style = VideoPlusTheme.hudTypography.telemetryValue,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "• Verificación estricta de tag vs versionName/versionCode en GitHub Actions y verificación interna del APK descargado antes de instalar.\n• CacheControl.FORCE_NETWORK y nombre único por versión para evitar instalar cachés viejas.\n• Notificación silenciosa (IMPORTANCE_LOW) y píldora Liquid Glass compacta y animada en Inicio.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textBody
                    )
                }

                HorizontalDivider(thickness = 0.7.dp, color = colors.glassDivider)

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "v1.4.1 · Instagram JSON recursivo, Notificación de updates y Borrado real",
                        style = VideoPlusTheme.hudTypography.telemetryValue,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "• Extractor de Instagram con detección de redirecciones a login, validación JSON, lectura de <script type=\"application/json\" data-sjs> y buscador recursivo de carousel_media / edge_sidecar_to_children.\n• Notificación real del sistema y revisión periódica cada 24h con WorkManager al detectar nueva release en GitHub + banner descartable en Inicio.\n• Borrado real de archivos del teléfono en Historial y visores usando MediaStore.createDeleteRequest / RecoverableSecurityException y confirmación explícita.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textBody
                    )
                }

                HorizontalDivider(thickness = 0.7.dp, color = colors.glassDivider)

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "v1.4.0 · Actualizaciones nativas vía GitHub Releases",
                        style = VideoPlusTheme.hudTypography.telemetryValue,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "• Nuevo gestor AppUpdateManager conectado a GitHub Releases (XChris-Z/VideoPlusAndroid) con comparación estricta SemVer.\n• Descarga directa del APK con progreso fluido en vivo, limpieza de caché previa e instalación segura vía FileProvider (compatible con HyperOS / Android 8–15+).\n• Comprobación silenciosa al iniciar con aviso discreto en Ajustes y hoja modal de novedades.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textBody
                    )
                }

                HorizontalDivider(thickness = 0.7.dp, color = colors.glassDivider)

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "v1.3.3 · Hoja estilo Snaptube unificada y Cookies #HttpOnly_",
                        style = VideoPlusTheme.hudTypography.telemetryValue,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "• Al pulsar Descargar o Cambiar en Inicio siempre se abre la hoja modal estilo Snaptube adaptada al enlace (calidades Audio/Video, imagen única o carrusel multi-media).\n• Soporte completo para cookies #HttpOnly_ (sessionid de Instagram y auth_token de X) en Netscape + CookieManager en vivo.\n• Extractor de Instagram con seguimiento de redirecciones, BigInteger para shortcodeToMediaId, 4 endpoints ordenados y diagnóstico explícito sin saltarse el menú en silencio.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textBody
                    )
                }

                HorizontalDivider(thickness = 0.7.dp, color = colors.glassDivider)

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "v1.3.2 · Carruseles reales de Instagram y Rescate seguro",
                        style = VideoPlusTheme.hudTypography.telemetryValue,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "• Conversión Base64 shortcodeToMediaId y consulta directa a i.instagram.com / www.instagram.com /api/v1/media/{mediaId}/info/ + /embed/captioned/ para extraer todas las fotos y videos de carruseles.\n• Barrera de seguridad: Instagram y X se inspeccionan automáticamente al pegar sin mandar publicaciones de fotos a yt-dlp.\n• Rescate de videos válidos en caché si yt-dlp arroja error parcial en carruseles mixtos.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textBody
                    )
                }

                HorizontalDivider(thickness = 0.7.dp, color = colors.glassDivider)

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "v1.3.1 · YouTube Rápido Real y Carruseles Nativos",
                        style = VideoPlusTheme.hudTypography.telemetryValue,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "• Motor nativo de YouTube prioritario incluso con cookies guardadas (NewPipeExtractor + MediaMuxer, fallback yt-dlp optimizado) e indicador discreto de motor en progreso.\n• Extractor nativo OkHttp mejorado para fotos y carruseles de X (Syndication/GraphQL), Instagram (API/embed) y TikTok Slideshow.\n• Menús adaptativos en Inicio según contenido detectado (Video/Audio, Imagen única o Carrusel multi-media).",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textBody
                    )
                }

                HorizontalDivider(thickness = 0.7.dp, color = colors.glassDivider)

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "v1.3.0 · Carruseles, Visor de Imágenes y YouTube Acelerado",
                        style = VideoPlusTheme.hudTypography.telemetryValue,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "• Caché de streams YouTube (TTL 3 min), timeouts cortos (5–6 s) y clientes android/tv_downgraded para arranque veloz.\n• Miniatura inmediata en Inicio al compartir desde YouTube con descarga automática.\n• Extractor de fotos y carruseles multi-media (X, Instagram, TikTok fotos) con selector visual y guardado en Pictures/VideoPlus.\n• Visor nativo de imágenes (pinch-to-zoom, HorizontalPager, GIF/WEBP) y filtro Imágenes en Historial.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textBody
                    )
                }

                HorizontalDivider(thickness = 0.7.dp, color = colors.glassDivider)

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "v1.2.0 · Motor Híbrido Nativo y Progreso Fluido",
                        style = VideoPlusTheme.hudTypography.telemetryValue,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "• Motor híbrido 100% local: YouTube (NewPipeExtractor + OkHttp + MediaMuxer) y TikTok nativos sin iniciar Python, con respaldo automático de yt-dlp.\n• Corrección de parpadeo en progreso con AnimatedContent desacoplado, dígitos tabulares (tnum) y throttle limpio.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textBody
                    )
                }

                HorizontalDivider(thickness = 0.7.dp, color = colors.glassDivider)

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "v1.1.2 · Vistas previas instantáneas y Títulos reales",
                        style = VideoPlusTheme.hudTypography.telemetryValue,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "• Vista previa ultrarrápida HTTP (<0.5 s) en YouTube y TikTok sin iniciar Python.\n• Inicio de descarga directo con un solo proceso yt-dlp y flags de velocidad.\n• Títulos reales, badges explícitos (MP4/MP3/M4A) y miniaturas offline garantizadas en Historial.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textBody
                    )
                }

                HorizontalDivider(thickness = 0.7.dp, color = colors.glassDivider)

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "v1.1.1 · Estabilidad y Sesiones WebView",
                        style = VideoPlusTheme.hudTypography.telemetryValue,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "• Nombre de APK Release personalizado (VideoPlus-v1.1.1-release.apk).\n• Corrección de rotación horizontal en VideoPlayerScreen sin reiniciar la reproducción.\n• WebView de Cuentas y Cookies corregido con barra fija, soporte IME y detección real de sesión iniciada.\n• Campo de enlace reorganizado con botón Limpiar (X) centrado y Pegar separado.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textBody
                    )
                }

                HorizontalDivider(thickness = 0.7.dp, color = colors.glassDivider)

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "v1.1.0 · Liquid Glass & Reproductores Integrados",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "• Rediseño Liquid Glass sobrio con icono adaptativo y Splash animado.\n• Descarga inmediata sin bloqueo y vista previa silenciosa en segundo plano.\n• Reproductor de Video y Música (Media3 ExoPlayer) y Cookies Netscape locales.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }

                HorizontalDivider(thickness = 0.7.dp, color = colors.glassDivider)

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "v1.0.0 · Lanzamiento inicial",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "• Motor yt-dlp + FFmpeg + Aria2c con ForegroundService y guardado en MediaStore.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }

                Text(
                    text = "VideoPlus · $AUTHOR_NAME",
                    style = VideoPlusTheme.hudTypography.telemetryCaption,
                    color = colors.textMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "Cerrar",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.accentPrimarySoft
                )
            }
        }
    )
}
