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
import androidx.compose.ui.unit.sp
import com.example.data.model.CountHistory
import com.example.ui.theme.DisplayDensity
import com.example.ui.theme.LocalDisplayDensity
import com.example.ui.theme.tabularMono
import com.example.util.QuantityAndSortUtils.formatDisplayQty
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
    onInspectItem: (String) -> Unit = {},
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
                        start = 8.dp,
                        end = 8.dp,
                        top = 8.dp,
                        bottom = 96.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // 1. Multi-Segment Donut Ring Card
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
                        )
                    }

                    // 2. Key Audit Metrics Strip
                    item(key = "dash_kpis", contentType = "kpi_row") {
                        val maskClosing = model.blindCountMode && model.uncountedSkus > 0
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            DashboardKpiCard(
                                title = "ERP CLOSING",
                                value = if (maskClosing) "Blind" else formatDisplayQty(model.totalInStockUnits),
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
                                subtitle = "Counted ${formatDisplayQty(model.totalCountedUnits)}",
                                accent = MaterialTheme.colorScheme.tertiary,
                                compact = isCompact,
                                onClick = onOpenCountHistory,
                                modifier = Modifier.weight(1f),
                            )
                            DashboardKpiCard(
                                title = "EXPIRY WATCH",
                                value = "${model.expiredBatchesCount + model.expiringSoonBatchesCount}",
                                subtitle = "${model.outOfStockCount} zero stock · ${model.expiredBatchesCount} expired",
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

                    // 2b. Inventory Accuracy (%) Gauge, Breakdown Bar & Warehouse Progress Bars
                    item(key = "dash_accuracy", contentType = "accuracy_card") {
                        InventoryAccuracyCard(
                            accuracy = model.inventoryAccuracy,
                            onSelectWarehouse = { whId ->
                                if (whId.isNotBlank()) {
                                    onSelectWarehouseInventory(whId)
                                } else {
                                    onOpenWarehouses()
                                }
                            },
                        )
                    }

                    // 3. Warehouse Stock Grouped Vertical Column Chart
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

                    // 4. 14-Day Smooth Area / Line Audit Trend Chart
                    item(key = "dash_daily_trend", contentType = "trend_chart_card") {
                        DailyAuditTrendChartCard(
                            trendPoints = model.dailyAuditTrend,
                            onOpenCountHistory = onOpenCountHistory,
                        )
                    }

                    // 5. Horizontal Diverging Variance Tornado Chart
                    item(key = "dash_variance_tornado", contentType = "tornado_chart_card") {
                        DivergingVarianceTornadoCard(
                            entries = model.topVarianceTornado,
                            onInspectItem = onInspectItem,
                        )
                    }

                    // 6. Category Stock & Variance Breakdown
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
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dashboard_recent_history_card"),
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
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
                                            modifier = Modifier.size(18.dp),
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
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(
                                            text = "No stock count snapshots logged yet. Save a count in Stock Count to create an immutable audit entry.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(10.dp),
                                        )
                                    }
                                } else {
                                    model.recentAudits.forEachIndexed { idx, entry ->
                                        if (idx > 0) {
                                            HorizontalDivider(
                                                thickness = 0.5.dp,
                                                color = MaterialTheme.colorScheme.outline,
                                            )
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
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(accent),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = if (compact) 14.sp else 16.sp,
                    lineHeight = if (compact) 18.sp else 20.sp,
                ).tabularMono(),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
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

@Composable
private fun RecentAuditRow(
    entry: CountHistory,
    timestampText: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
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
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp).tabularMono(),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        text = entry.itemName,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 11.5.sp,
                            lineHeight = 14.sp,
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "$timestampText · Closing ${formatDisplayQty(entry.erpClosingBalance)} / Counted ${formatDisplayQty(entry.physicalCountQty)} ${entry.uom} · ${entry.countedByName.ifBlank { "Operator" }}",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 10.sp,
                        lineHeight = 12.5.sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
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
