package com.example.ui.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AbcPriorityClass
import com.example.ui.theme.DisplayDensity
import com.example.ui.theme.ErpCard
import com.example.ui.theme.ErpPrimaryButton
import com.example.ui.theme.ErpSecondaryButton
import com.example.ui.theme.ErpTokens
import com.example.ui.theme.LocalDisplayDensity
import com.example.ui.theme.LocalErpSemanticColors
import com.example.ui.theme.rememberErpLayoutMetrics
import com.example.ui.theme.tabularMono
import com.example.util.FlashlightTorchController
import com.example.util.QuantityAndSortUtils.formatDisplayQty

@Composable
fun SyncStatusPill(
    status: SyncBannerStatus,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalErpSemanticColors.current
    val containerColor = when (status) {
        SyncBannerStatus.Synced -> semantic.matchBg
        is SyncBannerStatus.Syncing -> semantic.accentBg
        is SyncBannerStatus.OfflineQueued -> semantic.shortBg
        SyncBannerStatus.OfflineCached -> MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = when (status) {
        SyncBannerStatus.Synced -> semantic.success
        is SyncBannerStatus.Syncing -> semantic.accentFg
        is SyncBannerStatus.OfflineQueued -> semantic.shortFg
        SyncBannerStatus.OfflineCached -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val icon = when (status) {
        SyncBannerStatus.Synced -> Icons.Rounded.CloudDone
        is SyncBannerStatus.Syncing -> Icons.Rounded.CloudSync
        is SyncBannerStatus.OfflineQueued -> Icons.Rounded.CloudOff
        SyncBannerStatus.OfflineCached -> Icons.Rounded.CloudOff
    }
    val label = if (compact) {
        when (status) {
            SyncBannerStatus.Synced -> "Live"
            is SyncBannerStatus.Syncing -> "Sync (${status.pendingCount})"
            is SyncBannerStatus.OfflineQueued -> "Offline (${status.pendingCount})"
            SyncBannerStatus.OfflineCached -> "Cached"
        }
    } else {
        when (status) {
            SyncBannerStatus.Synced -> "Live Synced"
            is SyncBannerStatus.Syncing -> "Syncing (${status.pendingCount})"
            is SyncBannerStatus.OfflineQueued -> "Offline · ${status.pendingCount} queued"
            SyncBannerStatus.OfflineCached -> "Offline Cache"
        }
    }

    Surface(
        color = containerColor,
        shape = ErpTokens.ChipShape,
        border = BorderStroke(0.75.dp, contentColor.copy(alpha = 0.22f)),
        modifier = modifier.testTag("sync_status_pill"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
            modifier = Modifier.padding(
                horizontal = if (compact) 8.dp else 10.dp,
                vertical = 5.dp,
            ),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun GlobalOfflineSyncBanner(
    status: SyncBannerStatus,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalErpSemanticColors.current
    val layout = rememberErpLayoutMetrics()
    val bgColor = when (status) {
        is SyncBannerStatus.OfflineQueued -> semantic.overageBg
        SyncBannerStatus.OfflineCached -> semantic.shortBg
        is SyncBannerStatus.Syncing -> semantic.infoBg
        SyncBannerStatus.Synced -> semantic.matchBg.copy(alpha = 0.65f)
    }
    val contentColor = when (status) {
        is SyncBannerStatus.OfflineQueued -> semantic.danger
        SyncBannerStatus.OfflineCached -> semantic.shortFg
        is SyncBannerStatus.Syncing -> semantic.infoFg
        SyncBannerStatus.Synced -> semantic.success
    }
    val borderColor = contentColor.copy(alpha = 0.18f)
    val icon = when (status) {
        is SyncBannerStatus.OfflineQueued -> Icons.Rounded.CloudOff
        SyncBannerStatus.OfflineCached -> Icons.Rounded.CloudOff
        is SyncBannerStatus.Syncing -> Icons.Rounded.CloudSync
        SyncBannerStatus.Synced -> Icons.Rounded.CloudDone
    }
    val message = when (status) {
        is SyncBannerStatus.OfflineQueued ->
            "Offline Mode — Counts saved locally on phone (${status.pendingCount} waiting to upload)"
        SyncBannerStatus.OfflineCached ->
            "Offline Mode — Counts saved locally on phone (0 waiting to upload)"
        is SyncBannerStatus.Syncing ->
            "Syncing ${status.pendingCount} pending counts to cloud..."
        SyncBannerStatus.Synced ->
            "All counts synced"
    }

    Surface(
        color = bgColor,
        border = BorderStroke(0.5.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .testTag("global_offline_sync_banner"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = layout.screenHorizontalPad, vertical = 6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = message,
                tint = contentColor,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
fun AbcPriorityBadge(
    abcClass: AbcPriorityClass,
    compact: Boolean = false,
    showFullLabel: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalErpSemanticColors.current
    val (bg, fg) = when (abcClass) {
        AbcPriorityClass.A -> semantic.overageBg to semantic.overageFg
        AbcPriorityClass.B -> semantic.infoBg to semantic.infoFg
        AbcPriorityClass.C -> semantic.matchBg to semantic.matchFg
    }
    val text = when {
        showFullLabel -> "Class ${abcClass.code} · ${abcClass.cadenceLabel}"
        else -> abcClass.code
    }
    Surface(
        color = bg,
        shape = ErpTokens.ChipShape,
        border = BorderStroke(0.5.dp, fg.copy(alpha = 0.28f)),
        modifier = modifier.testTag("abc_badge_${abcClass.code}"),
    ) {
        Text(
            text = text,
            style = if (compact) {
                MaterialTheme.typography.labelSmall.tabularMono().copy(fontSize = 9.sp, lineHeight = 11.sp)
            } else {
                MaterialTheme.typography.labelMedium.tabularMono()
            },
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1,
            modifier = Modifier.padding(
                horizontal = if (compact) 5.dp else 8.dp,
                vertical = if (compact) 2.dp else 4.dp,
            ),
        )
    }
}

@Composable
fun MetricsSummaryStrip(
    metrics: InventoryMetrics,
    blindCountMode: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val isCompact = LocalDisplayDensity.current == DisplayDensity.COMPACT
    val semantic = LocalErpSemanticColors.current
    val maskBlindTotals = blindCountMode && metrics.countedSkus < metrics.totalSkus
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(if (isCompact) 8.dp else 12.dp),
    ) {
        MetricMiniCard(
            title = "ERP CLOSING",
            value = if (maskBlindTotals) "Blind" else formatDisplayQty(metrics.totalInStockQty),
            subtitle = if (maskBlindTotals) "${metrics.totalSkus} SKUs · Hidden" else "${metrics.totalSkus} SKUs",
            accentColor = MaterialTheme.colorScheme.primary,
            isCompact = isCompact,
            modifier = Modifier.weight(1f),
        )
        MetricMiniCard(
            title = "COUNTED",
            value = "${metrics.countedSkus}/${metrics.totalSkus}",
            subtitle = if (maskBlindTotals) "Blind mode" else "${metrics.varianceSkus} variance",
            accentColor = semantic.success,
            isCompact = isCompact,
            modifier = Modifier.weight(1f),
        )
        MetricMiniCard(
            title = "ZERO STOCK",
            value = if (maskBlindTotals) "Blind" else "${metrics.outOfStockCount}",
            subtitle = if (metrics.pendingSyncCount > 0) {
                "${metrics.pendingSyncCount} syncing"
            } else if (maskBlindTotals) {
                "Hidden in blind mode"
            } else {
                "Empty ERP balance"
            },
            accentColor = if (maskBlindTotals) {
                semantic.infoFg
            } else if (metrics.outOfStockCount > 0) {
                semantic.warning
            } else {
                semantic.success
            },
            isCompact = isCompact,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun MetricMiniCard(
    title: String,
    value: String,
    subtitle: String,
    accentColor: Color,
    isCompact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    ErpCard(
        contentPadding = PaddingValues(if (isCompact) 10.dp else 14.dp),
        modifier = modifier,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(if (isCompact) 2.dp else 4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(accentColor),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.tabularMono().copy(
                    fontSize = if (isCompact) 15.sp else 18.sp,
                    lineHeight = if (isCompact) 19.sp else 22.sp,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun ErpEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    actionTestTag: String = "empty_state_action_button",
    secondaryActionTestTag: String? = null,
    modifier: Modifier = Modifier,
) {
    ErpCard(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 28.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = ErpTokens.CardShape,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(14.dp)
                        .size(28.dp),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if ((actionLabel != null && onAction != null) ||
                (secondaryActionLabel != null && onSecondaryAction != null)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 6.dp),
                ) {
                    if (secondaryActionLabel != null && onSecondaryAction != null) {
                        ErpSecondaryButton(
                            onClick = onSecondaryAction,
                            modifier = if (secondaryActionTestTag != null) {
                                Modifier.testTag(secondaryActionTestTag)
                            } else {
                                Modifier
                            },
                        ) {
                            Text(secondaryActionLabel, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    if (actionLabel != null && onAction != null) {
                        ErpPrimaryButton(
                            onClick = onAction,
                            modifier = Modifier.testTag(actionTestTag),
                        ) {
                            Text(actionLabel, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FlashlightTorchIconButton(
    modifier: Modifier = Modifier,
    showLabel: Boolean = false,
    testTag: String = "torch_toggle_button",
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val hasFlash = remember(context) { FlashlightTorchController.hasFlash(context) }
    if (!hasFlash) return

    var torchEnabled by remember { mutableStateOf(false) }

    DisposableEffect(context) {
        onDispose {
            if (torchEnabled) {
                FlashlightTorchController.setTorchEnabled(context, false)
            }
        }
    }

    val semantic = LocalErpSemanticColors.current
    val bgColor = if (torchEnabled) semantic.shortBg else MaterialTheme.colorScheme.surface
    val fgColor = if (torchEnabled) semantic.shortFg else MaterialTheme.colorScheme.onSurface
    val borderColor = if (torchEnabled) semantic.warning else MaterialTheme.colorScheme.outline
    val label = if (torchEnabled) "Torch On" else "Torch Off"

    Surface(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            val next = !torchEnabled
            torchEnabled = if (FlashlightTorchController.setTorchEnabled(context, next)) {
                next
            } else {
                false
            }
        },
        color = bgColor,
        shape = ErpTokens.ChipShape,
        border = BorderStroke(if (torchEnabled) 1.5.dp else 1.dp, borderColor),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .testTag(testTag),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(
                horizontal = if (showLabel) 10.dp else 8.dp,
                vertical = 6.dp,
            ),
        ) {
            Icon(
                imageVector = if (torchEnabled) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                contentDescription = if (torchEnabled) "Turn off drum label flashlight" else "Turn on drum label flashlight",
                tint = fgColor,
                modifier = Modifier.size(18.dp),
            )
            if (showLabel) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = fgColor,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun AuxiliarySyncErrorBanner(
    warehousesError: String? = null,
    batchesError: String? = null,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val whMsg = warehousesError?.trim()?.takeIf { it.isNotEmpty() }
    val batchMsg = batchesError?.trim()?.takeIf { it.isNotEmpty() }
    if (whMsg == null && batchMsg == null) return

    val title = when {
        whMsg != null && batchMsg != null -> "Warehouses & Expiry Batches Unavailable"
        whMsg != null -> "Warehouses Failed to Load"
        else -> "Batches & Expiry Lots Failed to Load"
    }
    val detail = buildList {
        if (whMsg != null) add("Warehouses: $whMsg")
        if (batchMsg != null) add("Batches: $batchMsg")
    }.joinToString(" · ")

    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = ErpTokens.CardShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("auxiliary_sync_error_banner"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(20.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(
                onClick = onRetry,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("auxiliary_sync_error_retry_button"),
            ) {
                Text(
                    text = "Retry",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
fun SyncErrorStateCard(
    title: String,
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ErpCard(
        containerColor = MaterialTheme.colorScheme.errorContainer,
        borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.45f),
        contentPadding = PaddingValues(20.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("screen_error_state_card"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(30.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onErrorContainer,
                textAlign = TextAlign.Center,
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                textAlign = TextAlign.Center,
            )
            ErpPrimaryButton(
                onClick = onRetry,
                modifier = Modifier.testTag("screen_error_retry_button"),
            ) {
                Text("Retry")
            }
        }
    }
}

