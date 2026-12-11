package com.example.ui.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AbcPriorityClass
import com.example.data.model.InventoryItem
import com.example.ui.theme.DisplayDensity
import com.example.ui.theme.ErpCard
import com.example.ui.theme.ErpTokens
import com.example.ui.theme.LocalDisplayDensity
import com.example.ui.theme.rememberErpLayoutMetrics
import com.example.util.ErpItemColumn
import com.example.util.TableColumnPreferences
import com.example.util.TableColumnScope

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun InventoryListScreen(
    uiState: UiState<InventoryUiModel>,
    onSearchChange: (String) -> Unit,
    onQuickStatusSelect: (QuickCountStatusFilter) -> Unit,
    onApplyFilters: (
        warehouseId: String?,
        category: String?,
        subCategory: String?,
        location: String?,
        abcClass: AbcPriorityClass?,
        stockFilter: StockFilter,
    ) -> Unit,
    onClearFilters: () -> Unit,
    onInspectItem: (InventoryItem) -> Unit,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    onLoadMore: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showFilterSheet by remember { mutableStateOf(false) }
    var showColumnPicker by remember { mutableStateOf(false) }
    var visibleColumns by remember {
        mutableStateOf(TableColumnPreferences.loadErpColumns(context, TableColumnScope.INVENTORY_MASTER))
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        when (uiState) {
            is UiState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = "Syncing warehouse inventory…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            is UiState.Error -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ErpCard(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.4f),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Sync interrupted",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Text(
                                text = uiState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }

            is UiState.Success -> {
                val model = uiState.data
                val displayDensity = LocalDisplayDensity.current
                val layout = rememberErpLayoutMetrics()
                val horizontalPad = if (layout.isCompact) 10.dp else 16.dp
                val sectionGap = layout.elementGap
                val tableScrollState = rememberScrollState()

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

                val sortedAllItems = model.items
                val displayedItems = model.filteredItems
                val listState = rememberLazyListState()

                AutoPaginationScrollTrigger(
                    listState = listState,
                    hasMoreItems = model.hasMoreItems,
                    isLoadingMore = model.isLoadingMore,
                    itemCount = displayedItems.size,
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
                        val tableMetrics = rememberFittedErpTableMetrics(
                            items = displayedItems,
                            availableWidth = (maxWidth - (horizontalPad * 2)).coerceAtLeast(240.dp),
                            density = displayDensity,
                            selectionMode = false,
                            showQuickCountAction = false,
                            visibleColumns = visibleColumns,
                            blindCountMode = model.blindCountMode,
                        )

                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = horizontalPad, end = horizontalPad, top = layout.screenTopPad, bottom = 96.dp),
                            verticalArrangement = Arrangement.Top,
                        ) {
                        if (model.warehousesError != null || model.batchesError != null) {
                            item(key = "inventory_aux_sync_error", contentType = "sync_error_banner") {
                                AuxiliarySyncErrorBanner(
                                    warehousesError = model.warehousesError,
                                    batchesError = model.batchesError,
                                    onRetry = onRefresh,
                                    modifier = Modifier.padding(bottom = sectionGap),
                                )
                            }
                        }

                        item(key = "metrics_strip", contentType = "summary_card") {
                            MetricsSummaryStrip(
                                metrics = model.metrics,
                                blindCountMode = model.blindCountMode,
                                modifier = Modifier.padding(bottom = sectionGap),
                            )
                        }

                        item(key = "compact_search_filter_bar", contentType = "filter_bar") {
                            val activeSummary = buildList {
                                model.selectedWarehouseId?.let { whId ->
                                    val whLabel = if (whId.isBlank()) {
                                        "Unassigned WH"
                                    } else {
                                        model.warehouses.firstOrNull { it.id == whId }?.name ?: whId
                                    }
                                    add("WH: $whLabel")
                                }
                                model.selectedCategory?.let { add("Cat: $it") }
                                model.selectedSubCategory?.let { add("Sub: $it") }
                                model.selectedLocation?.let { add("Loc: $it") }
                                model.selectedAbcClass?.let { add("ABC: Class ${it.code}") }
                                if (model.stockFilter != StockFilter.ALL) {
                                    add(model.stockFilter.label)
                                }
                            }.joinToString(" · ")

                            CompactFilterAndStatusBar(
                                quickStatusFilter = model.quickStatusFilter,
                                activeAdvancedFilterCount = model.activeAdvancedFilterCount,
                                activeFilterSummary = activeSummary,
                                filterButtonTestTag = "inventory_open_filter_sheet_button",
                                quickStatusTestTagPrefix = "inventory_quick_status",
                                onOpenFilterSheet = { showFilterSheet = true },
                                onQuickStatusSelect = onQuickStatusSelect,
                                onClearAllFilters = {
                                    localSearchQuery = ""
                                    onClearFilters()
                                },
                                showSelectButton = false,
                                modifier = Modifier.padding(bottom = sectionGap),
                            )
                        }

                        if (sortedAllItems.isEmpty()) {
                            item(key = "empty_state", contentType = "empty_state") {
                                EmptyInventoryCard(
                                    hasAnyItems = false,
                                    searchQuery = localSearchQuery,
                                    onClearSearch = {
                                        localSearchQuery = ""
                                        onSearchChange("")
                                    },
                                    onClearFilters = {
                                        localSearchQuery = ""
                                        onClearFilters()
                                    },
                                )
                            }
                        } else {
                            stickyHeader(key = "inventory_table_header", contentType = "table_header") {
                                ErpDataTableHeader(
                                    metrics = tableMetrics,
                                    horizontalScrollState = tableScrollState,
                                    searchQuery = localSearchQuery,
                                    onSearchChange = { query ->
                                        localSearchQuery = query
                                        onSearchChange(query)
                                    },
                                    searchPlaceholder = "Search SKU or Item Name…",
                                    searchTestTag = "inventory_search_input",
                                    filteredCount = model.totalFilteredCount,
                                    totalCount = sortedAllItems.size,
                                    selectionMode = false,
                                    allSelected = false,
                                    onToggleSelectAll = {},
                                    showQuickCountAction = false,
                                    showColumnHeaders = displayedItems.isNotEmpty(),
                                    blindCountMode = model.blindCountMode,
                                    onOpenColumnPicker = { showColumnPicker = true },
                                )
                            }

                            if (displayedItems.isEmpty()) {
                                item(key = "empty_filtered_state", contentType = "empty_state") {
                                    EmptyInventoryCard(
                                        hasAnyItems = true,
                                        searchQuery = localSearchQuery,
                                        onClearSearch = {
                                            localSearchQuery = ""
                                            onSearchChange("")
                                        },
                                        onClearFilters = {
                                            localSearchQuery = ""
                                            onClearFilters()
                                        },
                                    )
                                }
                            } else {
                                itemsIndexed(
                                    items = displayedItems,
                                    key = { _, item -> item.id },
                                    contentType = { _, _ -> "erp_row" },
                                ) { index, item ->
                                    ErpDataTableRow(
                                        item = item,
                                        rowIndex = index,
                                        isLastRow = index == displayedItems.lastIndex,
                                        metrics = tableMetrics,
                                        horizontalScrollState = tableScrollState,
                                        selectionMode = false,
                                        isSelected = false,
                                        showQuickCountAction = false,
                                        blindCountMode = model.blindCountMode,
                                        rowTestTag = "inventory_item_${item.id}",
                                        onClick = { onInspectItem(item) },
                                        onLongClick = { onInspectItem(item) },
                                    )
                                }
                            }
                            if (model.hasMoreItems || model.isLoadingMore || model.isOfflineCacheEnd) {
                                item(key = "inventory_load_more", contentType = "pagination_footer") {
                                    PaginationFooterRow(
                                        shownCount = displayedItems.size,
                                        totalLoadedCount = model.totalFilteredCount,
                                        hasMoreItems = model.hasMoreItems,
                                        isLoadingMore = model.isLoadingMore,
                                        hasMoreLocal = model.hasMoreLocal,
                                        isOfflineCacheEnd = model.isOfflineCacheEnd,
                                        itemLabel = "SKUs",
                                        testTagPrefix = "inventory",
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
                        title = "Customize Inventory Columns",
                        allColumns = ErpItemColumn.entries,
                        visibleColumns = visibleColumns,
                        columnLabel = { it.label },
                        onColumnsChange = { updated ->
                            visibleColumns = updated
                            TableColumnPreferences.saveErpColumns(
                                context,
                                TableColumnScope.INVENTORY_MASTER,
                                updated,
                            )
                        },
                        onResetDefault = {
                            visibleColumns = TableColumnPreferences.defaultErpColumns
                            TableColumnPreferences.saveErpColumns(
                                context,
                                TableColumnScope.INVENTORY_MASTER,
                                visibleColumns,
                            )
                        },
                        onDismiss = { showColumnPicker = false },
                    )
                }

                if (showFilterSheet) {
                    InventoryFilterBottomSheet(
                        title = "Filter Inventory Master",
                        warehouses = model.warehouses,
                        categories = model.categories,
                        allSubCategoriesByCategory = model.subCategoriesByCategory,
                        allSubCategories = model.subCategories,
                        locations = model.locations,
                        initialWarehouseId = model.selectedWarehouseId,
                        initialCategory = model.selectedCategory,
                        initialSubCategory = model.selectedSubCategory,
                        initialLocation = model.selectedLocation,
                        initialAbcClass = model.selectedAbcClass,
                        showStockHealth = true,
                        initialStockHealth = model.stockFilter,
                        onDismiss = { showFilterSheet = false },
                        onApply = { whId, cat, subCat, loc, abcClass, health ->
                            onApplyFilters(whId, cat, subCat, loc, abcClass, health)
                        },
                        onClearAll = onClearFilters,
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyInventoryCard(
    hasAnyItems: Boolean,
    searchQuery: String = "",
    onClearSearch: () -> Unit = {},
    onClearFilters: () -> Unit,
) {
    if (hasAnyItems) {
        ErpEmptyState(
            icon = Icons.Rounded.SearchOff,
            title = if (searchQuery.isNotBlank()) {
                "No items match \"${searchQuery.trim()}\""
            } else {
                "No matching items"
            },
            subtitle = "Search by SKU code or item name, or reset active warehouse, category, or status filters.",
            actionLabel = "Reset Filters",
            onAction = onClearFilters,
            secondaryActionLabel = if (searchQuery.isNotBlank()) "Clear Search" else null,
            onSecondaryAction = if (searchQuery.isNotBlank()) onClearSearch else null,
            actionTestTag = "empty_state_action_button",
            secondaryActionTestTag = "empty_state_clear_search_button",
            modifier = Modifier.padding(top = 8.dp),
        )
    } else {
        ErpCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_empty_inventory),
                    contentDescription = "Empty inventory shelves illustration",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clip(ErpTokens.ButtonShape),
                )
                Text(
                    text = stringResource(R.string.empty_inventory_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.empty_inventory_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
