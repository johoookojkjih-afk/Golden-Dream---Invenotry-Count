package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class ErpSemanticColors(
    val primary: Color = BrandPrimary,
    val primaryLight: Color = BrandPrimaryLight,
    val accent: Color = BrandAccent,
    val accentBg: Color = BrandAccentLight,
    val accentFg: Color = BrandAccentInk,
    val success: Color = BrandSuccess,
    val warning: Color = BrandWarning,
    val danger: Color = BrandDanger,
    val matchBg: Color = BrandSuccessLight,
    val matchFg: Color = BrandSuccess,
    val shortBg: Color = BrandWarningLight,
    val shortFg: Color = BrandWarningInk,
    val overageBg: Color = BrandDangerLight,
    val overageFg: Color = BrandDanger,
    val pendingBg: Color = SurfaceMutedLight,
    val pendingFg: Color = InkSecondaryLight,
    val infoBg: Color = BrandPrimaryLight,
    val infoFg: Color = BrandPrimary,
    val recountBg: Color = PurpleRecountSoft,
    val recountFg: Color = PurpleRecountInk,
    val recountBorder: Color = BrandWarning,
    val fefoBg: Color = BrandAccentLight,
    val fefoFg: Color = BrandAccentInk,
    val kpiSuccessBg: Color = BrandSuccessSoftTint,
    val kpiInfoBg: Color = BrandAccentSoftTint,
    val kpiWarningBg: Color = BrandWarningSoftTint,
    val kpiDangerBg: Color = BrandDangerSoftTint,
    val chartSkyDeep: Color = BrandSkyDeep,
    val chartCobaltDeep: Color = BrandCobaltDeep,
    val studioCanvas: Color = StudioCanvasDark,
    val studioBackdrop: Color = StudioCanvasBlack,
    val studioOverlayScrim: Color = StudioOverlayScrim,
    val studioCropActive: Color = StudioCropActive,
    val studioOnDark: Color = StudioOnDark,
)

private val LightErpSemanticColors = ErpSemanticColors()

private val HighContrastErpSemanticColors = ErpSemanticColors(
    primary = Color(0xFF1D4ED8),
    primaryLight = Color(0xFFDBEAFE),
    accent = Color(0xFF0284C7),
    accentBg = Color(0xFFBAE6FD),
    accentFg = Color(0xFF0C4A6E),
    success = Color(0xFF15803D),
    warning = Color(0xFFD97706),
    danger = Color(0xFFB91C1C),
    matchBg = Color(0xFFBBF7D0),
    matchFg = Color(0xFF052E16),
    shortBg = Color(0xFFFDE68A),
    shortFg = Color(0xFF451A03),
    overageBg = Color(0xFFFECACA),
    overageFg = Color(0xFF450A0A),
    pendingBg = Color(0xFFE2E8F0),
    pendingFg = Color(0xFF0F172A),
    infoBg = Color(0xFFDBEAFE),
    infoFg = Color(0xFF0F172A),
    recountBg = Color(0xFFE9D5FF),
    recountFg = Color(0xFF3B0764),
    recountBorder = Color(0xFFB45309),
    fefoBg = Color(0xFFBAE6FD),
    fefoFg = Color(0xFF082F49),
    kpiSuccessBg = Color(0xFFBBF7D0),
    kpiInfoBg = Color(0xFFBAE6FD),
    kpiWarningBg = Color(0xFFFDE68A),
    kpiDangerBg = Color(0xFFFECACA),
    chartSkyDeep = Color(0xFF0369A1),
    chartCobaltDeep = Color(0xFF1E40AF),
)

private val DarkErpSemanticColors = ErpSemanticColors(
    primary = Color(0xFF60A5FA),
    primaryLight = Color(0xFF1E3A8A),
    accent = Color(0xFF38BDF8),
    accentBg = Color(0xFF0C4A6E),
    accentFg = Color(0xFFE0F2FE),
    success = Color(0xFF4ADE80),
    warning = Color(0xFFFBBF24),
    danger = Color(0xFFF87171),
    matchBg = Color(0xFF14532D),
    matchFg = Color(0xFFBBF7D0),
    shortBg = Color(0xFF78350F),
    shortFg = Color(0xFFFDE68A),
    overageBg = Color(0xFF7F1D1D),
    overageFg = Color(0xFFFECACA),
    pendingBg = Color(0xFF1E293B),
    pendingFg = Color(0xFFCBD5E1),
    infoBg = Color(0xFF1E3A8A),
    infoFg = Color(0xFFDBEAFE),
    recountBg = Color(0xFF581C87),
    recountFg = Color(0xFFF3E8FF),
    recountBorder = Color(0xFFFBBF24),
    fefoBg = Color(0xFF0C4A6E),
    fefoFg = Color(0xFFBAE6FD),
    kpiSuccessBg = Color(0xFF064E3B),
    kpiInfoBg = Color(0xFF0C4A6E),
    kpiWarningBg = Color(0xFF78350F),
    kpiDangerBg = Color(0xFF7F1D1D),
    chartSkyDeep = Color(0xFF38BDF8),
    chartCobaltDeep = Color(0xFF60A5FA),
)

