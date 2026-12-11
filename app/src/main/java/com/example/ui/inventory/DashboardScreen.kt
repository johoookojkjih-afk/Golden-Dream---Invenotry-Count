package com.example.ui.inventory

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WarningAmber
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AbcPriorityClass
import com.example.data.model.BatchExpiryStatus
import com.example.data.model.CountHistory
import com.example.ui.theme.BrandAccent
import com.example.ui.theme.BrandDanger
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.BrandPrimaryLight
import com.example.ui.theme.BrandSuccess
import com.example.ui.theme.BrandWarning
import com.example.ui.theme.DisplayDensity
import com.example.ui.theme.ErpCard
import com.example.ui.theme.ErpPrimaryButton
import com.example.ui.theme.ErpSecondaryButton
import com.example.ui.theme.ErpSectionHeader
import com.example.ui.theme.ErpTokens
import com.example.ui.theme.LocalDisplayDensity
import com.example.ui.theme.LocalErpSemanticColors
import com.example.ui.theme.LocalHighContrastMode
import com.example.ui.theme.rememberErpLayoutMetrics
import com.example.ui.theme.tabularMono
import com.example.util.DashboardAnalyticsUtils
import com.example.util.QuantityAndSortUtils.formatDisplayQty
import com.example.util.QuantityAndSortUtils.formatSignedDisplayQty
import com.example.util.QuantityAndSortUtils.isZeroQty
import com.example.util.ReorderAndExpiryAlertsSummary
import com.example.util.TeamPerformanceRow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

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
    onSelectAbcClassInventory: (AbcPriorityClass) -> Unit = { onOpenInventory() },
    onSelectLocationInventory: (String) -> Unit = { onOpenInventory() },
    onOpenBatches: () -> Unit,
    onOpenBatchesWithFilter: (BatchFilter) -> Unit = { onOpenBatches() },
    onInspectItem: (String) -> Unit = {},
    onShareReorderToTeamChat: (ReorderAndExpiryAlertsSummary) -> Unit = {},
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val dateFormatter = remember { SimpleDateFormat("MMM d · HH:mm", Locale.getDefault()) }
    val isCompact = LocalDisplayDensity.current == DisplayDensity.COMPACT
    val layout = rememberErpLayoutMetrics()

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        when (uiState) {
            is UiState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }

            is UiState.Error -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = layout.screenHorizontalPad, vertical = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ErpCard {
                        Text(
                            text = uiState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            is UiState.Success -> {
                val model = uiState.data
                ErpPullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = onRefresh,
                ) {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val isWideTwoCol = maxWidth >= 680.dp

                        LazyColumn(
                            modifier = Modifier
                                .widthIn(max = 1120.dp)
                                .align(Alignment.TopCenter)
                                .fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = layout.screenHorizontalPad,
                                end = layout.screenHorizontalPad,
                                top = layout.screenTopPad,
                                bottom = 96.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(layout.elementGap),
                        ) {
                            if (model.warehousesError != null || model.batchesError != null) {
                                item(key = "dash_sync_error_banner", contentType = "sync_error_banner") {
                                    AuxiliarySyncErrorBanner(
                                        warehousesError = model.warehousesError,
                                        batchesError = model.batchesError,
                                        onRetry = onRefresh,
                                    )
                                }
                            }

                            item(key = "dash_section_overview") {
                                ErpSectionHeader(
                                    title = "Executive Overview",
                                    subtitle = "Live stocktake progress & warehouse health",
                                    trailingActionLabel = "Stock Count",
                                    onTrailingAction = onOpenStockCount,
                                )
                            }

                            // 1. Executive Command Hero Card
                            item(key = "dash_hero", contentType = "hero_card") {
                                DashboardExecutiveHeroCard(
                                    model = model,
                                    onOpenInventory = onOpenInventory,
                                )
                            }

                            // 2. 4-Card KPI Strip (2x2 on phones, 4-across on wide screens)
                            item(key = "dash_kpis", contentType = "kpi_row") {
                                DashboardKpiMatrix(
                                    model = model,
                                    isWide = isWideTwoCol,
                                    isCompact = isCompact,
                                    elementGap = layout.elementGap,
                                    onOpenInventory = onOpenInventory,
                                    onOpenStockCountFiltered = onOpenStockCountFiltered,
                                    onOpenCountHistory = onOpenCountHistory,
                                    onOpenBatches = onOpenBatches,
                                )
                            }

                            item(key = "dash_section_alerts") {
                                ErpSectionHeader(
                                    title = "Alerts & Team Progress",
                                    subtitle = "Reorder thresholds, expiry watch & operator activity",
                                    modifier = Modifier.padding(top = layout.sectionGap - layout.elementGap),
                                )
                            }

                            // 2b. Reorder & Expiry Alerts Summary Card + Share List
                            item(key = "dash_reorder_expiry_alerts", contentType = "reorder_expiry_alerts_card") {
                                ReorderAndExpiryAlertsCard(
                                    summary = model.reorderAndExpiryAlerts,
                                    maskUncountedErp = model.blindCountMode && !model.isSupervisorOrOwner && model.uncountedSkus > 0,
                                    onInspectItem = onInspectItem,
                                    onOpenBatchesWithFilter = onOpenBatchesWithFilter,
                                    onShareToTeamChat = { onShareReorderToTeamChat(model.reorderAndExpiryAlerts) },
                                )
                            }

                            // 2c. Supervisor-Only Team Performance Progress Table
                            if (model.isSupervisorOrOwner) {
                                item(key = "dash_team_performance", contentType = "team_performance_card") {
                                    DashboardTeamPerformanceCard(
                                        rows = model.teamPerformanceRows,
                                        sessionTitle = model.activeSessionTitle,
                                        dateFormatter = dateFormatter,
                                    )
                                }
                            }

                            item(key = "dash_section_accuracy") {
                                ErpSectionHeader(
                                    title = "Accuracy & Cycle Progress",
                                    subtitle = "Audit completion, match rate & ABC tier tracking",
                                    modifier = Modifier.padding(top = layout.sectionGap - layout.elementGap),
                                )
                            }

                            // 3. Audit Donut + Inventory Accuracy Speedometer Gauge
                            if (isWideTwoCol) {
                                item(key = "dash_pair_progress_accuracy", contentType = "two_col_pair") {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(layout.elementGap),
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        AuditCompletionDonutCard(
                                            model = model,
                                            onOpenStockCount = { quickStatus ->
                                                if (quickStatus == QuickCountStatusFilter.ALL) {
                                                    onOpenStockCount()
                                                } else {
                                                    onOpenStockCountFiltered(quickStatus)
                                                }
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                        InventoryAccuracyCard(
                                            accuracy = model.inventoryAccuracy,
                                            onSelectWarehouse = { whId ->
                                                if (whId.isNotBlank()) {
                                                    onSelectWarehouseInventory(whId)
                                                } else {
                                                    onOpenWarehouses()
                                                }
                                            },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            } else {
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
                            }

                            // 4. ABC Cycle Count Concentric Rings + Top Storage Bins Lollipop Chart
                            if (isWideTwoCol) {
                                item(key = "dash_pair_abc_locations", contentType = "two_col_pair") {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(layout.elementGap),
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        AbcCycleRingsCard(
                                            abcSummaries = model.abcClassSummaries,
                                            onSelectAbcClass = onSelectAbcClassInventory,
                                            modifier = Modifier.weight(1f),
                                        )
                                        LocationLollipopChartCard(
                                            locations = model.topLocations,
                                            onSelectLocation = onSelectLocationInventory,
                                            onOpenInventory = onOpenInventory,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            } else {
                                item(key = "dash_abc_rings", contentType = "abc_rings_card") {
                                    AbcCycleRingsCard(
                                        abcSummaries = model.abcClassSummaries,
                                        onSelectAbcClass = onSelectAbcClassInventory,
                                    )
                                }
                                item(key = "dash_locations", contentType = "location_lollipop_card") {
                                    LocationLollipopChartCard(
                                        locations = model.topLocations,
                                        onSelectLocation = onSelectLocationInventory,
                                        onOpenInventory = onOpenInventory,
                                    )
                                }
                            }

                            item(key = "dash_section_trends") {
                                ErpSectionHeader(
                                    title = "Trends & Warehouse Breakdown",
                                    subtitle = "14-day audit velocity & depot variance analysis",
                                    modifier = Modifier.padding(top = layout.sectionGap - layout.elementGap),
                                )
                            }

                            // 5. 14-Day Smooth Area & Dual-Line Audit Trend Chart
                            item(key = "dash_daily_trend", contentType = "trend_chart_card") {
                                DailyAuditTrendChartCard(
                                    trendPoints = model.dailyAuditTrend,
                                    onOpenCountHistory = onOpenCountHistory,
                                )
                            }

                            // 6. Grouped Warehouse Column Chart + Horizontal Diverging Variance Tornado Chart
                            if (isWideTwoCol) {
                                item(key = "dash_pair_wh_tornado", contentType = "two_col_pair") {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(layout.elementGap),
                                        verticalAlignment = Alignment.Top,
                                    ) {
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
                                            modifier = Modifier.weight(1f),
                                        )
                                        DivergingVarianceTornadoCard(
                                            entries = model.topVarianceTornado,
                                            onInspectItem = onInspectItem,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            } else {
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
                                item(key = "dash_variance_tornado", contentType = "tornado_chart_card") {
                                    DivergingVarianceTornadoCard(
                                        entries = model.topVarianceTornado,
                                        onInspectItem = onInspectItem,
                                    )
                                }
                            }

                            // 7. Category Volume Matrix + Team Audit Velocity Leaderboard
                            if (isWideTwoCol) {
                                item(key = "dash_pair_cat_operators", contentType = "two_col_pair") {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(layout.elementGap),
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        CategoryBreakdownCard(
                                            categories = model.categorySummaries,
                                            onOpenInventory = onOpenInventory,
                                            onSelectCategory = onSelectCategoryInventory,
                                            modifier = Modifier.weight(1f),
                                        )
                                        OperatorLeaderboardCard(
                                            operators = model.operatorSummaries,
                                            onOpenCountHistory = onOpenCountHistory,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            } else {
                                item(key = "dash_categories", contentType = "bar_chart_card") {
                                    CategoryBreakdownCard(
                                        categories = model.categorySummaries,
                                        onOpenInventory = onOpenInventory,
                                        onSelectCategory = onSelectCategoryInventory,
                                    )
                                }
                                item(key = "dash_operators", contentType = "operator_leaderboard_card") {
                                    OperatorLeaderboardCard(
                                        operators = model.operatorSummaries,
                                        onOpenCountHistory = onOpenCountHistory,
                                    )
                                }
                            }

                            item(key = "dash_section_lots_history") {
                                ErpSectionHeader(
                                    title = "Batch Expiry & Recent Audits",
                                    subtitle = "Shelf-life health & latest immutable count logs",
                                    modifier = Modifier.padding(top = layout.sectionGap - layout.elementGap),
                                )
                            }

                            // 8. Batch Expiry Health Timeline Bar & Urgent Batches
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

                            // 9. Recent Count History Snapshots
                            item(key = "dash_recent_history", contentType = "recent_history_card") {
                                ErpCard(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("dashboard_recent_history_card"),
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                Surface(
                                                    color = BrandPrimaryLight,
                                                    shape = ErpTokens.ChipShape,
                                                    border = BorderStroke(1.dp, BrandPrimary.copy(alpha = 0.2f)),
                                                    modifier = Modifier.size(34.dp),
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.History,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(ErpTokens.IconInline),
                                                        )
                                                    }
                                                }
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
                                                        text = "Immutable ERP vs Physical snapshots",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                            TextButton(
                                                onClick = onOpenCountHistory,
                                                shape = ErpTokens.ButtonShape,
                                                modifier = Modifier.testTag("dash_view_history_btn"),
                                            ) {
                                                Text("View History")
                                            }
                                        }

                                        if (model.recentAudits.isEmpty()) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.background,
                                                shape = ErpTokens.ButtonShape,
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Text(
                                                    text = "No stock count snapshots logged yet. Save a count in Stock Count to create an immutable audit entry.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(12.dp),
                                                )
                                            }
                                        } else {
                                            model.recentAudits.forEachIndexed { idx, entry ->
                                                if (idx > 0) {
                                                    HorizontalDivider(
                                                        thickness = 1.dp,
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
    }
}

@Composable
private fun DashboardKpiMatrix(
    model: DashboardUiModel,
    isWide: Boolean,
    isCompact: Boolean,
    elementGap: androidx.compose.ui.unit.Dp,
    onOpenInventory: () -> Unit,
    onOpenStockCountFiltered: (QuickCountStatusFilter) -> Unit,
    onOpenCountHistory: () -> Unit,
    onOpenBatches: () -> Unit,
) {
    val semantic = LocalErpSemanticColors.current
    val maskClosing = model.blindCountMode && model.uncountedSkus > 0
    val matchPct = if (model.countedSkus > 0) {
        ((model.matchedSkus * 100.0) / model.countedSkus.toDouble()).roundToInt()
    } else {
        0
    }
    val riskCount = model.expiredBatchesCount + model.expiringSoonBatchesCount + model.outOfStockCount

    val kpi1: @Composable (Modifier) -> Unit = { mod ->
        DashboardKpiCard(
            title = "ERP CLOSING",
            value = if (maskClosing) "Blind" else formatDisplayQty(model.totalInStockUnits),
            subtitle = when {
                maskClosing -> "${model.totalSkus} SKUs · Blind protected"
                model.warehousesError != null -> "${model.totalSkus} SKUs · Depot sync error"
                else -> "${model.totalSkus} SKUs · ${model.warehouseCount} Depot(s)"
            },
            badgeText = "${model.totalSkus} SKUs",
            accent = semantic.primary,
            tintBg = semantic.primaryLight,
            icon = Icons.Rounded.Inventory2,
            compact = isCompact,
            onClick = onOpenInventory,
            modifier = mod,
        )
    }
    val kpi2: @Composable (Modifier) -> Unit = { mod ->
        DashboardKpiCard(
            title = "PHYSICAL COUNTED",
            value = formatDisplayQty(model.totalCountedUnits),
            subtitle = if (maskClosing) {
                "${model.countedSkus} verified"
            } else if (model.countedSkus > 0) {
                val deltaText = if (isZeroQty(model.netCountVariance)) "Balanced" else formatSignedDisplayQty(model.netCountVariance)
                "Match $matchPct% · Net $deltaText"
            } else {
                "No physical counts yet"
            },
            badgeText = "$matchPct% MATCH",
            accent = semantic.success,
            tintBg = semantic.kpiSuccessBg,
            icon = Icons.Rounded.FactCheck,
            compact = isCompact,
            onClick = { onOpenStockCountFiltered(QuickCountStatusFilter.MATCHED) },
            modifier = mod,
        )
    }
    val kpi3: @Composable (Modifier) -> Unit = { mod ->
        DashboardKpiCard(
            title = "AUDITS LOGGED",
            value = model.totalAuditsRecorded.toString(),
            subtitle = "${model.countedSkus}/${model.totalSkus} SKUs · ${model.uncountedSkus} pending",
            badgeText = "${model.operatorSummaries.size} STAFF",
            accent = semantic.accent,
            tintBg = semantic.kpiInfoBg,
            icon = Icons.Rounded.History,
            compact = isCompact,
            onClick = onOpenCountHistory,
            modifier = mod,
        )
    }
    val kpi4: @Composable (Modifier) -> Unit = { mod ->
        val batchesFailed = model.batchesError != null
        val hasAlert = batchesFailed || model.expiredBatchesCount > 0 || model.outOfStockCount > 0
        DashboardKpiCard(
            title = "RISK & EXPIRY",
            value = if (batchesFailed) "${model.outOfStockCount}+" else riskCount.toString(),
            subtitle = if (batchesFailed) {
                "${model.outOfStockCount} zero stock · Batch sync error"
            } else {
                "${model.outOfStockCount} zero stock · ${model.expiredBatchesCount} expired"
            },
            badgeText = when {
                batchesFailed -> "SYNC ERR"
                model.expiringSoonBatchesCount > 0 -> "${model.expiringSoonBatchesCount} SOON"
                else -> "LOTS"
            },
            accent = if (hasAlert) semantic.danger else semantic.warning,
            tintBg = if (hasAlert) semantic.kpiDangerBg else semantic.kpiWarningBg,
            icon = Icons.Rounded.WarningAmber,
            compact = isCompact,
            onClick = onOpenBatches,
            modifier = mod,
        )
    }

    if (isWide) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(elementGap),
        ) {
            kpi1(Modifier.weight(1f))
            kpi2(Modifier.weight(1f))
            kpi3(Modifier.weight(1f))
            kpi4(Modifier.weight(1f))
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(elementGap)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(elementGap),
            ) {
                kpi1(Modifier.weight(1f))
                kpi2(Modifier.weight(1f))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(elementGap),
            ) {
                kpi3(Modifier.weight(1f))
                kpi4(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun DashboardKpiCard(
    title: String,
    value: String,
    subtitle: String,
    badgeText: String,
    accent: Color,
    tintBg: Color,
    icon: ImageVector,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ErpCard(
        onClick = onClick,
        modifier = modifier,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = tintBg,
                    shape = ErpTokens.ChipShape,
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.25f)),
                    modifier = Modifier.size(30.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Surface(
                    color = tintBg,
                    shape = ErpTokens.ChipShape,
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp).tabularMono(),
                        fontWeight = FontWeight.Bold,
                        color = accent,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontSize = if (compact) 18.sp else 20.sp,
                        lineHeight = if (compact) 22.sp else 24.sp,
                    ).tabularMono(),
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
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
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

@Composable
private fun ReorderAndExpiryAlertsCard(
    summary: ReorderAndExpiryAlertsSummary,
    maskUncountedErp: Boolean,
    onInspectItem: (String) -> Unit,
    onOpenBatchesWithFilter: (BatchFilter) -> Unit,
    onShareToTeamChat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val semantic = LocalErpSemanticColors.current
    val highContrast = LocalHighContrastMode.current

    ErpCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("dashboard_reorder_expiry_alerts_card"),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Surface(
                        color = if (summary.totalAlerts > 0) semantic.shortBg else semantic.matchBg,
                        shape = ErpTokens.ChipShape,
                        border = BorderStroke(
                            1.dp,
                            if (summary.totalAlerts > 0) semantic.shortFg.copy(alpha = 0.3f) else semantic.matchFg.copy(alpha = 0.3f),
                        ),
                        modifier = Modifier.size(34.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = if (summary.totalAlerts > 0) semantic.shortFg else semantic.matchFg,
                                modifier = Modifier.size(ErpTokens.IconInline),
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "REORDER & EXPIRY ALERTS (${summary.totalAlerts})",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (summary.totalAlerts > 0) semantic.shortFg else MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${summary.lowStockItems.size} below Min Order · ${summary.expiryAlertBatches.size} lots <=30d / expired",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (summary.totalAlerts == 0) {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    shape = ErpTokens.ButtonShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "All SKUs meet Min Order Qty thresholds and no active batch lots are expiring within 30 days.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            } else {
                if (summary.lowStockItems.isNotEmpty()) {
                    Text(
                        text = "LOW STOCK BELOW MIN ORDER (${summary.lowStockItems.size})",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = semantic.shortFg,
                    )
                    summary.lowStockItems.take(5).forEach { entry ->
                        val hideEntryNumbers = maskUncountedErp && !entry.usesPhysicalCount
                        Surface(
                            onClick = { onInspectItem(entry.itemId) },
                            color = MaterialTheme.colorScheme.background,
                            shape = ErpTokens.ButtonShape,
                            border = BorderStroke(if (highContrast) 1.dp else 0.75.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = if (entry.sku.isNotBlank()) "${entry.sku} · ${entry.itemName}" else entry.itemName,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = buildString {
                                            if (entry.warehouseName.isNotBlank()) {
                                                append(entry.warehouseName)
                                                append(" · ")
                                            }
                                            if (hideEntryNumbers) {
                                                append("Below reorder threshold (Blind)")
                                            } else {
                                                append("${if (entry.usesPhysicalCount) "Count" else "ERP"}: ${formatDisplayQty(entry.currentQty)} / Min ${formatDisplayQty(entry.minOrderQty)} ${entry.uom}")
                                            }
                                        },
                                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (!hideEntryNumbers) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        color = semantic.shortBg,
                                        shape = ErpTokens.ChipShape,
                                    ) {
                                        Text(
                                            text = "+${formatDisplayQty(entry.deficitQty)} ${entry.uom}",
                                            style = MaterialTheme.typography.labelSmall.tabularMono(),
                                            fontWeight = FontWeight.Bold,
                                            color = semantic.shortFg,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (summary.lowStockItems.size > 5) {
                        Text(
                            text = "+${summary.lowStockItems.size - 5} more low-stock SKU(s) included in Share Reorder List",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (summary.expiryAlertBatches.isNotEmpty()) {
                    Text(
                        text = "EXPIRY ALERTS <= 30 DAYS (${summary.expiryAlertBatches.size})",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = semantic.overageFg,
                    )
                    summary.expiryAlertBatches.take(4).forEach { lot ->
                        val isExpired = lot.status == BatchExpiryStatus.EXPIRED
                        val daysLabel = when {
                            lot.daysUntilExpiry == null -> lot.status.label
                            lot.daysUntilExpiry < 0L -> "Expired ${abs(lot.daysUntilExpiry)}d"
                            lot.daysUntilExpiry == 0L -> "Today"
                            else -> "${lot.daysUntilExpiry}d left"
                        }
                        Surface(
                            onClick = {
                                onOpenBatchesWithFilter(
                                    if (isExpired) BatchFilter.EXPIRED else BatchFilter.EXPIRING_SOON,
                                )
                            },
                            color = MaterialTheme.colorScheme.background,
                            shape = ErpTokens.ButtonShape,
                            border = BorderStroke(if (highContrast) 1.dp else 0.75.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "${lot.sku.ifBlank { lot.itemName }} · Lot ${lot.batchNumber}",
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${lot.itemName} · Exp ${lot.expiryDate} · ${formatDisplayQty(lot.quantity)} ${lot.uom}",
                                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    color = if (isExpired) semantic.shortBg else semantic.overageBg,
                                    shape = ErpTokens.ChipShape,
                                ) {
                                    Text(
                                        text = daysLabel,
                                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                                        fontWeight = FontWeight.Bold,
                                        color = if (isExpired) semantic.shortFg else semantic.overageFg,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ErpPrimaryButton(
                        onClick = {
                            val shareText = DashboardAnalyticsUtils.formatReorderShareText(
                                workspaceName = "",
                                summary = summary,
                            )
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "Markhor ERP Reorder & Expiry List")
                                putExtra(Intent.EXTRA_TEXT, shareText)
                            }
                            runCatching {
                                context.startActivity(Intent.createChooser(sendIntent, "Share Reorder List"))
                            }
                        },
                        modifier = Modifier
                            .weight(1.2f)
                            .testTag("dashboard_share_reorder_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            modifier = Modifier.size(ErpTokens.IconInline),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share Reorder List", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    ErpSecondaryButton(
                        onClick = onShareToTeamChat,
                        modifier = Modifier
                            .weight(0.95f)
                            .testTag("dashboard_post_reorder_chat_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Forum,
                            contentDescription = null,
                            modifier = Modifier.size(ErpTokens.IconInline),
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Team Chat", maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardTeamPerformanceCard(
    rows: List<TeamPerformanceRow>,
    sessionTitle: String,
    dateFormatter: SimpleDateFormat,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalErpSemanticColors.current
    val highContrast = LocalHighContrastMode.current

    ErpCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("dashboard_team_performance_card"),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    color = semantic.infoBg,
                    shape = ErpTokens.ChipShape,
                    border = BorderStroke(1.dp, semantic.infoFg.copy(alpha = 0.25f)),
                    modifier = Modifier.size(34.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Groups,
                            contentDescription = null,
                            tint = semantic.infoFg,
                            modifier = Modifier.size(ErpTokens.IconInline),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "TEAM PERFORMANCE (${rows.size} STAFF)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Supervisor view · $sessionTitle",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (rows.isEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    shape = ErpTokens.ButtonShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "No worker counts recorded in the active session yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(ErpTokens.ButtonShape)
                        .border(if (highContrast) 1.5.dp else 1.dp, MaterialTheme.colorScheme.outline, ErpTokens.ButtonShape),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "STAFF",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1.35f),
                        )
                        Text(
                            text = "SKUS",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(0.55f),
                        )
                        Text(
                            text = "ACC %",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(0.75f),
                        )
                        Text(
                            text = "LAST ACTIVE",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1.15f),
                        )
                    }

                    rows.forEachIndexed { idx, row ->
                        HorizontalDivider(
                            thickness = if (highContrast) 1.dp else 0.75.dp,
                            color = MaterialTheme.colorScheme.outline,
                        )
                        val accColor = when {
                            row.accuracyPercent >= 90.0 -> semantic.matchFg
                            row.accuracyPercent >= 70.0 -> semantic.overageFg
                            else -> semantic.shortFg
                        }
                        val lastActiveText = row.lastActiveAtMillis?.let {
                            dateFormatter.format(Date(it))
                        } ?: "—"

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (idx % 2 == 0) {
                                        MaterialTheme.colorScheme.surface
                                    } else {
                                        MaterialTheme.colorScheme.background
                                    },
                                )
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = row.staffName,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1.35f),
                            )
                            Text(
                                text = row.skusCounted.toString(),
                                style = MaterialTheme.typography.bodySmall.tabularMono(),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.End,
                                modifier = Modifier.weight(0.55f),
                            )
                            Text(
                                text = "${row.accuracyPercent.roundToInt()}%",
                                style = MaterialTheme.typography.bodySmall.tabularMono(),
                                fontWeight = FontWeight.Bold,
                                color = accColor,
                                textAlign = TextAlign.End,
                                modifier = Modifier.weight(0.75f),
                            )
                            Text(
                                text = lastActiveText,
                                style = MaterialTheme.typography.labelSmall.tabularMono(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.End,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1.15f),
                            )
                        }
                    }
                }
            }
        }
    }
}

