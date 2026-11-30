package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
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

val LocalErpSemanticColors = staticCompositionLocalOf { LightErpSemanticColors }

private val LightColors = lightColorScheme(
    primary = DeepSlateNavy,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF1F5F9),
    onPrimaryContainer = InkPrimaryLight,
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
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFF8FAFC),
    surfaceContainerHighest = Color(0xFFF1F5F9),
    outline = OutlineLight,
)

val StockSyncShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
)

@Composable
fun StockSyncTheme(
    @Suppress("UNUSED_PARAMETER") darkTheme: Boolean = false,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalErpSemanticColors provides LightErpSemanticColors) {
        MaterialTheme(
            colorScheme = LightColors,
            typography = StockSyncTypography,
            shapes = StockSyncShapes,
            content = content,
        )
    }
}
