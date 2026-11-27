package com.example.ui.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.CountHistory
import com.example.ui.theme.DisplayDensity
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalDisplayDensity
import com.example.util.QuantityAndSortUtils.formatQty
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun DashboardScreen(
    uiState: UiState<DashboardUiModel>,
    onOpenInventory: () -> Unit,
    onOpenStockCount: () -> Unit,
    onOpenStockCountFiltered: (QuickCountStatusFilter) -> Unit = { onOpenStockCount() },
    onOpenCountHistory: () -> Unit,
    onOpenAuditEntry: (CountHistory) -> Unit = { onOpenCountHistory() },
    onOpenWarehouses: () -> Unit,
    onSelectWarehouseInventory: (String) -> Unit = { onOpenInventory() },
    onSelectCategoryInventory: (String) -> Unit = { onOpenInventory() },
    onOpenBatches: () -> Unit,
    onOpenBatchesWithFilter: (BatchFilter) -> Unit = { onOpenBatches() },
    onExportCsv: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dateFormatter = remember { SimpleDateFormat("MMM d · HH:mm", Locale.getDefault()) }
    val isCompact = LocalDisplayDensity.current == DisplayDensity.COMPACT

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        when (uiState) {
            is UiState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }

            is UiState.Error -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = uiState.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            is UiState.Success -> {
                val model = uiState.data
                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 880.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = if (isCompact) 10.dp else 14.dp,
                        end = if (isCompact) 10.dp else 14.dp,
                        top = 6.dp,
                        bottom = 96.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(if (isCompact) 8.dp else 12.dp),
                ) {
                    // 1. Audit Completion Donut Ring Card
                    item(key = "dash_physical_count", contentType = "donut_card") {
                        AuditCompletionDonutCard(
                            model = model,
                            onOpenStockCount = { quickStatus ->
                                if (quickStatus == QuickCountStatusFilter.ALL) {
                                    onOpenStockCount()
                                } else {
                                    onOpenStockCountFiltered(quickStatus)
                                }
                            },
                            onExportCsv = onExportCsv,
                        )
                    }

                    // 2. Key Audit Metrics Strip
                    item(key = "dash_kpis", contentType = "kpi_row") {
                        val maskClosing = model.blindCountMode && model.uncountedSkus > 0
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(if (isCompact) 8.dp else 10.dp),
                        ) {
                            DashboardKpiCard(
                                title = "ERP CLOSING",
                                value = if (maskClosing) "Blind" else formatQty(model.totalInStockUnits),
                                subtitle = if (maskClosing) {
                                    "${model.totalSkus} SKUs · Hidden until counted"
                                } else {
                                    "${model.totalSkus} SKUs · ${model.warehouseCount} Depot(s)"
                                },
                                accent = MaterialTheme.colorScheme.primary,
                                compact = isCompact,
                                onClick = onOpenInventory,
                                modifier = Modifier.weight(1f),
                            )
                            DashboardKpiCard(
                                title = "AUDITS LOGGED",
                                value = model.totalAuditsRecorded.toString(),
                                subtitle = "Counted ${formatQty(model.totalCountedUnits)}u",
                                accent = MaterialTheme.colorScheme.tertiary,
                                compact = isCompact,
                                onClick = onOpenCountHistory,
                                modifier = Modifier.weight(1f),
                            )
                            DashboardKpiCard(
                                title = "EXPIRY WATCH",
                                value = "${model.expiredBatchesCount + model.expiringSoonBatchesCount}",
                                subtitle = "${model.outOfStockCount} out · ${model.lowStockCount} safety",
                                accent = if (model.expiredBatchesCount > 0 || model.outOfStockCount > 0) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.secondary
                                },
                                compact = isCompact,
                                onClick = onOpenBatches,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    // 3. Warehouse Stock Distribution Bar Chart
                    item(key = "dash_warehouses", contentType = "bar_chart_card") {
                        WarehouseDistributionBarCard(
                            warehouses = model.warehouseSummaries,
                            onOpenWarehouses = onOpenWarehouses,
                            onSelectWarehouse = { whId ->
                                if (whId.isNotBlank()) {
                                    onSelectWarehouseInventory(whId)
                                } else {
                                    onOpenWarehouses()
                                }
                            },
                        )
                    }

                    // 4. Category Stock & Variance Breakdown
                    item(key = "dash_categories", contentType = "bar_chart_card") {
                        CategoryBreakdownCard(
                            categories = model.categorySummaries,
                            onOpenInventory = onOpenInventory,
                            onSelectCategory = onSelectCategoryInventory,
                        )
                    }

                    // 5. Batch Expiry Health Timeline Bar & Urgent Batches
                    item(key = "dash_batches", contentType = "expiry_card") {
                        BatchExpiryHealthCard(
                            validCount = model.validBatchesCount,
                            expiringSoonCount = model.expiringSoonBatchesCount,
                            expiredCount = model.expiredBatchesCount,
                            noExpiryCount = model.noExpiryBatchesCount,
                            urgentBatches = model.urgentBatches,
                            onOpenBatchesWithFilter = onOpenBatchesWithFilter,
                        )
                    }

                    // 6. Recent Count History Snapshots
                    item(key = "dash_recent_history", contentType = "recent_history_card") {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.24f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dashboard_recent_history_card"),
                        ) {
                            Column(
                                modifier = Modifier.padding(if (isCompact) 10.dp else 14.dp),
                                verticalArrangement = Arrangement.spacedBy(if (isCompact) 6.dp else 8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.History,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Column {
                                            Text(
                                                text = "RECENT COUNT AUDITS (${model.totalAuditsRecorded})",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = "Immutable Access vs Physical snapshots",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    TextButton(
                                        onClick = onOpenCountHistory,
                                        modifier = Modifier.testTag("dash_view_history_btn"),
                                    ) {
                                        Text("View History")
                                    }
                                }

                                if (model.recentAudits.isEmpty()) {
                                    Text(
                                        text = "No stock count snapshots logged yet. Save a count in Stock Count to create an immutable audit entry.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else {
                                    model.recentAudits.forEachIndexed { idx, entry ->
                                        if (idx > 0) {
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
                                        }
                                        RecentAuditRow(
                                            entry = entry,
                                            timestampText = entry.countedAt?.toDate()?.let { dateFormatter.format(it) } ?: "Syncing…",
                                            onClick = { onOpenAuditEntry(entry) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardKpiCard(
    title: String,
    value: String,
    subtitle: String,
    accent: Color,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.24f)),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = if (compact) 9.dp else 12.dp,
                vertical = if (compact) 9.dp else 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(accent),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = value,
                style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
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

@Composable
private fun RecentAuditRow(
    entry: CountHistory,
    timestampText: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (entry.sku.isNotBlank()) {
                        Text(
                            text = entry.sku,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        text = entry.itemName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "$timestampText · Closing ${formatQty(entry.erpClosingBalance)} / Counted ${formatQty(entry.physicalCountQty)} ${entry.uom} · ${entry.countedByName.ifBlank { "Operator" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            VarianceStatusPill(
                status = entry.varianceStatus,
                variance = entry.variance,
                uom = entry.uom,
            )
        }
    }
}