val LocalErpSemanticColors = staticCompositionLocalOf { LightErpSemanticColors }

private val LightColors = lightColorScheme(
    primary = BrandPrimary,
    onPrimary = Color.White,
    primaryContainer = BrandPrimaryLight,
    onPrimaryContainer = BrandPrimaryDarkInk,
    secondary = BrandWarning,
    onSecondary = Color.White,
    secondaryContainer = BrandWarningLight,
    onSecondaryContainer = BrandWarningInk,
    tertiary = BrandSuccess,
    onTertiary = Color.White,
    tertiaryContainer = BrandSuccessLight,
    onTertiaryContainer = BrandSuccessInk,
    error = BrandDanger,
    onError = Color.White,
    errorContainer = BrandDangerLight,
    onErrorContainer = BrandDanger,
    background = CanvasLight,
    onBackground = InkPrimaryLight,
    surface = SurfaceCardLight,
    onSurface = InkPrimaryLight,
    surfaceVariant = SurfaceMutedLight,
    onSurfaceVariant = InkSecondaryLight,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = CanvasLight,
    surfaceContainer = SurfaceCardLight,
    surfaceContainerHigh = SurfaceMutedLight,
    surfaceContainerHighest = OutlineLight,
    outline = OutlineLight,
    outlineVariant = OutlineStrongLight,
)

private val HighContrastLightColors = lightColorScheme(
    primary = Color(0xFF1E40AF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF020617),
    secondary = Color(0xFFB45309),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFDE68A),
    onSecondaryContainer = Color(0xFF451A03),
    tertiary = Color(0xFF15803D),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFBBF7D0),
    onTertiaryContainer = Color(0xFF052E16),
    error = Color(0xFF991B1B),
    onError = Color.White,
    errorContainer = Color(0xFFFECACA),
    onErrorContainer = Color(0xFF450A0A),
    background = CanvasLight,
    onBackground = Color(0xFF020617),
    surface = SurfaceCardLight,
    onSurface = Color(0xFF020617),
    surfaceVariant = SurfaceMutedLight,
    onSurfaceVariant = Color(0xFF0F172A),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF1F5F9),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFF1F5F9),
    surfaceContainerHighest = Color(0xFFE2E8F0),
    outline = Color(0xFF1E293B),
    outlineVariant = Color(0xFF475569),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF60A5FA),
    onPrimary = Color(0xFF0F172A),
    primaryContainer = Color(0xFF1E3A8A),
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = Color(0xFFFBBF24),
    onSecondary = Color(0xFF0F172A),
    secondaryContainer = Color(0xFF78350F),
    onSecondaryContainer = Color(0xFFFDE68A),
    tertiary = Color(0xFF4ADE80),
    onTertiary = Color(0xFF0F172A),
    tertiaryContainer = Color(0xFF14532D),
    onTertiaryContainer = Color(0xFFBBF7D0),
    error = Color(0xFFF87171),
    onError = Color(0xFF0F172A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFECACA),
    background = Color(0xFF0B1120),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF0F172A),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFF94A3B8),
    surfaceContainerLowest = Color(0xFF020617),
    surfaceContainerLow = Color(0xFF0F172A),
    surfaceContainer = Color(0xFF1E293B),
    surfaceContainerHigh = Color(0xFF1E293B),
    surfaceContainerHighest = Color(0xFF334155),
    outline = Color(0xFF334155),
    outlineVariant = Color(0xFF475569),
)

val StockSyncShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),   // Chips / badges
    small = RoundedCornerShape(8.dp),        // Chips
    medium = RoundedCornerShape(12.dp),      // Buttons / inputs
    large = RoundedCornerShape(16.dp),       // Cards
    extraLarge = RoundedCornerShape(20.dp),  // Dialogs
)

@Composable
fun StockSyncTheme(
    darkTheme: Boolean = false,
    highContrastMode: Boolean = false,
    typography: Typography = StockSyncTypography,
    content: @Composable () -> Unit,
) {
    val semanticColors = when {
        darkTheme -> DarkErpSemanticColors
        highContrastMode -> HighContrastErpSemanticColors
        else -> LightErpSemanticColors
    }
    val colorScheme = when {
        darkTheme -> DarkColors
        highContrastMode -> HighContrastLightColors
        else -> LightColors
    }
    CompositionLocalProvider(
        LocalErpSemanticColors provides semanticColors,
        LocalHighContrastMode provides highContrastMode,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = StockSyncShapes,
            content = content,
        )
    }
}
