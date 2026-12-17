package com.example.videoplus.core.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// --- Canvas Profundo & Luces Ambientales ---
val CanvasOled = Color(0xFF06060A)
val AmbientPurpleGlow = Color(0xFF8B2CF5).copy(alpha = 0.13f)
val AmbientIndigoGlow = Color(0xFF4F46E5).copy(alpha = 0.10f)

// --- Superficies Liquid Glass (Modo Oscuro iOS Sobrio) ---
val GlassSurface = Color(0xFF16161F).copy(alpha = 0.70f)
val GlassSurfaceElevated = Color(0xFF1E1E2A).copy(alpha = 0.78f)
val GlassSheetSurface = Color(0xFF13131C).copy(alpha = 0.94f)
val GlassControlFill = Color.White.copy(alpha = 0.06f)
val GlassBorderTop = Color.White.copy(alpha = 0.18f)
val GlassBorderBottom = Color.White.copy(alpha = 0.04f)
val GlassDivider = Color.White.copy(alpha = 0.08f)

// --- Acento VideoPlus (Morado Eléctrico) ---
val ElectricPurple = Color(0xFF8B2CF5)
val ElectricPurplePressed = Color(0xFF7620D9)
val ElectricPurpleSoft = Color(0xFFA855F7)
val PurpleGlassFill = Color(0xFF8B2CF5).copy(alpha = 0.22f)
val PurpleGlassBorder = Color(0xFFA855F7).copy(alpha = 0.42f)

// --- Acentos Semánticos Cristal ---
val TelemetrySky = Color(0xFF38BDF8)
val TelemetrySkySurface = Color(0xFF0EA5E9).copy(alpha = 0.16f)
val TelemetrySkyBorder = Color(0xFF38BDF8).copy(alpha = 0.35f)

val StatusSuccess = Color(0xFF10B981)
val StatusSuccessSurface = Color(0xFF10B981).copy(alpha = 0.15f)
val StatusSuccessBorder = Color(0xFF10B981).copy(alpha = 0.35f)

val StatusWarning = Color(0xFFF59E0B)
val StatusWarningSurface = Color(0xFFF59E0B).copy(alpha = 0.15f)
val StatusWarningBorder = Color(0xFFF59E0B).copy(alpha = 0.35f)

val StatusError = Color(0xFFEF4444)
val StatusErrorSurface = Color(0xFFEF4444).copy(alpha = 0.15f)
val StatusErrorBorder = Color(0xFFEF4444).copy(alpha = 0.38f)

// --- Tipografía Alto Contraste ---
val TextPrimary = Color(0xFFFFFFFF)
val TextBody = Color(0xFFE5E7EB)
val TextSecondary = Color(0xFF9CA3AF)
val TextMuted = Color(0xFF6B7280)

@Immutable
data class VideoPlusColors(
    val canvas: Color = CanvasOled,
    val ambientPurple: Color = AmbientPurpleGlow,
    val ambientIndigo: Color = AmbientIndigoGlow,
    val glassSurface: Color = GlassSurface,
    val glassSurfaceElevated: Color = GlassSurfaceElevated,
    val glassSheetSurface: Color = GlassSheetSurface,
    val glassControlFill: Color = GlassControlFill,
    val glassBorderTop: Color = GlassBorderTop,
    val glassBorderBottom: Color = GlassBorderBottom,
    val glassDivider: Color = GlassDivider,
    val accentPrimary: Color = ElectricPurple,
    val accentPrimaryPressed: Color = ElectricPurplePressed,
    val accentPrimarySoft: Color = ElectricPurpleSoft,
    val purpleGlassFill: Color = PurpleGlassFill,
    val purpleGlassBorder: Color = PurpleGlassBorder,
    val telemetry: Color = TelemetrySky,
    val telemetrySurface: Color = TelemetrySkySurface,
    val telemetryBorder: Color = TelemetrySkyBorder,
    val success: Color = StatusSuccess,
    val successSurface: Color = StatusSuccessSurface,
    val successBorder: Color = StatusSuccessBorder,
    val warning: Color = StatusWarning,
    val warningSurface: Color = StatusWarningSurface,
    val warningBorder: Color = StatusWarningBorder,
    val error: Color = StatusError,
    val errorSurface: Color = StatusErrorSurface,
    val errorBorder: Color = StatusErrorBorder,
    val textPrimary: Color = TextPrimary,
    val textBody: Color = TextBody,
    val textSecondary: Color = TextSecondary,
    val textMuted: Color = TextMuted
)
