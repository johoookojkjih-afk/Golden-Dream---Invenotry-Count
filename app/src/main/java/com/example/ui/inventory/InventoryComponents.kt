package com.example.ui.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AbcPriorityClass
import com.example.data.model.BatchExpiryStatus
import com.example.data.model.InventoryItem
import com.example.data.model.StockBatch
import com.example.ui.theme.DisplayDensity
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalDisplayDensity
import com.example.ui.theme.LocalErpSemanticColors
import com.example.ui.theme.tabularMono
import com.example.util.QuantityAndSortUtils.formatDisplayQty

@Composable
fun SyncStatusPill(
    status: SyncBannerStatus,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val containerColor = when (status) {
        SyncBannerStatus.Synced -> MaterialTheme.colorScheme.tertiaryContainer
        is SyncBannerStatus.Syncing -> MaterialTheme.colorScheme.secondaryContainer
        is SyncBannerStatus.OfflineQueued -> MaterialTheme.colorScheme.secondaryContainer
        SyncBannerStatus.OfflineCached -> MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = when (status) {
        SyncBannerStatus.Synced -> MaterialTheme.colorScheme.tertiary
        is SyncBannerStatus.Syncing -> MaterialTheme.colorScheme.secondary
        is SyncBannerStatus.OfflineQueued -> MaterialTheme.colorScheme.secondary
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
        shape = RoundedCornerShape(999.dp),
        modifier = modifier.testTag("sync_status_pill"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
            modifier = Modifier.padding(
                horizontal = if (compact) 8.dp else 10.dp,
                vertical = 6.dp,
            ),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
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
    val bgColor = when (status) {
        is SyncBannerStatus.OfflineQueued -> semantic.overageBg
        SyncBannerStatus.OfflineCached -> semantic.shortBg
        is SyncBannerStatus.Syncing -> semantic.infoBg
        SyncBannerStatus.Synced -> semantic.matchBg.copy(alpha = 0.78f)
    }
    val contentColor = when (status) {
        is SyncBannerStatus.OfflineQueued -> semantic.overageFg
        SyncBannerStatus.OfflineCached -> semantic.shortFg
        is SyncBannerStatus.Syncing -> semantic.infoFg
        SyncBannerStatus.Synced -> semantic.matchFg
    }
    val borderColor = contentColor.copy(alpha = 0.25f)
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
                .padding(horizontal = 14.dp, vertical = 6.dp),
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
                fontWeight = FontWeight.SemiBold,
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
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(0.5.dp, fg.copy(alpha = 0.35f)),
        modifier = modifier.testTag("abc_badge_${abcClass.code}"),
    ) {
        Text(
            text = text,
            style = if (compact) {
                MaterialTheme.typography.labelSmall.tabularMono().copy(fontSize = 9.sp, lineHeight = 11.sp)
            } else {
                MaterialTheme.typography.labelSmall.tabularMono()
            },
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1,
            modifier = Modifier.padding(
                horizontal = if (compact) 4.dp else 7.dp,
                vertical = if (compact) 1.5.dp else 3.dp,
            ),
        )
    }
}

@Composable
fun MetricsSummaryStrip(
    metrics: InventoryMetrics,
    modifier: Modifier = Modifier,
) {
    val isCompact = LocalDisplayDensity.current == DisplayDensity.COMPACT
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(if (isCompact) 8.dp else 10.dp),
    ) {
        MetricMiniCard(
            title = "ERP CLOSING",
            value = formatDisplayQty(metrics.totalInStockQty),
            subtitle = "${metrics.totalSkus} SKUs",
            accentColor = MaterialTheme.colorScheme.primary,
            isCompact = isCompact,
            modifier = Modifier.weight(1f),
        )
        MetricMiniCard(
            title = "COUNTED",
            value = "${metrics.countedSkus}/${metrics.totalSkus}",
            subtitle = "${metrics.varianceSkus} variance",
            accentColor = MaterialTheme.colorScheme.tertiary,
            isCompact = isCompact,
            modifier = Modifier.weight(1f),
        )
        MetricMiniCard(
            title = "ZERO STOCK",
            value = "${metrics.outOfStockCount}",
            subtitle = if (metrics.pendingSyncCount > 0) {
                "${metrics.pendingSyncCount} syncing"
            } else {
                "Empty ERP balance"
            },
            accentColor = if (metrics.outOfStockCount > 0) {
                MaterialTheme.colorScheme.secondary
            } else {
                MaterialTheme.colorScheme.tertiary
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
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(if (isCompact) 1.dp else 2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(accentColor),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.tabularMono().copy(
                    fontSize = if (isCompact) 14.sp else 16.sp,
                    lineHeight = if (isCompact) 18.sp else 20.sp,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 10.sp,
                    lineHeight = 12.5.sp,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun InventoryItemCard(
    item: InventoryItem,
    batches: List<StockBatch> = emptyList(),
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    onCountClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val stockBadgeColor = if (item.isOutOfStock) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.tertiaryContainer
    }
    val stockBadgeTextColor = if (item.isOutOfStock) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.tertiary
    }
    val stockLabel = if (item.isOutOfStock) "OUT" else "IN STOCK"

    val cardColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
    } else {
        MaterialTheme.colorScheme.surface
    }
    val borderStroke = if (isSelected) {
        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    }

    Surface(
        color = cardColor,
        shape = RoundedCornerShape(12.dp),
        border = borderStroke,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .testTag("inventory_item_${item.id}"),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                if (selectionMode) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = { onClick() },
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .testTag("select_item_checkbox_${item.id}"),
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(7.dp),
                        ) {
                            Text(
                                text = item.sku,
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                        Surface(
                            color = stockBadgeColor,
                            shape = RoundedCornerShape(6.dp),
                        ) {
                            Text(
                                text = stockLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = stockBadgeTextColor,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            )
                        }
                        if (item.hasPendingWrites) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(6.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Schedule,
                                        contentDescription = "Queued for cloud sync",
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(11.dp),
                                    )
                                    Spacer(modifier = Modifier.width(3.dp))
                                    Text(
                                        text = "QUEUED",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary,
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    val classificationText = buildString {
                        append(item.category)
                        if (item.subCategory.isNotBlank()) {
                            append(" › ")
                            append(item.subCategory)
                        }
                    }
                    Text(
                        text = classificationText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    if (item.specifications.isNotBlank()) {
                        Text(
                            text = item.specifications,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                // Read-only ERP Closing Balance Badge (synced from desktop Access database)
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = "ERP CLOSING",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = formatDisplayQty(item.inStockQty),
                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Text(
                            text = item.uom,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Warehouse, Packaging & Batch summary row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (item.warehouseName.isNotBlank() || item.location.isNotBlank()) {
                    ErpTagPill(
                        text = listOf(item.warehouseName, item.location).filter { it.isNotBlank() }.joinToString(" · "),
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                ErpTagPill(
                    text = "Qty/Pkg: ${formatDisplayQty(item.qtyOfPkg)} ${item.uom}",
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (item.locationCounts.isNotEmpty()) {
                    val locsSummary = item.locationCounts.joinToString(", ") {
                        "${it.locationName}:${formatDisplayQty(it.quantity)}"
                    }
                    ErpTagPill(
                        text = "${item.locationCounts.size} loc ($locsSummary)",
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        contentColor = MaterialTheme.colorScheme.primary,
                    )
                }
                if (batches.isNotEmpty()) {
                    val soonest = batches.first()
                    val (bg, fg) = when (soonest.expiryStatus) {
                        BatchExpiryStatus.EXPIRED -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.error
                        BatchExpiryStatus.EXPIRING_SOON -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.secondary
                        BatchExpiryStatus.VALID -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) to MaterialTheme.colorScheme.primary
                        BatchExpiryStatus.NO_EXPIRY -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    val dateLabel = if (soonest.expiryDate.isNotBlank()) {
                        "Exp ${soonest.expiryDate}"
                    } else if (soonest.receivedDate.isNotBlank()) {
                        "Rcvd ${soonest.receivedDate}"
                    } else {
                        "No Expiry"
                    }
                    ErpTagPill(
                        text = "${batches.size} lot(s) · $dateLabel",
                        containerColor = bg,
                        contentColor = fg,
                    )
                }
            }

            // Physical Count vs ERP Closing Balance strip
            val (varBg, varFg) = varianceColors(item.varianceStatus)
            Surface(
                color = varBg.copy(alpha = if (item.isCounted) 0.55f else 0.45f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Closing: ${formatDisplayQty(item.inStockQty)} ${item.uom}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Count: ${item.physicalCountQty?.let { "${formatDisplayQty(it)} ${item.uom}" } ?: "Uncounted"}",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (item.isCounted) varFg else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        VarianceStatusPill(
                            status = item.varianceStatus,
                            variance = item.countVariance,
                            uom = item.uom,
                        )
                        if (item.packageSummary.isNotBlank()) {
                            Text(
                                text = "Pkg: ${item.packageSummary}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                color = varFg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (!selectionMode) {
                        Spacer(modifier = Modifier.width(8.dp))
                        FilledTonalButton(
                            onClick = onCountClick,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("card_count_button_${item.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.FactCheck,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (item.isCounted) "Recount" else "Count")
                        }
                    }
                }
            }

            MiniReconciliationBar(item = item)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (item.countedByName.isNotBlank() && item.isCounted) {
                        "Counted by ${item.countedByName}"
                    } else {
                        "Updated by ${item.updatedByName.ifBlank { "Access Sync" }}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ErpTagPill(
    text: String,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(8.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
        )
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
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(10.dp)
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
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if ((actionLabel != null && onAction != null) ||
                (secondaryActionLabel != null && onSecondaryAction != null)
            ) {
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (secondaryActionLabel != null && onSecondaryAction != null) {
                        androidx.compose.material3.OutlinedButton(
                            onClick = onSecondaryAction,
                            shape = RoundedCornerShape(10.dp),
                            modifier = if (secondaryActionTestTag != null) {
                                Modifier.testTag(secondaryActionTestTag)
                            } else {
                                Modifier
                            },
                        ) {
                            Text(secondaryActionLabel)
                        }
                    }
                    if (actionLabel != null && onAction != null) {
                        androidx.compose.material3.Button(
                            onClick = onAction,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag(actionTestTag),
                        ) {
                            Text(actionLabel)
                        }
                    }
                }
            }
        }
    }
}
