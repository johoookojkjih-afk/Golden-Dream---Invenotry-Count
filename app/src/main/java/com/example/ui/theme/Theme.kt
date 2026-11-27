package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColors = lightColorScheme(
    primary = DeepSlateNavy,
    onPrimary = Color.White,
    primaryContainer = SlateMist,
    onPrimaryContainer = DeepSlateNavy,
    secondary = SignalOrange,
    onSecondary = Color.White,
    secondaryContainer = WarmAmberSoft,
    onSecondaryContainer = SignalOrange,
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
    surfaceContainerLow = Color(0xFFFAFBFD),
    surfaceContainer = SurfaceCardLight,
    surfaceContainerHigh = Color(0xFFF3F6FA),
    surfaceContainerHighest = SurfaceMutedLight,
    outline = OutlineLight,
)

val StockSyncShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

@Composable
fun StockSyncTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = LightColors,
        typography = StockSyncTypography,
        shapes = StockSyncShapes,
        content = content,
    )
}
