package com.example.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object ErpTokens {
    val CardRadius = 16.dp
    val ButtonRadius = 12.dp
    val ChipRadius = 8.dp
    val DialogRadius = 20.dp
    val BottomSheetTopRadius = 24.dp

    val CardShape = RoundedCornerShape(CardRadius)
    val ButtonShape = RoundedCornerShape(ButtonRadius)
    val ChipShape = RoundedCornerShape(ChipRadius)
    val DialogShape = RoundedCornerShape(DialogRadius)
    val BottomSheetShape = RoundedCornerShape(
        topStart = BottomSheetTopRadius,
        topEnd = BottomSheetTopRadius,
    )

    val ButtonHeight = 48.dp
    val IconStandard = 24.dp
    val IconInline = 20.dp
    val IconBottomNav = 28.dp
    val FabElevation = 6.dp
    val CardElevation = 2.dp
}

@Immutable
data class ErpLayoutMetrics(
    val isCompact: Boolean,
    val screenHorizontalPad: Dp,
    val screenTopPad: Dp,
    val cardPad: Dp,
    val sectionGap: Dp,
    val elementGap: Dp,
)

@Composable
fun rememberErpLayoutMetrics(): ErpLayoutMetrics {
    val isCompact = LocalDisplayDensity.current == DisplayDensity.COMPACT
    return if (isCompact) {
        ErpLayoutMetrics(
            isCompact = true,
            screenHorizontalPad = 12.dp,
            screenTopPad = 12.dp,
            cardPad = 12.dp,
            sectionGap = 16.dp,
            elementGap = 8.dp,
        )
    } else {
        ErpLayoutMetrics(
            isCompact = false,
            screenHorizontalPad = 20.dp,
            screenTopPad = 16.dp,
            cardPad = 16.dp,
            sectionGap = 24.dp,
            elementGap = 12.dp,
        )
    }
}

fun Modifier.erpSoftCardShadow(
    shape: Shape = ErpTokens.CardShape,
    elevation: Dp = ErpTokens.CardElevation,
): Modifier = shadow(
    elevation = elevation,
    shape = shape,
    ambientColor = Color.Black.copy(alpha = 0.06f),
    spotColor = Color.Black.copy(alpha = 0.08f),
)

@Composable
fun ErpCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = MaterialTheme.colorScheme.outline,
    shape: Shape = ErpTokens.CardShape,
    elevation: Dp = ErpTokens.CardElevation,
    contentPadding: PaddingValues? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val highContrast = LocalHighContrastMode.current
    val resolvedBorder = BorderStroke(
        width = if (highContrast) 1.5.dp else 1.dp,
        color = borderColor,
    )
    val layout = rememberErpLayoutMetrics()
    val resolvedPadding = contentPadding ?: PaddingValues(layout.cardPad)

    if (onClick != null) {
        Surface(
            onClick = onClick,
            color = containerColor,
            shape = shape,
            border = resolvedBorder,
            modifier = modifier.erpSoftCardShadow(shape = shape, elevation = elevation),
        ) {
            Column(
                modifier = Modifier.padding(resolvedPadding),
                content = content,
            )
        }
    } else {
        Surface(
            color = containerColor,
            shape = shape,
            border = resolvedBorder,
            modifier = modifier.erpSoftCardShadow(shape = shape, elevation = elevation),
        ) {
            Column(
                modifier = Modifier.padding(resolvedPadding),
                content = content,
            )
        }
    }
}

@Composable
fun ErpSectionHeader(
    title: String,
    subtitle: String? = null,
    trailingActionLabel: String? = null,
    onTrailingAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!trailingActionLabel.isNullOrBlank() && onTrailingAction != null) {
            TextButton(
                onClick = onTrailingAction,
                shape = ErpTokens.ButtonShape,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(
                    text = trailingActionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
fun ErpPrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    content: @Composable RowScope.() -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = ErpTokens.ButtonShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
        contentPadding = contentPadding,
        modifier = modifier.heightIn(min = ErpTokens.ButtonHeight),
        content = content,
    )
}

@Composable
fun ErpSecondaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    content: @Composable RowScope.() -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = ErpTokens.ButtonShape,
        border = BorderStroke(
            width = 1.dp,
            color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        ),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = MaterialTheme.colorScheme.primary,
        ),
        contentPadding = contentPadding,
        modifier = modifier.heightIn(min = ErpTokens.ButtonHeight),
        content = content,
    )
}

@Composable
fun ErpDangerButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    content: @Composable RowScope.() -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = ErpTokens.ButtonShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
        ),
        contentPadding = contentPadding,
        modifier = modifier.heightIn(min = ErpTokens.ButtonHeight),
        content = content,
    )
}
