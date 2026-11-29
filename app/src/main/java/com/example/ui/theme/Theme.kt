package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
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
    val matchBg: Color = EmeraldSoft,
    val matchFg: Color = EmeraldSync,
    val shortBg: Color = AmberShortageSoft,
    val shortFg: Color = AmberShortage,
    val overageBg: Color = CrimsonSoft,
    val overageFg: Color = CrimsonAlert,
    val pendingBg: Color = PendingBgLight,
    val pendingFg: Color = PendingInkLight,
    val infoBg: Color = SlateMist,
    val infoFg: Color = SlateCobaltDeep,
)

private val LightErpSemanticColors = ErpSemanticColors()

private val DarkErpSemanticColors = ErpSemanticColors(
    matchBg = EmeraldBgDark,
    matchFg = EmeraldFgDark,
    shortBg = AmberBgDark,
    shortFg = AmberFgDark,
    overageBg = CrimsonBgDark,
    overageFg = CrimsonFgDark,
    pendingBg = PendingBgDark,
    pendingFg = PendingFgDark,
    infoBg = Color(0xFF1E3A8A),
    infoFg = Color(0xFFDBEAFE),
)

val LocalErpSemanticColors = staticCompositionLocalOf { LightErpSemanticColors }

private val LightColors = lightColorScheme(
    primary = DeepSlateNavy,
    onPrimary = Color.White,
    primaryContainer = SlateMist,
    onPrimaryContainer = SlateCobaltDeep,
    secondary = SignalOrange,
    onSecondary = Color.White,
    secondaryContainer = WarmAmberSoft,
    onSecondaryContainer = AmberShortage,
    tertiary = EmeraldSync,
    onTertiary = Color.White,
    tertiaryContainer = EmeraldSoft,
    onTertiaryContainer = EmeraldSync,
    error = CrimsonAlert,
    onError = Color.White,
    errorContainer = CrimsonSoft,
    onErrorContainer = CrimsonAlert,
    background = CanvasLight,
    onBackground = InkPrimaryLight,
    surface = SurfaceCardLight,
    onSurface = InkPrimaryLight,
    surfaceVariant = SurfaceMutedLight,
    onSurfaceVariant = InkSecondaryLight,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = SurfaceCardLight,
    surfaceContainerHigh = SurfaceMutedLight,
    surfaceContainerHighest = Color(0xFFE2E8F0),
    outline = OutlineLight,
)

private val DarkColors = darkColorScheme(
    primary = LightCobalt,
    onPrimary = Color(0xFF0B1120),
    primaryContainer = SlateCobaltDeep,
    onPrimaryContainer = SlateMist,
    secondary = LightOrange,
    onSecondary = Color(0xFF0B1120),
    secondaryContainer = AmberBgDark,
    onSecondaryContainer = AmberFgDark,
    tertiary = LightEmerald,
    onTertiary = Color(0xFF0B1120),
    tertiaryContainer = EmeraldBgDark,
    onTertiaryContainer = EmeraldFgDark,
    error = CrimsonFgDark,
    onError = Color(0xFF450A0A),
    errorContainer = CrimsonBgDark,
    onErrorContainer = CrimsonFgDark,
    background = CanvasDark,
    onBackground = InkPrimaryDark,
    surface = SurfaceCardDark,
    onSurface = InkPrimaryDark,
    surfaceVariant = SurfaceMutedDark,
    onSurfaceVariant = InkSecondaryDark,
    surfaceContainerLowest = CanvasDark,
    surfaceContainerLow = SurfaceCardDark,
    surfaceContainer = SurfaceCardDark,
    surfaceContainerHigh = SurfaceMutedDark,
    surfaceContainerHighest = Color(0xFF334155),
    outline = OutlineDark,
)

val StockSyncShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
)

@Composable
fun StockSyncTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColors else LightColors
    val semanticColors = if (darkTheme) DarkErpSemanticColors else LightErpSemanticColors

    CompositionLocalProvider(LocalErpSemanticColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = StockSyncTypography,
            shapes = StockSyncShapes,
            content = content,
        )
    }
}
