package com.example.ui.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Warehouse
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.BatchExpiryStatus
import com.example.data.model.CountHistory
import com.example.data.model.CountVarianceStatus
import com.example.ui.theme.DisplayDensity
import com.example.ui.theme.ErpCard
import com.example.ui.theme.ErpSecondaryButton
import com.example.ui.theme.ErpTokens
import com.example.ui.theme.LocalDisplayDensity
import com.example.ui.theme.LocalErpSemanticColors
import com.example.ui.theme.erpSoftCardShadow
import com.example.ui.theme.rememberErpLayoutMetrics
import com.example.ui.theme.tabularMono
import com.example.util.CountHistoryColumn
import com.example.util.QuantityAndSortUtils.formatDisplayQty
import com.example.util.QuantityAndSortUtils.formatSignedDisplayQty
import com.example.util.TableColumnPreferences
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CountHistoryScreen(
    uiState: UiState<CountHistoryUiModel>,
    onSearchChange: (String) -> Unit,
    onVarianceFilterSelect: (CountHistoryVarianceFilter) -> Unit,
    onApplyAdvancedFilters: (
        dateFilter: CountHistoryDateFilter,
        customDate: String,
        warehouseName: String?,
        category: String?,
        staffName: String?,
    ) -> Unit,
    onClearAllFilters: () -> Unit,
    onExportHistoryCsv: () -> Unit,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    onLoadMore: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val compactDateFormatter = remember { SimpleDateFormat("MM/dd HH:mm", Locale.getDefault()) }
    val detailDateFormatter = remember { SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.getDefault()) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showColumnPicker by remember { mutableStateOf(false) }
    var selectedAuditRecord by remember { mutableStateOf<CountHistory?>(null) }
    var visibleColumns by remember {
        mutableStateOf(TableColumnPreferences.loadHistoryColumns(context))
    }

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
                val displayDensity = LocalDisplayDensity.current
                val isCompact = displayDensity == DisplayDensity.COMPACT
                val layout = rememberErpLayoutMetrics()
                val semantic = LocalErpSemanticColors.current
                val horizontalPad = layout.screenHorizontalPad
                val sectionGap = layout.elementGap

                var localSearchQuery by remember { mutableStateOf(model.searchQuery) }
                var previousModelSearchQuery by remember { mutableStateOf(model.searchQuery) }
                LaunchedEffect(model.searchQuery) {
                    if (model.searchQuery != previousModelSearchQuery) {
                        previousModelSearchQuery = model.searchQuery
                        if (model.searchQuery.isEmpty() && localSearchQuery.isNotEmpty()) {
                            localSearchQuery = ""
                        } else if (model.searchQuery.isNotEmpty() && localSearchQuery.isEmpty()) {
                            localSearchQuery = model.searchQuery
                        }
                    }
                }

                val selectedItemLabel = remember(model.selectedItemId, model.items, model.allRecords) {
                    model.selectedItemId?.let { targetId ->
                        val itemMatch = model.items.firstOrNull { it.id == targetId }
                        if (itemMatch != null) {
                            "${itemMatch.sku} · ${itemMatch.name}"
                        } else {
                            model.allRecords.firstOrNull { it.itemId == targetId }?.let { "${it.sku} · ${it.itemName}" }
                                ?: "Selected SKU"
                        }
                    }
                }
                val activeSummary = remember(
                    model.selectedDateFilter,
                    model.customDate,
                    model.selectedWarehouseName,
                    model.selectedCategory,
                    model.selectedStaffName,
                    selectedItemLabel,
                ) {
                    buildList {
                        when (model.selectedDateFilter) {
                            CountHistoryDateFilter.ALL -> Unit
                            CountHistoryDateFilter.CUSTOM -> add("Date: ${model.customDate.ifBlank { "Custom" }}")
                            else -> add(model.selectedDateFilter.label)
                        }
                        model.selectedWarehouseName?.let { add("WH: $it") }
                        model.selectedCategory?.let { add("Cat: $it") }
                        model.selectedStaffName?.let { add("Staff: $it") }
                        selectedItemLabel?.let { add("SKU: $it") }
                    }.joinToString(" · ")
                }

                val listState = rememberLazyListState()
                AutoPaginationScrollTrigger(
                    listState = listState,
                    hasMoreItems = model.hasMoreItems,
                    isLoadingMore = model.isLoadingMore,
                    itemCount = model.filteredRecords.size,
                    onLoadMore = onLoadMore,
                )

                ErpPullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = onRefresh,
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .widthIn(max = 960.dp)
                            .align(Alignment.TopCenter)
                            .fillMaxSize(),
                    ) {
                        val availableTableWidth = (maxWidth - (horizontalPad * 2)).coerceAtLeast(240.dp)
                        val tableMetrics = rememberFittedHistoryTableMetrics(
                            records = model.filteredRecords,
                            availableWidth = availableTableWidth,
                            density = displayDensity,
                            visibleColumns = visibleColumns,
                        )
                        val tableScrollState = rememberScrollState()

                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = horizontalPad,
                                end = horizontalPad,
                                top = layout.screenTopPad,
                                bottom = 96.dp,
                            ),
                            verticalArrangement = Arrangement.Top,
                        ) {
                    item(key = "history_summary_card", contentType = "summary_card") {
                        ErpCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = sectionGap)
                                .testTag("count_history_summary_card"),
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "PERMANENT AUDIT LOG",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = "${model.totalAudits} count snapshot(s) recorded",
                                            style = MaterialTheme.typography.titleSmall.copy(fontSize = if (isCompact) 14.sp else 15.sp),
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                    ErpSecondaryButton(
                                        onClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onExportHistoryCsv()
                                        },
                                        enabled = model.allRecords.isNotEmpty(),
                                        modifier = Modifier.testTag("export_history_csv_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Export CSV")
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    HistoryMiniStat(
                                        label = "Match (0)",
                                        count = model.matchCount,
                                        bg = semantic.matchBg,
                                        fg = semantic.matchFg,
                                        modifier = Modifier.weight(1f),
                                    )
                                    HistoryMiniStat(
                                        label = "Short (-)",
                                        count = model.shortCount,
                                        bg = semantic.shortBg,
                                        fg = semantic.shortFg,
                                        modifier = Modifier.weight(1f),
                                    )
                                    HistoryMiniStat(
                                        label = "Extra (+)",
                                        count = model.extraCount,
                                        bg = semantic.overageBg,
                                        fg = semantic.overageFg,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }

                    item(key = "history_compact_search_filter", contentType = "filter_bar") {
                        Column(
                            modifier = Modifier.padding(bottom = sectionGap),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OutlinedTextField(
                                    value = localSearchQuery,
                                    onValueChange = { q ->
                                        localSearchQuery = q
                                        onSearchChange(q)
                                    },
                                    placeholder = {
                                        Text(
                                            text = "Search by SKU, Item Name, or Batch…",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Search,
                                            contentDescription = "Search count history",
                                        )
                                    },
                                    trailingIcon = {
                                        if (localSearchQuery.isNotEmpty()) {
                                            IconButton(
                                                onClick = {
                                                    localSearchQuery = ""
                                                    onSearchChange("")
                                                },
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = "Clear search",
                                                )
                                            }
                                        }
                                    },
                                    singleLine = true,
                                    shape = ErpTokens.ButtonShape,
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("history_search_input"),
                                )

                                OutlinedButton(
                                    onClick = { showFilterSheet = true },
                                    shape = ErpTokens.ButtonShape,
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                    modifier = Modifier
                                        .heightIn(min = ErpTokens.ButtonHeight)
                                        .testTag("history_open_filter_sheet_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FilterList,
                                        contentDescription = "Open count history filters",
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = "Filter",
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    if (model.activeAdvancedFilterCount > 0) {
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Surface(
                                            color = MaterialTheme.colorScheme.primary,
                                            shape = CircleShape,
                                        ) {
                                            Text(
                                                text = model.activeAdvancedFilterCount.toString(),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimary,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val varianceOptions = remember {
                                    CountHistoryVarianceFilter.entries.map { DropdownOption(it, it.label) }
                                }
                                CompactFilterDropdown(
                                    prefixLabel = "Variance",
                                    selectedValue = model.selectedVarianceFilter,
                                    options = varianceOptions,
                                    onSelect = onVarianceFilterSelect,
                                    isActiveFilter = model.selectedVarianceFilter != CountHistoryVarianceFilter.ALL,
                                    testTag = "history_variance_dropdown",
                                    modifier = Modifier.weight(1f),
                                )
                                ColumnsPickerButton(
                                    onClick = { showColumnPicker = true },
                                    compact = isCompact,
                                    testTag = "history_columns_button",
                                )
                            }

                            if (activeSummary.isNotBlank()) {
                                Surface(
                                    color = semantic.primaryLight,
                                    shape = ErpTokens.ButtonShape,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = activeSummary,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        TextButton(
                                            onClick = {
                                                localSearchQuery = ""
                                                onClearAllFilters()
                                            },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                            modifier = Modifier.testTag("history_active_filter_clear_button"),
                                        ) {
                                            Text(
                                                text = "Clear",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (model.filteredRecords.isEmpty()) {
                        item(key = "history_empty", contentType = "empty_state") {
                            ErpEmptyState(
                                icon = Icons.Rounded.History,
                                title = if (model.allRecords.isEmpty()) {
                                    "No count history snapshots yet"
                                } else {
                                    "No audit logs match these filters"
                                },
                                subtitle = if (model.allRecords.isEmpty()) {
                                    "Every time your team saves a Physical Count or auto-sums batches in Stock Count, an immutable snapshot is logged here with ERP closing balance, variance, warehouses, and lots."
                                } else {
                                    "Try clearing date, variance, warehouse, category, or staff filters."
                                },
                                actionLabel = if (model.allRecords.isNotEmpty()) "Reset All Filters" else null,
                                onAction = if (model.allRecords.isNotEmpty()) {
                                    {
                                        localSearchQuery = ""
                                        onClearAllFilters()
                                    }
                                } else {
                                    null
                                },
                            )
                        }
                    } else {
                        stickyHeader(key = "history_table_header", contentType = "table_header") {
                            CountHistoryTableHeaderRow(
                                metrics = tableMetrics,
                                horizontalScrollState = tableScrollState,
                                recordCount = model.totalFilteredCount,
                                totalCount = model.allRecords.size,
                            )
                        }

                        itemsIndexed(
                            items = model.filteredRecords,
                            key = { _, record -> record.id },
                            contentType = { _, _ -> "history_row" },
                        ) { index, record ->
                            val tsText = record.countedAt?.toDate()?.let { compactDateFormatter.format(it) } ?: "Sync…"
                            val onRowClick = remember(record.id) {
                                { selectedAuditRecord = record }
                            }
                            CountHistoryTableRow(
                                record = record,
                                rowIndex = index,
                                isLastRow = index == model.filteredRecords.lastIndex,
                                metrics = tableMetrics,
                                horizontalScrollState = tableScrollState,
                                timestampText = tsText,
                                onClick = onRowClick,
                            )
                        }
                        if (model.hasMoreItems || model.isLoadingMore || model.isOfflineCacheEnd) {
                            item(key = "history_load_more", contentType = "pagination_footer") {
                                PaginationFooterRow(
                                    shownCount = model.filteredRecords.size,
                                    totalLoadedCount = model.totalFilteredCount,
                                    hasMoreItems = model.hasMoreItems,
                                    isLoadingMore = model.isLoadingMore,
                                    hasMoreLocal = model.hasMoreLocal,
                                    isOfflineCacheEnd = model.isOfflineCacheEnd,
                                    itemLabel = "audits",
                                    testTagPrefix = "history",
                                    onLoadMore = onLoadMore,
                                )
                            }
                        }
                    }
                }
                }
                }

                if (showColumnPicker) {
                    ColumnVisibilityDialog(
                        title = "Customize Audit History Columns",
                        allColumns = CountHistoryColumn.entries,
                        visibleColumns = visibleColumns,
                        columnLabel = { it.label },
                        onColumnsChange = { updated ->
                            visibleColumns = updated
                            TableColumnPreferences.saveHistoryColumns(context, updated)
                        },
                        onResetDefault = {
                            visibleColumns = TableColumnPreferences.defaultHistoryColumns
                            TableColumnPreferences.saveHistoryColumns(context, visibleColumns)
                        },
                        onDismiss = { showColumnPicker = false },
                    )
                }

                if (showFilterSheet) {
                    CountHistoryFilterBottomSheet(
                        dateFilter = model.selectedDateFilter,
                        customDate = model.customDate,
                        warehouseNames = model.warehouseNames,
                        selectedWarehouseName = model.selectedWarehouseName,
                        categories = model.categories,
                        selectedCategory = model.selectedCategory,
                        staffNames = model.staffNames,
                        selectedStaffName = model.selectedStaffName,
                        onDismiss = { showFilterSheet = false },
                        onApply = onApplyAdvancedFilters,
                        onClearAll = {
                            localSearchQuery = ""
                            onClearAllFilters()
                        },
                    )
                }

                selectedAuditRecord?.let { auditRecord ->
                    val detailTs = auditRecord.countedAt?.toDate()?.let { detailDateFormatter.format(it) } ?: "Syncing…"
                    CountAuditDetailSheet(
                        record = auditRecord,
                        timestampText = detailTs,
                        onDismiss = { selectedAuditRecord = null },
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryMiniStat(
    label: String,
    count: Int,
    bg: Color,
    fg: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = bg,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp).tabularMono(),
                fontWeight = FontWeight.Bold,
                color = fg,
                maxLines = 1,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Immutable
data class HistoryTableColumnMetrics(
    val isCompact: Boolean,
    val rowHeight: Dp,
    val headerHeight: Dp,
    val cellHorizontalPad: Dp,
    val dateTimeWidth: Dp,
    val skuWidth: Dp,
    val itemNameWidth: Dp,
    val erpBalWidth: Dp,
    val countedWidth: Dp,
    val diffWidth: Dp,
    val countedByWidth: Dp,
    val totalTableWidth: Dp,
    val visibleColumns: Set<CountHistoryColumn>,
)

fun computeHistoryTableMetrics(
    availableWidth: Dp,
    density: DisplayDensity,
    visibleColumns: Set<CountHistoryColumn> = TableColumnPreferences.defaultHistoryColumns,
): HistoryTableColumnMetrics {
    val safeColumns = visibleColumns.ifEmpty { TableColumnPreferences.defaultHistoryColumns }
    val isCompact = density == DisplayDensity.COMPACT || availableWidth < 370.dp
    val rowHeight = if (isCompact) 44.dp else 48.dp
    val headerHeight = if (isCompact) 32.dp else 36.dp
    val cellPad = if (isCompact) 3.dp else 5.dp

    val baseDateTimeWidth = if (CountHistoryColumn.DATE_TIME in safeColumns) (if (isCompact) 74.dp else 86.dp) else 0.dp
    val baseSkuWidth = if (CountHistoryColumn.SKU in safeColumns) (if (isCompact) 72.dp else 86.dp) else 0.dp
    val baseItemNameWidth = if (CountHistoryColumn.ITEM_NAME in safeColumns) (if (isCompact) 114.dp else 152.dp) else 0.dp
    val baseErpBalWidth = if (CountHistoryColumn.ERP_BAL in safeColumns) (if (isCompact) 68.dp else 82.dp) else 0.dp
    val baseCountedWidth = if (CountHistoryColumn.COUNTED in safeColumns) (if (isCompact) 68.dp else 82.dp) else 0.dp
    val baseDiffWidth = if (CountHistoryColumn.DIFF_STATUS in safeColumns) (if (isCompact) 72.dp else 84.dp) else 0.dp
    val baseCountedByWidth = if (CountHistoryColumn.COUNTED_BY in safeColumns) (if (isCompact) 74.dp else 88.dp) else 0.dp

    val baseMinWidth = (cellPad * 2) +
        baseDateTimeWidth +
        baseSkuWidth +
        baseItemNameWidth +
        baseErpBalWidth +
        baseCountedWidth +
        baseDiffWidth +
        baseCountedByWidth
    val resolvedTotal = maxOf(availableWidth, baseMinWidth)
    val extraWidth = (resolvedTotal - baseMinWidth).coerceAtLeast(0.dp)

    var dateTimeWidth = baseDateTimeWidth
    var skuWidth = baseSkuWidth
    var itemNameWidth = baseItemNameWidth
    var erpBalWidth = baseErpBalWidth
    var countedWidth = baseCountedWidth
    var diffWidth = baseDiffWidth
    var countedByWidth = baseCountedByWidth

    when {
        CountHistoryColumn.ITEM_NAME in safeColumns -> itemNameWidth += extraWidth
        CountHistoryColumn.COUNTED_BY in safeColumns -> countedByWidth += extraWidth
        CountHistoryColumn.SKU in safeColumns -> skuWidth += extraWidth
        CountHistoryColumn.DIFF_STATUS in safeColumns -> diffWidth += extraWidth
        CountHistoryColumn.COUNTED in safeColumns -> countedWidth += extraWidth
        CountHistoryColumn.ERP_BAL in safeColumns -> erpBalWidth += extraWidth
        CountHistoryColumn.DATE_TIME in safeColumns -> dateTimeWidth += extraWidth
    }

    return HistoryTableColumnMetrics(
        isCompact = isCompact,
        rowHeight = rowHeight,
        headerHeight = headerHeight,
        cellHorizontalPad = cellPad,
        dateTimeWidth = dateTimeWidth,
        skuWidth = skuWidth,
        itemNameWidth = itemNameWidth,
        erpBalWidth = erpBalWidth,
        countedWidth = countedWidth,
        diffWidth = diffWidth,
        countedByWidth = countedByWidth,
        totalTableWidth = resolvedTotal,
        visibleColumns = safeColumns,
    )
}

@Composable
private fun rememberFittedHistoryTableMetrics(
    records: List<CountHistory>,
    availableWidth: Dp,
    density: DisplayDensity,
    visibleColumns: Set<CountHistoryColumn>,
): HistoryTableColumnMetrics {
    val base = remember(availableWidth, density, visibleColumns) {
        computeHistoryTableMetrics(availableWidth, density, visibleColumns)
    }
    if (records.isEmpty()) return base

    val textMeasurer = rememberTextMeasurer()
    val composeDensity = LocalDensity.current
    val typography = MaterialTheme.typography

    return remember(records, base, composeDensity) {
        val safeCols = base.visibleColumns
        val headerStyle = typography.labelSmall.copy(
            fontSize = if (base.isCompact) 9.sp else 10.sp,
            fontWeight = FontWeight.Bold,
        )
        val cellStyle = typography.labelSmall.copy(
            fontSize = if (base.isCompact) 9.5.sp else 10.5.sp,
        ).tabularMono()
        val pillStyle = typography.labelSmall.copy(
            fontSize = if (base.isCompact) 8.5.sp else 9.5.sp,
            fontWeight = FontWeight.Bold,
        ).tabularMono()

        val dateW = if (CountHistoryColumn.DATE_TIME in safeCols) base.dateTimeWidth else 0.dp
        val skuW = if (CountHistoryColumn.SKU in safeCols) {
            val cand = longestVisualCandidate(records.asSequence().map { it.sku.ifBlank { "—" } }, "SKU000")
            measureFittedColumnDp(textMeasurer, composeDensity, CountHistoryColumn.SKU.shortHeader, headerStyle, cand, cellStyle, 10.dp, 54.dp, 124.dp)
        } else 0.dp
        val erpW = if (CountHistoryColumn.ERP_BAL in safeCols) {
            val cand = longestVisualCandidate(records.asSequence().map { formatDisplayQty(it.erpClosingBalance) }, "0")
            measureFittedColumnDp(textMeasurer, composeDensity, CountHistoryColumn.ERP_BAL.shortHeader, headerStyle, cand, cellStyle, 10.dp, 48.dp, 118.dp)
        } else 0.dp
        val countedW = if (CountHistoryColumn.COUNTED in safeCols) {
            val cand = longestVisualCandidate(records.asSequence().map { formatDisplayQty(it.physicalCountQty) }, "0")
            measureFittedColumnDp(textMeasurer, composeDensity, CountHistoryColumn.COUNTED.shortHeader, headerStyle, cand, cellStyle, 10.dp, 48.dp, 118.dp)
        } else 0.dp
        val diffW = if (CountHistoryColumn.DIFF_STATUS in safeCols) {
            val cand = longestVisualCandidate(
                records.asSequence().map { rec ->
                    when (rec.varianceStatus) {
                        CountVarianceStatus.MATCH -> "Match"
                        CountVarianceStatus.UNCOUNTED -> "—"
                        CountVarianceStatus.SHORTAGE, CountVarianceStatus.OVERAGE -> formatSignedDisplayQty(rec.variance)
                    }
                },
                "Match",
            )
            measureFittedColumnDp(textMeasurer, composeDensity, CountHistoryColumn.DIFF_STATUS.shortHeader, headerStyle, cand, pillStyle, 16.dp, 52.dp, 116.dp)
        } else 0.dp
        val byW = if (CountHistoryColumn.COUNTED_BY in safeCols) {
            val cand = longestVisualCandidate(records.asSequence().map { it.countedByName.ifBlank { "Operator" } }, "Operator")
            measureFittedColumnDp(textMeasurer, composeDensity, CountHistoryColumn.COUNTED_BY.shortHeader, headerStyle, cand, cellStyle, 10.dp, 64.dp, 120.dp)
        } else 0.dp

        val fixedWithoutName = (base.cellHorizontalPad * 2) + dateW + skuW + erpW + countedW + diffW + byW
        var resolvedSku = skuW
        var resolvedBy = byW
        val nameW = if (CountHistoryColumn.ITEM_NAME in safeCols) {
            (availableWidth - fixedWithoutName).coerceAtLeast(if (base.isCompact) 130.dp else 160.dp)
        } else {
            val extra = (availableWidth - fixedWithoutName).coerceAtLeast(0.dp)
            when {
                CountHistoryColumn.COUNTED_BY in safeCols -> resolvedBy += extra
                CountHistoryColumn.SKU in safeCols -> resolvedSku += extra
            }
            0.dp
        }
        val total = maxOf(
            availableWidth,
            (base.cellHorizontalPad * 2) + dateW + resolvedSku + nameW + erpW + countedW + diffW + resolvedBy,
        )
        base.copy(
            skuWidth = resolvedSku,
            itemNameWidth = nameW,
            erpBalWidth = erpW,
            countedWidth = countedW,
            diffWidth = diffW,
            countedByWidth = resolvedBy,
            totalTableWidth = total,
        )
    }
}

@Composable
private fun CountHistoryTableHeaderRow(
    metrics: HistoryTableColumnMetrics,
    horizontalScrollState: ScrollState,
    recordCount: Int,
    totalCount: Int,
) {
    val safeCols = metrics.visibleColumns
    val headerShape = RoundedCornerShape(
        topStart = ErpTokens.CardRadius,
        topEnd = ErpTokens.CardRadius,
    )
    val headerFont = if (metrics.isCompact) 9.sp else 10.sp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .erpSoftCardShadow(shape = headerShape)
            .clip(headerShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline,
                shape = headerShape,
            )
            .testTag("count_history_table_header"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (metrics.isCompact) 8.dp else 10.dp, vertical = 4.dp),
        ) {
            Text(
                text = "TAP ROW FOR FULL AUDIT DETAIL",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "Showing $recordCount of $totalCount",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp).tabularMono(),
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(horizontalScrollState)
                .width(metrics.totalTableWidth)
                .heightIn(min = metrics.headerHeight)
                .padding(horizontal = metrics.cellHorizontalPad, vertical = 3.dp),
        ) {
            if (CountHistoryColumn.DATE_TIME in safeCols) {
                Text(
                    text = CountHistoryColumn.DATE_TIME.shortHeader,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = headerFont),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .width(metrics.dateTimeWidth)
                        .padding(horizontal = 3.dp),
                )
            }
            if (CountHistoryColumn.SKU in safeCols) {
                Text(
                    text = CountHistoryColumn.SKU.shortHeader,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = headerFont),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .width(metrics.skuWidth)
                        .padding(horizontal = 3.dp),
                )
            }
            if (CountHistoryColumn.ITEM_NAME in safeCols) {
                Text(
                    text = CountHistoryColumn.ITEM_NAME.shortHeader,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = headerFont),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .width(metrics.itemNameWidth)
                        .padding(horizontal = 3.dp),
                )
            }
            if (CountHistoryColumn.ERP_BAL in safeCols) {
                Text(
                    text = CountHistoryColumn.ERP_BAL.shortHeader,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = headerFont),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .width(metrics.erpBalWidth)
                        .padding(horizontal = 3.dp),
                )
            }
            if (CountHistoryColumn.COUNTED in safeCols) {
                Text(
                    text = CountHistoryColumn.COUNTED.shortHeader,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = headerFont),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .width(metrics.countedWidth)
                        .padding(horizontal = 3.dp),
                )
            }
            if (CountHistoryColumn.DIFF_STATUS in safeCols) {
                Text(
                    text = CountHistoryColumn.DIFF_STATUS.shortHeader,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = headerFont),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .width(metrics.diffWidth)
                        .padding(horizontal = 3.dp),
                )
            }
            if (CountHistoryColumn.COUNTED_BY in safeCols) {
                Text(
                    text = CountHistoryColumn.COUNTED_BY.shortHeader,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = headerFont),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .width(metrics.countedByWidth)
                        .padding(horizontal = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun CountHistoryTableRow(
    record: CountHistory,
    rowIndex: Int,
    isLastRow: Boolean,
    metrics: HistoryTableColumnMetrics,
    horizontalScrollState: ScrollState,
    timestampText: String,
    onClick: () -> Unit,
) {
    val safeCols = metrics.visibleColumns
    val (varBg, varFg) = varianceColors(record.varianceStatus)
    val rowBg = if (rowIndex % 2 == 0) {
        MaterialTheme.colorScheme.surface
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val cellFont = if (metrics.isCompact) 9.5.sp else 10.5.sp
    val nameFont = if (metrics.isCompact) 10.sp else 11.sp
    val pillFont = if (metrics.isCompact) 8.5.sp else 9.5.sp
    val rowShape = if (isLastRow) {
        RoundedCornerShape(
            bottomStart = ErpTokens.CardRadius,
            bottomEnd = ErpTokens.CardRadius,
        )
    } else {
        RoundedCornerShape(0.dp)
    }
    val borderColor = MaterialTheme.colorScheme.outline

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(rowBg)
            .border(width = 1.dp, color = borderColor, shape = rowShape)
            .clickable(onClick = onClick)
            .testTag("count_history_card_${record.id}"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(horizontalScrollState)
                .width(metrics.totalTableWidth)
                .heightIn(min = metrics.rowHeight)
                .padding(horizontal = metrics.cellHorizontalPad, vertical = 4.dp),
        ) {
            if (CountHistoryColumn.DATE_TIME in safeCols) {
                Text(
                    text = timestampText,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = cellFont).tabularMono(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .width(metrics.dateTimeWidth)
                        .padding(horizontal = 3.dp),
                )
            }
            if (CountHistoryColumn.SKU in safeCols) {
                Text(
                    text = record.sku.ifBlank { "—" },
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = cellFont).tabularMono(),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .width(metrics.skuWidth)
                        .padding(horizontal = 3.dp),
                )
            }
            if (CountHistoryColumn.ITEM_NAME in safeCols) {
                val semantic = LocalErpSemanticColors.current
                Column(
                    modifier = Modifier
                        .width(metrics.itemNameWidth)
                        .padding(horizontal = 3.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = record.itemName,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = nameFont,
                            lineHeight = if (metrics.isCompact) 13.sp else 14.sp,
                        ),
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (record.varianceReason.isNotBlank() || record.recountRequired) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (record.recountRequired) {
                                Surface(
                                    color = semantic.recountBg,
                                    shape = RoundedCornerShape(4.dp),
                                ) {
                                    Text(
                                        text = "RECOUNT",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp),
                                        fontWeight = FontWeight.Bold,
                                        color = semantic.recountFg,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                    )
                                }
                            }
                            if (record.varianceReason.isNotBlank()) {
                                Text(
                                    text = record.varianceReason,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
            if (CountHistoryColumn.ERP_BAL in safeCols) {
                Text(
                    text = formatDisplayQty(record.erpClosingBalance),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = cellFont).tabularMono(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .width(metrics.erpBalWidth)
                        .padding(horizontal = 3.dp),
                )
            }
            if (CountHistoryColumn.COUNTED in safeCols) {
                Text(
                    text = formatDisplayQty(record.physicalCountQty),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = cellFont).tabularMono(),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .width(metrics.countedWidth)
                        .padding(horizontal = 3.dp),
                )
            }
            if (CountHistoryColumn.DIFF_STATUS in safeCols) {
                val diffLabel = when (record.varianceStatus) {
                    CountVarianceStatus.MATCH -> "Match"
                    CountVarianceStatus.UNCOUNTED -> "—"
                    CountVarianceStatus.SHORTAGE, CountVarianceStatus.OVERAGE -> formatSignedDisplayQty(record.variance)
                }
                Box(
                    contentAlignment = Alignment.CenterEnd,
                    modifier = Modifier
                        .width(metrics.diffWidth)
                        .padding(horizontal = 3.dp),
                ) {
                    Surface(
                        color = varBg,
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = diffLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = pillFont).tabularMono(),
                            fontWeight = FontWeight.Bold,
                            color = varFg,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            if (CountHistoryColumn.COUNTED_BY in safeCols) {
                Text(
                    text = record.countedByName.ifBlank { "Operator" },
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = cellFont),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .width(metrics.countedByWidth)
                        .padding(horizontal = 3.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CountAuditDetailSheet(
    record: CountHistory,
    timestampText: String,
    onDismiss: () -> Unit,
) {
    val (varBg, varFg) = varianceColors(record.varianceStatus)
    val semantic = LocalErpSemanticColors.current
    val layout = rememberErpLayoutMetrics()
    val resolvedUom = record.uom.ifBlank { "pcs" }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = ErpTokens.BottomSheetShape,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 660.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = layout.screenHorizontalPad)
                .padding(bottom = 24.dp)
                .testTag("count_audit_detail_sheet"),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Top Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (record.sku.isNotBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text(
                                    text = record.sku,
                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text(
                                text = resolvedUom,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        Text(
                            text = timestampText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = record.itemName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                VarianceStatusPill(
                    status = record.varianceStatus,
                    variance = record.variance,
                    uom = resolvedUom,
                )
            }

            // 3-Metric Reconciliation Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = ErpTokens.ButtonShape,
                    modifier = Modifier.weight(1f),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)) {
                        Text(
                            text = "ERP CLOSING",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                        Text(
                            text = "${formatDisplayQty(record.erpClosingBalance)} $resolvedUom",
                            style = MaterialTheme.typography.titleSmall.copy(fontSize = 11.5.sp, lineHeight = 14.sp).tabularMono(),
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Surface(
                    color = semantic.primaryLight,
                    shape = ErpTokens.ButtonShape,
                    modifier = Modifier.weight(1f),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)) {
                        Text(
                            text = "PHYSICAL COUNT",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                        )
                        Text(
                            text = "${formatDisplayQty(record.physicalCountQty)} $resolvedUom",
                            style = MaterialTheme.typography.titleSmall.copy(fontSize = 11.5.sp, lineHeight = 14.sp).tabularMono(),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Surface(
                    color = varBg,
                    shape = ErpTokens.ButtonShape,
                    modifier = Modifier.weight(0.9f),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)) {
                        Text(
                            text = when (record.varianceStatus) {
                                CountVarianceStatus.MATCH -> "MATCH"
                                CountVarianceStatus.SHORTAGE -> "SHORT (-)"
                                CountVarianceStatus.OVERAGE -> "EXTRA (+)"
                                CountVarianceStatus.UNCOUNTED -> "VARIANCE"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = varFg,
                            maxLines = 1,
                        )
                        Text(
                            text = formatSignedVariance(record.variance),
                            style = MaterialTheme.typography.titleSmall.copy(fontSize = 11.5.sp, lineHeight = 14.sp).tabularMono(),
                            fontWeight = FontWeight.Bold,
                            color = varFg,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (record.hasGoodDamagedSplit) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        color = semantic.matchBg,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = "Good: ${formatDisplayQty(record.effectiveGoodCountQty)} $resolvedUom",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp).tabularMono(),
                            fontWeight = FontWeight.Bold,
                            color = semantic.matchFg,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        )
                    }
                    Surface(
                        color = semantic.shortBg,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = "Damaged: ${formatDisplayQty(record.effectiveDamagedCountQty)} $resolvedUom",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp).tabularMono(),
                            fontWeight = FontWeight.Bold,
                            color = semantic.shortFg,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        )
                    }
                }
            }

            // Audit Metadata Surface
            ErpCard(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "COUNTED BY",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = record.countedByName.ifBlank { "Operator" },
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "SESSION",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = record.sessionTitle.ifBlank { "Continuous Stocktake" },
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    if (record.recountRequired) {
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                        Surface(
                            color = semantic.recountBg,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(0.75.dp, semantic.recountBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "RECOUNT FLAGGED · Variance exceeded workspace tolerance at count time",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                fontWeight = FontWeight.Bold,
                                color = semantic.recountFg,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            )
                        }
                    }
                    if (record.varianceReason.isNotBlank()) {
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                        Text(
                            text = "VARIANCE REASON",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = varFg,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = record.varianceReason,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    if (record.packageSummary.isNotBlank()) {
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                        Text(
                            text = "PACKAGE BREAKDOWN",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = semantic.matchFg,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = record.packageSummary,
                            style = MaterialTheme.typography.labelMedium.tabularMono(),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    if (record.notes.isNotBlank()) {
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                        Text(
                            text = "AUDIT NOTES",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = record.notes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            // Batch / Lot Breakdown Sub-Table
            if (record.batchBreakdown.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = ErpTokens.CardShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .erpSoftCardShadow(shape = ErpTokens.CardShape),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Science,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = "BATCH / LOT SNAPSHOT (${record.batchBreakdown.size})",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = "LOT / DEPOT",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1.15f),
                            )
                            Text(
                                text = "QTY",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                textAlign = TextAlign.End,
                                modifier = Modifier.weight(0.95f),
                            )
                            Text(
                                text = "EXPIRY / STATUS",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.End,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                        record.batchBreakdown.forEachIndexed { idx, bb ->
                            val (expBg, expFg) = when (bb.expiryStatusEnum) {
                                BatchExpiryStatus.EXPIRED -> semantic.overageBg to semantic.overageFg
                                BatchExpiryStatus.EXPIRING_SOON -> semantic.shortBg to semantic.shortFg
                                BatchExpiryStatus.VALID -> semantic.matchBg to semantic.matchFg
                                BatchExpiryStatus.NO_EXPIRY -> semantic.pendingBg to semantic.pendingFg
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (idx % 2 == 0) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerLow,
                                    )
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                            ) {
                                Column(modifier = Modifier.weight(1.15f)) {
                                    Text(
                                        text = "LOT ${bb.batchNumber}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp).tabularMono(),
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (bb.warehouseName.isNotBlank()) {
                                        Text(
                                            text = bb.warehouseName,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (bb.packageSummary.isNotBlank()) {
                                        Text(
                                            text = bb.packageSummary,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp).tabularMono(),
                                            color = semantic.matchFg,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Text(
                                    text = "${formatDisplayQty(bb.quantity)} ${bb.uom}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp).tabularMono(),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    textAlign = TextAlign.End,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.weight(0.95f),
                                )
                                Column(
                                    horizontalAlignment = Alignment.End,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(
                                        text = bb.expiryDate.ifBlank { "No Exp" },
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp).tabularMono(),
                                    )
                                    Surface(
                                        color = expBg,
                                        shape = RoundedCornerShape(6.dp),
                                    ) {
                                        Text(
                                            text = bb.expiryStatus,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                                            color = expFg,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                        )
                                    }
                                }
                            }
                            if (idx < record.batchBreakdown.lastIndex) {
                                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                            }
                        }
                    }
                }
            }

            // Warehouse & Location Breakdown Sub-Tables
            if (record.warehouseBreakdown.isNotEmpty() || record.locationBreakdown.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = ErpTokens.CardShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .erpSoftCardShadow(shape = ErpTokens.CardShape),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        ) {
                            Icon(
                                imageVector = if (record.locationBreakdown.isNotEmpty()) Icons.Rounded.LocationOn else Icons.Rounded.Warehouse,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = "WAREHOUSE & LOCATION BREAKDOWN",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (record.warehouseBreakdown.isNotEmpty()) {
                            record.warehouseBreakdown.forEachIndexed { idx, wb ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            if (idx % 2 == 0) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerLow,
                                        )
                                        .padding(horizontal = 8.dp, vertical = 5.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "WH · ${wb.warehouseName.ifBlank { "Unassigned" }}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f).padding(end = 6.dp),
                                    )
                                    Text(
                                        text = "${formatDisplayQty(wb.quantity)} ${wb.uom}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp).tabularMono(),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                            }
                        }
                        if (record.locationBreakdown.isNotEmpty()) {
                            record.locationBreakdown.forEachIndexed { idx, loc ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            if (idx % 2 == 0) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerLow,
                                        )
                                        .padding(horizontal = 8.dp, vertical = 5.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                                        Text(
                                            text = buildString {
                                                append(loc.locationName)
                                                if (loc.warehouseName.isNotBlank()) append(" (${loc.warehouseName})")
                                            },
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (loc.packageSummary.isNotBlank()) {
                                            Text(
                                                text = loc.packageSummary,
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp).tabularMono(),
                                                color = semantic.matchFg,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    Text(
                                        text = "${formatDisplayQty(loc.quantity)} ${loc.uom}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp).tabularMono(),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                                if (idx < record.locationBreakdown.lastIndex) {
                                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                                }
                            }
                        }
                    }
                }
            }

            ErpSecondaryButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Close")
            }
        }
    }
}
