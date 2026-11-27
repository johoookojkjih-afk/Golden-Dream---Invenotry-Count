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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AbcPriorityClass
import com.example.data.model.BatchExpiryStatus
import com.example.data.model.CountVarianceStatus
import com.example.data.model.InventoryItem
import com.example.data.model.StockBatch
import com.example.ui.theme.AmberShortage
import com.example.ui.theme.AmberShortageSoft
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CrimsonSoft
import com.example.ui.theme.DisplayDensity
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.EmeraldSync
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalDisplayDensity
import com.example.ui.theme.SlateCobalt
import com.example.ui.theme.SlateMist
import com.example.util.QuantityAndSortUtils.formatQty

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
    val bgColor = when (status) {
        is SyncBannerStatus.OfflineQueued -> CrimsonSoft
        SyncBannerStatus.OfflineCached -> AmberShortageSoft
        is SyncBannerStatus.Syncing -> SlateMist
        SyncBannerStatus.Synced -> EmeraldSoft.copy(alpha = 0.72f)
    }
    val contentColor = when (status) {
        is SyncBannerStatus.OfflineQueued -> CrimsonAlert
        SyncBannerStatus.OfflineCached -> AmberShortage
        is SyncBannerStatus.Syncing -> SlateCobalt
        SyncBannerStatus.Synced -> EmeraldSync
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
    val (bg, fg) = when (abcClass) {
        AbcPriorityClass.A -> CrimsonSoft to CrimsonAlert
        AbcPriorityClass.B -> SlateMist to SlateCobalt
        AbcPriorityClass.C -> EmeraldSoft to EmeraldSync
    }
    val text = when {
        showFullLabel -> "Class ${abcClass.code} · ${abcClass.cadenceLabel}"
        else -> abcClass.code
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(if (compact) 4.dp else 6.dp),
        border = BorderStroke(0.5.dp, fg.copy(alpha = 0.35f)),
        modifier = modifier.testTag("abc_badge_${abcClass.code}"),
    ) {
        Text(
            text = text,
            style = if (compact) {
                MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, lineHeight = 11.sp)
            } else {
                MaterialTheme.typography.labelSmall
            },
            fontFamily = JetBrainsMonoFontFamily,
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
            title = "IN STOCK",
            value = formatQty(metrics.totalInStockQty),
            subtitle = "${metrics.totalSkus} SKUs",
            accentColor = MaterialTheme.colorScheme.primary,
            isCompact = isCompact,
            modifier = Modifier.weight(1f),
        )
        MetricMiniCard(
            title = "AVAILABLE",
            value = formatQty(metrics.totalAvailableQty),
            subtitle = "+${formatQty(metrics.incomingQty)} incoming",
            accentColor = MaterialTheme.colorScheme.tertiary,
            isCompact = isCompact,
            modifier = Modifier.weight(1f),
        )
        MetricMiniCard(
            title = "ALERTS",
            value = "${metrics.lowStockCount + metrics.outOfStockCount}",
            subtitle = if (metrics.pendingSyncCount > 0) {
                "${metrics.pendingSyncCount} syncing"
            } else {
                "${metrics.outOfStockCount} out of stock"
            },
            accentColor = if (metrics.lowStockCount + metrics.outOfStockCount > 0) {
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
        shape = RoundedCornerShape(if (isCompact) 14.dp else 16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.24f)),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = if (isCompact) 10.dp else 12.dp,
                vertical = if (isCompact) 8.dp else 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(if (isCompact) 1.dp else 2.dp),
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
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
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
    val stockBadgeColor = when {
        item.isOutOfStock -> MaterialTheme.colorScheme.errorContainer
        item.isLowStock -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.tertiaryContainer
    }
    val stockBadgeTextColor = when {
        item.isOutOfStock -> MaterialTheme.colorScheme.error
        item.isLowStock -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.tertiary
    }
    val stockLabel = when {
        item.isOutOfStock -> "OUT"
        item.isLowStock -> "SAFETY LOW"
        else -> "IN STOCK"
    }

    val cardColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
    } else {
        MaterialTheme.colorScheme.surface
    }
    val borderStroke = if (isSelected) {
        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.26f))
    }

    val isCompact = LocalDisplayDensity.current == DisplayDensity.COMPACT

    Surface(
        color = cardColor,
        shape = RoundedCornerShape(18.dp),
        border = borderStroke,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .testTag("inventory_item_${item.id}"),
    ) {
        Column(
            modifier = Modifier.padding(if (isCompact) 12.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(if (isCompact) 8.dp else 10.dp),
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
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = "ERP CLOSING",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = formatQty(item.inStockQty),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = item.uom,
                            style = MaterialTheme.typography.labelSmall,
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
                    text = "Qty/Pkg: ${formatQty(item.qtyOfPkg)} ${item.uom}",
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ErpTagPill(
                    text = "Avail: ${formatQty(item.availableQty)}",
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                    contentColor = MaterialTheme.colorScheme.tertiary,
                )
                if (item.locationCounts.isNotEmpty()) {
                    val locsSummary = item.locationCounts.joinToString(", ") {
                        "${it.locationName}:${formatQty(it.quantity)}"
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
                if (item.orderedQty > 0.0) {
                    ErpTagPill(text = "Ordered: ${formatQty(item.orderedQty)}")
                }
                if (item.inTransitQty > 0.0) {
                    ErpTagPill(text = "Transit: ${formatQty(item.inTransitQty)}")
                }
                if (item.committedQty > 0.0) {
                    ErpTagPill(text = "Committed: ${formatQty(item.committedQty)}")
                }
                if (item.allocatedQty > 0.0) {
                    ErpTagPill(text = "Allocated: ${formatQty(item.allocatedQty)}")
                }
                if (item.onHoldQty > 0.0) {
                    ErpTagPill(
                        text = "Hold: ${formatQty(item.onHoldQty)}",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.secondary,
                    )
                }
                if (item.backOrderQty > 0.0) {
                    ErpTagPill(
                        text = "BackOrd: ${formatQty(item.backOrderQty)}",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.secondary,
                    )
                }
                if (item.damagedQty > 0.0 || item.blockedQty > 0.0) {
                    ErpTagPill(
                        text = "Dmg/Blk: ${formatQty(item.damagedQty + item.blockedQty)}",
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.error,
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
                                text = "Closing: ${formatQty(item.inStockQty)} ${item.uom}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Count: ${item.physicalCountQty?.let { "${formatQty(it)} ${item.uom}" } ?: "Uncounted"}",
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
                Text(
                    text = "Safety: ${formatQty(item.safetyStockQty)} ${item.uom} · Lead: ${item.leadTimeDays}d",
                    style = MaterialTheme.typography.labelSmall,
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
        shape = RoundedCornerShape(7.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
        )
    }
}
