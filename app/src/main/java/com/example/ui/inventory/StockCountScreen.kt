package com.example.ui.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warehouse
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AbcPriorityClass
import com.example.data.model.CountVarianceStatus
import com.example.data.model.InventoryItem
import com.example.data.model.LocationCountBreakdown
import com.example.data.model.StockBatch
import com.example.data.model.Warehouse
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
import com.example.util.ErpItemColumn
import com.example.util.QuantityAndSortUtils.formatQty
import com.example.util.QuantityAndSortUtils.formatSignedQty
import com.example.util.QuantityAndSortUtils.isZeroQty
import com.example.util.QuantityAndSortUtils.parseDecimalOrNull
import com.example.util.QuantityAndSortUtils.roundQty3
import com.example.util.QuantityAndSortUtils.sanitizeDecimalInput
import com.example.util.TableColumnPreferences
import com.example.util.TableColumnScope

@Composable
fun varianceColors(status: CountVarianceStatus): Pair<Color, Color> = when (status) {
    CountVarianceStatus.MATCH -> EmeraldSoft to EmeraldSync
    CountVarianceStatus.SHORTAGE -> AmberShortageSoft to AmberShortage
    CountVarianceStatus.OVERAGE -> CrimsonSoft to CrimsonAlert
    CountVarianceStatus.UNCOUNTED -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
}

fun formatSignedVariance(variance: Double?): String = formatSignedQty(variance)

@Composable
fun VarianceStatusPill(
    status: CountVarianceStatus,
    variance: Double?,
    uom: String = "",
    modifier: Modifier = Modifier,
) {
    val (bg, fg) = varianceColors(status)
    val unitSuffix = if (uom.isNotBlank()) " $uom" else ""
    val label = when (status) {
        CountVarianceStatus.UNCOUNTED -> "Uncounted"
        CountVarianceStatus.MATCH -> "Match (0)"
        CountVarianceStatus.SHORTAGE -> "Short (${formatSignedVariance(variance)}$unitSuffix)"
        CountVarianceStatus.OVERAGE -> "Extra (${formatSignedVariance(variance)}$unitSuffix)"
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StockCountScreen(
    uiState: UiState<StockCountUiModel>,
    isMutating: Boolean,
    preselectedItemId: String? = null,
    onPreselectedItemConsumed: () -> Unit = {},
    onSearchChange: (String) -> Unit,
    onQuickStatusSelect: (QuickCountStatusFilter) -> Unit,
    onApplyFilters: (
        warehouseId: String?,
        category: String?,
        subCategory: String?,
        location: String?,
        abcClass: AbcPriorityClass?,
    ) -> Unit,
    onClearFilters: () -> Unit,
    onSavePhysicalCount: (
        item: InventoryItem,
        countedQty: Double?,
        goodCountQty: Double?,
        damagedCountQty: Double?,
        locationCounts: List<LocationCountBreakdown>,
        packageSummary: String,
        notes: String,
        onComplete: () -> Unit,
    ) -> Unit,
    onSaveBatch: (
        editingBatch: StockBatch?,
        item: InventoryItem,
        batchNumber: String,
        receivedDate: String,
        manufactureDate: String,
        expiryDate: String,
        quantity: Double,
        uom: String,
        packageSummary: String,
        notes: String,
        warehouseId: String,
        warehouseName: String,
        syncPhysicalCount: Boolean,
        onComplete: () -> Unit,
    ) -> Unit,
    onDeleteBatch: (batch: StockBatch, syncPhysicalCount: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var countingItemId by remember { mutableStateOf<String?>(null) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showColumnPicker by remember { mutableStateOf(false) }
    var visibleColumns by remember {
        mutableStateOf(TableColumnPreferences.loadErpColumns(context, TableColumnScope.STOCK_COUNT))
    }

    LaunchedEffect(preselectedItemId, uiState) {
        val targetId = preselectedItemId ?: return@LaunchedEffect
        val successModel = (uiState as? UiState.Success)?.data ?: return@LaunchedEffect
        if (successModel.allItems.any { it.id == targetId }) {
            countingItemId = targetId
            onPreselectedItemConsumed()
        }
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
                val horizontalPad = if (isCompact) 8.dp else 12.dp
                val sectionGap = if (isCompact) 6.dp else 8.dp
                val tableScrollState = rememberScrollState()

                var localSearchQuery by remember { mutableStateOf(model.searchQuery) }
                LaunchedEffect(model.searchQuery) {
                    if (localSearchQuery != model.searchQuery) {
                        localSearchQuery = model.searchQuery
                    }
                }

                val sortedAllItems = model.allItems
                val displayedItems = model.filteredItems

                BoxWithConstraints(
                    modifier = Modifier
                        .widthIn(max = 960.dp)
                        .fillMaxSize(),
                ) {
                    val tableMetrics = computeErpTableMetrics(
                        availableWidth = (maxWidth - (horizontalPad * 2)).coerceAtLeast(240.dp),
                        density = displayDensity,
                        selectionMode = false,
                        showQuickCountAction = true,
                        visibleColumns = visibleColumns,
                    )

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = horizontalPad, end = horizontalPad, top = 6.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.Top,
                    ) {
                        item(key = "count_summary_card", contentType = "summary_card") {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.24f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = sectionGap)
                                    .testTag("stock_count_summary_card"),
                            ) {
                                Column(
                                    modifier = Modifier.padding(if (isCompact) 8.dp else 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(if (isCompact) 6.dp else 8.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "PHYSICAL INVENTORY AUDIT",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Bold,
                                            )
                                            Text(
                                                text = "${model.countedSkus} of ${model.totalSkus} SKUs counted",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                        Surface(
                                            color = if (model.isSessionLocked) CrimsonSoft else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                                            shape = RoundedCornerShape(8.dp),
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            ) {
                                                if (model.isSessionLocked) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Lock,
                                                        contentDescription = null,
                                                        tint = CrimsonAlert,
                                                        modifier = Modifier.size(12.dp),
                                                    )
                                                }
                                                Text(
                                                    text = if (model.isSessionLocked) "Locked" else model.activeSessionTitle,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (model.isSessionLocked) CrimsonAlert else MaterialTheme.colorScheme.primary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }

                                    val progress = if (model.totalSkus > 0) {
                                        (model.countedSkus.toFloat() / model.totalSkus.toFloat()).coerceIn(0f, 1f)
                                    } else {
                                        0f
                                    }
                                    LinearProgressIndicator(
                                        progress = { progress },
                                        color = EmeraldSync,
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                            .clip(RoundedCornerShape(999.dp)),
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        AuditStatMiniChip(
                                            label = "Match (0)",
                                            count = model.matchedSkus,
                                            bg = EmeraldSoft,
                                            fg = EmeraldSync,
                                            modifier = Modifier.weight(1f),
                                        )
                                        AuditStatMiniChip(
                                            label = "Short (-)",
                                            count = model.shortageSkus,
                                            bg = AmberShortageSoft,
                                            fg = AmberShortage,
                                            modifier = Modifier.weight(1f),
                                        )
                                        AuditStatMiniChip(
                                            label = "Extra (+)",
                                            count = model.overageSkus,
                                            bg = CrimsonSoft,
                                            fg = CrimsonAlert,
                                            modifier = Modifier.weight(1f),
                                        )
                                        AuditStatMiniChip(
                                            label = "Pending",
                                            count = model.uncountedSkus,
                                            bg = MaterialTheme.colorScheme.surfaceVariant,
                                            fg = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }

                                    val maskSummaryBalances = model.blindCountMode && model.uncountedSkus > 0
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = if (maskSummaryBalances) {
                                                "ERP Closing: Hidden (Blind)"
                                            } else {
                                                "ERP Closing: ${formatQty(model.totalSystemUnits)}u"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = "Physical: ${formatQty(model.totalCountedUnits)}u",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        val netColor = when {
                                            maskSummaryBalances -> SlateCobalt
                                            model.countedSkus == 0 -> MaterialTheme.colorScheme.onSurfaceVariant
                                            isZeroQty(model.netVariance) -> EmeraldSync
                                            model.netVariance < 0.0 -> AmberShortage
                                            else -> CrimsonAlert
                                        }
                                        Text(
                                            text = when {
                                                maskSummaryBalances -> "Net Var: Blind"
                                                model.countedSkus == 0 -> "Net Var: —"
                                                else -> "Net Var: ${formatSignedVariance(model.netVariance)}"
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = netColor,
                                        )
                                    }
                                }
                            }
                        }

                        item(key = "count_compact_search_filter", contentType = "filter_bar") {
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
                            }.joinToString(" · ")

                            CompactFilterAndStatusBar(
                                quickStatusFilter = model.quickStatusFilter,
                                activeAdvancedFilterCount = model.activeAdvancedFilterCount,
                                activeFilterSummary = activeSummary,
                                filterButtonTestTag = "count_open_filter_sheet_button",
                                quickStatusTestTagPrefix = "count_filter",
                                onOpenFilterSheet = { showFilterSheet = true },
                                onQuickStatusSelect = onQuickStatusSelect,
                                onClearAllFilters = onClearFilters,
                                modifier = Modifier.padding(bottom = sectionGap),
                            )
                        }

                        if (model.allItems.isEmpty()) {
                            item(key = "count_empty", contentType = "empty_state") {
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(20.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.24f)),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.FactCheck,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(40.dp),
                                        )
                                        Text(
                                            text = "No inventory items synced yet",
                                            style = MaterialTheme.typography.titleMedium,
                                            textAlign = TextAlign.Center,
                                        )
                                        Text(
                                            text = "Master SKUs and ERP Closing Balances are synced automatically from your desktop Access database (sync.py).",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                }
                            }
                        } else {
                            stickyHeader(key = "count_table_header", contentType = "table_header") {
                                ErpDataTableHeader(
                                    metrics = tableMetrics,
                                    horizontalScrollState = tableScrollState,
                                    searchQuery = localSearchQuery,
                                    onSearchChange = { query ->
                                        localSearchQuery = query
                                        onSearchChange(query)
                                    },
                                    searchPlaceholder = "Search SKU or Item Name…",
                                    searchTestTag = "stock_count_search_input",
                                    filteredCount = displayedItems.size,
                                    totalCount = sortedAllItems.size,
                                    selectionMode = false,
                                    allSelected = false,
                                    onToggleSelectAll = {},
                                    showQuickCountAction = true,
                                    showColumnHeaders = displayedItems.isNotEmpty(),
                                    blindCountMode = model.blindCountMode,
                                    onOpenColumnPicker = { showColumnPicker = true },
                                )
                            }

                            if (displayedItems.isEmpty()) {
                                item(key = "count_empty_filtered", contentType = "empty_state") {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surface,
                                        shape = RoundedCornerShape(20.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.24f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 12.dp),
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(24.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.FactCheck,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(36.dp),
                                            )
                                            Text(
                                                text = if (localSearchQuery.isNotBlank()) {
                                                    "No items match \"${localSearchQuery.trim()}\""
                                                } else {
                                                    "No items match this count filter"
                                                },
                                                style = MaterialTheme.typography.titleMedium,
                                                textAlign = TextAlign.Center,
                                            )
                                            Text(
                                                text = "Search by SKU code or item name, or reset active status/warehouse filters.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                textAlign = TextAlign.Center,
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                if (localSearchQuery.isNotBlank()) {
                                                    OutlinedButton(
                                                        onClick = {
                                                            localSearchQuery = ""
                                                            onSearchChange("")
                                                        },
                                                    ) {
                                                        Text("Clear Search")
                                                    }
                                                }
                                                TextButton(
                                                    onClick = {
                                                        localSearchQuery = ""
                                                        onClearFilters()
                                                    },
                                                ) {
                                                    Text("Reset Filters")
                                                }
                                            }
                                        }
                                    }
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
                                        showQuickCountAction = true,
                                        blindCountMode = model.blindCountMode,
                                        rowTestTag = "stock_count_card_${item.id}",
                                        quickCountTestTag = "row_quick_count_${item.id}",
                                        onClick = { countingItemId = item.id },
                                        onQuickCountClick = { countingItemId = item.id },
                                    )
                                }
                            }
                        }
                    }
                }

                if (showColumnPicker) {
                    ColumnVisibilityDialog(
                        title = "Customize Stock Count Columns",
                        allColumns = ErpItemColumn.entries,
                        visibleColumns = visibleColumns,
                        columnLabel = { it.label },
                        onColumnsChange = { updated ->
                            visibleColumns = updated
                            TableColumnPreferences.saveErpColumns(
                                context,
                                TableColumnScope.STOCK_COUNT,
                                updated,
                            )
                        },
                        onResetDefault = {
                            visibleColumns = TableColumnPreferences.defaultErpColumns
                            TableColumnPreferences.saveErpColumns(
                                context,
                                TableColumnScope.STOCK_COUNT,
                                visibleColumns,
                            )
                        },
                        onDismiss = { showColumnPicker = false },
                    )
                }

                if (showFilterSheet) {
                    InventoryFilterBottomSheet(
                        title = "Filter Stock Count",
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
                        showStockHealth = false,
                        onDismiss = { showFilterSheet = false },
                        onApply = { whId, cat, subCat, loc, abcClass, _ ->
                            onApplyFilters(whId, cat, subCat, loc, abcClass)
                        },
                        onClearAll = onClearFilters,
                    )
                }

                val activeCountingItem = remember(countingItemId, sortedAllItems) {
                    countingItemId?.let { id ->
                        sortedAllItems.firstOrNull { it.id == id }
                    }
                }
                if (activeCountingItem != null) {
                    val activeBatches = remember(activeCountingItem.id, model.batchesByItemId) {
                        model.batchesByItemId[activeCountingItem.id].orEmpty()
                    }
                    StockCountSheet(
                        item = activeCountingItem,
                        batches = activeBatches,
                        warehouses = model.warehouses,
                        isSaving = isMutating,
                        blindCountMode = model.blindCountMode,
                        isSessionLocked = model.isSessionLocked,
                        activeSessionTitle = model.activeSessionTitle,
                        onDismiss = { countingItemId = null },
                        onSaveCount = { countedQty, goodQty, damagedQty, locationCounts, pkgSummary, notes, done ->
                            onSavePhysicalCount(
                                activeCountingItem,
                                countedQty,
                                goodQty,
                                damagedQty,
                                locationCounts,
                                pkgSummary,
                                notes,
                                done,
                            )
                        },
                        onSaveBatch = { editingBatch, targetItem, batchNumber, rcvdDate, mfgDate, expDate, qty, uom, pkgSummary, notes, whId, whName, syncCount, done ->
                            onSaveBatch(
                                editingBatch,
                                targetItem,
                                batchNumber,
                                rcvdDate,
                                mfgDate,
                                expDate,
                                qty,
                                uom,
                                pkgSummary,
                                notes,
                                whId,
                                whName,
                                syncCount,
                                done,
                            )
                        },
                        onDeleteBatch = onDeleteBatch,
                    )
                }
            }
        }
    }
}

@Composable
private fun AuditStatMiniChip(
    label: String,
    count: Int,
    bg: Color,
    fg: Color,
    modifier: Modifier = Modifier,
) {
    val isCompact = LocalDisplayDensity.current == DisplayDensity.COMPACT
    Surface(
        color = bg,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(vertical = if (isCompact) 5.dp else 8.dp, horizontal = 4.dp),
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = fg,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = fg,
                maxLines = 1,
            )
        }
    }
}

internal enum class SheetCountingMode(val label: String) {
    NORMAL("Normal Count"),
    BATCH_LOT("Batch / Lot System"),
    LOCATION_WISE("Location-Wise System"),
}

internal fun resolveSmartCountingMode(
    hasBatches: Boolean,
    hasLocations: Boolean,
): SheetCountingMode = when {
    hasBatches -> SheetCountingMode.BATCH_LOT
    hasLocations -> SheetCountingMode.LOCATION_WISE
    else -> SheetCountingMode.NORMAL
}

private data class LocationDraftRow(
    val key: Int,
    val locationName: String,
    val quantityText: String,
    val warehouseId: String,
    val warehouseName: String,
    val packageSummary: String = "",
    val showCalculator: Boolean = true,
    val calcClearSignal: Int = 0,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StockCountSheet(
    item: InventoryItem,
    batches: List<StockBatch>,
    warehouses: List<Warehouse>,
    isSaving: Boolean,
    blindCountMode: Boolean = false,
    isSessionLocked: Boolean = false,
    activeSessionTitle: String = "Continuous Stocktake",
    onDismiss: () -> Unit,
    onSaveCount: (
        countedQty: Double?,
        goodCountQty: Double?,
        damagedCountQty: Double?,
        locationCounts: List<LocationCountBreakdown>,
        packageSummary: String,
        notes: String,
        onComplete: () -> Unit,
    ) -> Unit,
    onSaveBatch: (
        editingBatch: StockBatch?,
        item: InventoryItem,
        batchNumber: String,
        receivedDate: String,
        manufactureDate: String,
        expiryDate: String,
        quantity: Double,
        uom: String,
        packageSummary: String,
        notes: String,
        warehouseId: String,
        warehouseName: String,
        syncPhysicalCount: Boolean,
        onComplete: () -> Unit,
    ) -> Unit,
    onDeleteBatch: (batch: StockBatch, syncPhysicalCount: Boolean) -> Unit,
) {
    var countingMode by remember(item.id) {
        mutableStateOf(
            resolveSmartCountingMode(
                hasBatches = batches.isNotEmpty(),
                hasLocations = item.locationCounts.isNotEmpty(),
            )
        )
    }
    var goodText by remember(item.id, item.physicalCountQty, item.goodCountQty, item.damagedCountQty) {
        mutableStateOf(item.effectiveGoodCountQty?.let { formatQty(it) }.orEmpty())
    }
    var damagedText by remember(item.id, item.physicalCountQty, item.goodCountQty, item.damagedCountQty) {
        mutableStateOf(if (item.isCounted) formatQty(item.effectiveDamagedCountQty ?: 0.0) else "0")
    }
    var justSavedReveal by remember(item.id) { mutableStateOf(false) }
    var normalPackageSummary by remember(item.id) { mutableStateOf(item.packageSummary) }
    var normalCalcClearSignal by remember(item.id) { mutableIntStateOf(0) }
    var notesText by remember(item.id) { mutableStateOf("") }
    var autoSumBatches by remember(item.id) { mutableStateOf(true) }
    var showBatchDialog by remember { mutableStateOf(false) }
    var editingBatch by remember { mutableStateOf<StockBatch?>(null) }
    var deletingBatch by remember { mutableStateOf<StockBatch?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var nextLocationKey by remember(item.id) { mutableIntStateOf(item.locationCounts.size + 1) }
    val locationRows = remember(item.id) {
        mutableStateListOf<LocationDraftRow>().apply {
            item.locationCounts.forEachIndexed { idx, loc ->
                add(
                    LocationDraftRow(
                        key = idx + 1,
                        locationName = loc.locationName,
                        quantityText = formatQty(loc.quantity),
                        warehouseId = loc.warehouseId,
                        warehouseName = loc.warehouseName,
                        packageSummary = loc.packageSummary,
                        showCalculator = false,
                    )
                )
            }
        }
    }
    val batchTotal = remember(batches) { roundQty3(batches.sumOf { it.quantity }) }
    val locationTotal by remember(item.id) {
        derivedStateOf { roundQty3(locationRows.sumOf { parseDecimalOrNull(it.quantityText) ?: 0.0 }) }
    }
    val warehouseTotals = remember(batches, item.warehouseName, item.uom) {
        batches.groupBy { it.warehouseName.ifBlank { item.warehouseName.ifBlank { "Unassigned" } } }
            .entries
            .map { (wh, lots) ->
                wh to roundQty3(lots.sumOf { it.quantity })
            }
            .sortedByDescending { it.second }
    }

    LaunchedEffect(item.physicalCountQty, item.goodCountQty, item.damagedCountQty) {
        if (item.physicalCountQty != null && !justSavedReveal) {
            goodText = item.effectiveGoodCountQty?.let { formatQty(it) }.orEmpty()
            damagedText = formatQty(item.effectiveDamagedCountQty ?: 0.0)
        }
    }

    val parsedGoodQty = parseDecimalOrNull(goodText)
    val parsedDamagedQty = parseDecimalOrNull(damagedText)
    val hasDamagedPositive = (parsedDamagedQty ?: 0.0) > 0.0
    val enteredQty: Double? = if (parsedGoodQty != null || hasDamagedPositive) {
        roundQty3((parsedGoodQty ?: 0.0) + (parsedDamagedQty ?: 0.0))
    } else {
        null
    }
    val resolvedGoodQty = roundQty3(parsedGoodQty ?: 0.0)
    val resolvedDamagedQty = roundQty3(parsedDamagedQty ?: 0.0)
    val hideSystemFigures = blindCountMode && !justSavedReveal

    val activeEffectiveQty: Double? = when (countingMode) {
        SheetCountingMode.LOCATION_WISE -> if (locationRows.isNotEmpty()) {
            roundQty3(locationTotal + resolvedDamagedQty)
        } else {
            enteredQty
        }
        else -> enteredQty
    }
    val liveVariance = activeEffectiveQty?.let { roundQty3(it - item.inStockQty) }
    val liveStatus = when {
        liveVariance == null -> CountVarianceStatus.UNCOUNTED
        isZeroQty(liveVariance) -> CountVarianceStatus.MATCH
        liveVariance < 0.0 -> CountVarianceStatus.SHORTAGE
        else -> CountVarianceStatus.OVERAGE
    }
    val (varBg, varFg) = varianceColors(liveStatus)

    val hasIncompleteLocation = locationRows.any { row ->
        row.locationName.isBlank() &&
            (row.quantityText.isNotBlank() || row.warehouseId != item.warehouseId)
    }

    val isCompactSheet = LocalDisplayDensity.current == DisplayDensity.COMPACT
    ModalBottomSheet(
        onDismissRequest = { if (!isSaving) onDismiss() },
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = if (isCompactSheet) 12.dp else 18.dp)
                .padding(bottom = if (isCompactSheet) 20.dp else 26.dp),
            verticalArrangement = Arrangement.spacedBy(if (isCompactSheet) 8.dp else 12.dp),
        ) {
            // Compact Title Bar (SKU + Item Name + UOM + ERP Closing Balance unless Blind Count Mode)
            val resolvedUom = item.uom.ifBlank { "pcs" }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("stock_count_sheet_title_bar"),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f),
                            shape = RoundedCornerShape(6.dp),
                        ) {
                            Text(
                                text = item.sku.ifBlank { "—" },
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(6.dp),
                        ) {
                            Text(
                                text = resolvedUom,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (hideSystemFigures) {
                    Surface(
                        color = SlateMist,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("blind_mode_active_banner"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VisibilityOff,
                                contentDescription = "Blind Count Mode",
                                tint = SlateCobalt,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = "Blind Mode",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = SlateCobalt,
                            )
                        }
                    }
                } else {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("sheet_erp_closing_badge"),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.End,
                        ) {
                            Text(
                                text = "ERP Bal.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "${formatQty(item.inStockQty)} $resolvedUom",
                                style = MaterialTheme.typography.titleSmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }

            if (isSessionLocked) {
                Surface(
                    color = CrimsonSoft,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sheet_session_locked_banner"),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "Session locked",
                            tint = CrimsonAlert,
                            modifier = Modifier.size(20.dp),
                        )
                        Column {
                            Text(
                                text = "SESSION LOCKED · $activeSessionTitle",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = CrimsonAlert,
                            )
                            Text(
                                text = "Physical counts are finalized and read-only. Unlock or start a new session to edit.",
                                style = MaterialTheme.typography.bodySmall,
                                color = CrimsonAlert,
                            )
                        }
                    }
                }
            }

            if (justSavedReveal) {
                Surface(
                    color = varBg,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, varFg.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("blind_reconciliation_reveal_card"),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "COUNT SAVED · RECONCILIATION REVEALED",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = varFg,
                            )
                            VarianceStatusPill(
                                status = liveStatus,
                                variance = liveVariance,
                                uom = item.uom,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                Text(
                                    text = "ERP Closing",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = varFg.copy(alpha = 0.8f),
                                )
                                Text(
                                    text = "${formatQty(item.inStockQty)} ${item.uom}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = varFg,
                                )
                            }
                            Column {
                                Text(
                                    text = "Physical Count",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = varFg.copy(alpha = 0.8f),
                                )
                                Text(
                                    text = "${formatQty(activeEffectiveQty ?: 0.0)} ${item.uom}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = varFg,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "Good / Damaged",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = varFg.copy(alpha = 0.8f),
                                )
                                Text(
                                    text = "${formatQty(resolvedGoodQty)} / ${formatQty(resolvedDamagedQty)}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    color = varFg,
                                )
                            }
                        }
                        Button(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("blind_reveal_done_button"),
                        ) {
                            Text("Done & Close")
                        }
                    }
                }
            }

            // Counting Mode Dropdown: shows ONLY the selected counting system
            val countingModeOptions = remember(batches.size, locationRows.size) {
                SheetCountingMode.entries.map { mode ->
                    val subtitle = when (mode) {
                        SheetCountingMode.NORMAL -> "Good / Damaged units + Package Calculator"
                        SheetCountingMode.BATCH_LOT -> "Track batch lots & expiry dates (${batches.size} lots)"
                        SheetCountingMode.LOCATION_WISE -> "Split counts by warehouse & rack (${locationRows.size} rows)"
                    }
                    DropdownOption(value = mode, label = mode.label, subtitle = subtitle)
                }
            }
            SearchableDropdownField(
                label = "Counting Mode",
                selectedLabel = countingMode.label,
                options = countingModeOptions,
                selectedValue = countingMode,
                onSelect = { countingMode = it },
                enableSearch = false,
                fieldTestTag = "stock_count_mode_dropdown",
            )

            when (countingMode) {
                SheetCountingMode.NORMAL -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = goodText,
                            onValueChange = { input ->
                                sanitizeDecimalInput(input, maxWholeDigits = 9, maxDecimals = 3)?.let {
                                    goodText = it
                                    normalPackageSummary = ""
                                    normalCalcClearSignal++
                                }
                            },
                            enabled = !isSessionLocked && !isSaving,
                            label = { Text("Good / Usable (${item.uom})") },
                            placeholder = { Text("0.000") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier
                                .weight(1.15f)
                                .testTag("good_count_input"),
                        )
                        OutlinedTextField(
                            value = damagedText,
                            onValueChange = { input ->
                                sanitizeDecimalInput(input, maxWholeDigits = 9, maxDecimals = 3)?.let {
                                    damagedText = it
                                }
                            },
                            enabled = !isSessionLocked && !isSaving,
                            label = { Text("Damaged / Hold") },
                            placeholder = { Text("0") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier
                                .weight(0.95f)
                                .testTag("damaged_count_input"),
                        )
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("total_physical_count_banner"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "TOTAL PHYSICAL COUNT (GOOD + DAMAGED)",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = if (enteredQty == null) {
                                        "Enter Good or Damaged qty or calculate packages"
                                    } else {
                                        "${formatQty(resolvedGoodQty)} good + ${formatQty(resolvedDamagedQty)} damaged"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                )
                            }
                            Text(
                                text = enteredQty?.let { "${formatQty(it)} ${item.uom}" } ?: "—",
                                style = MaterialTheme.typography.titleLarge,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    if (!isSessionLocked) {
                        PackageMultiplierCalculator(
                            itemKey = "normal_${item.id}",
                            itemUom = item.uom.ifBlank { "pcs" },
                            defaultUnitsPerPkg = item.qtyOfPkg,
                            existingSummary = item.packageSummary,
                            compact = false,
                            clearSignal = normalCalcClearSignal,
                            testTagPrefix = "normal_pkg_calc",
                            onCalculatedChange = { total, pkgSummary ->
                                goodText = formatQty(total)
                                normalPackageSummary = pkgSummary
                            },
                            onPackageSummaryCleared = {
                                normalPackageSummary = ""
                            },
                        )
                    }

                    OutlinedTextField(
                        value = notesText,
                        onValueChange = { if (it.length <= 300) notesText = it },
                        enabled = !isSessionLocked && !isSaving,
                        label = { Text("Audit Notes (optional)") },
                        placeholder = { Text("e.g., Floor recount verified by warehouse team") },
                        maxLines = 2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("count_notes_input"),
                    )

                    if (!isSessionLocked && (!hideSystemFigures || locationRows.isNotEmpty() || batches.isNotEmpty())) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (!hideSystemFigures) {
                                AssistChip(
                                    onClick = {
                                        goodText = formatQty(item.inStockQty)
                                        damagedText = "0"
                                        normalPackageSummary = ""
                                        normalCalcClearSignal++
                                    },
                                    label = { Text("Match Closing (${formatQty(item.inStockQty)})") },
                                    modifier = Modifier.testTag("match_closing_chip"),
                                )
                            }
                            if (locationRows.isNotEmpty()) {
                                AssistChip(
                                    onClick = {
                                        goodText = formatQty(locationTotal)
                                        normalPackageSummary = ""
                                        normalCalcClearSignal++
                                    },
                                    label = { Text("Use Location Sum (${formatQty(locationTotal)})") },
                                    modifier = Modifier.testTag("use_location_sum_button"),
                                )
                            }
                            if (batches.isNotEmpty()) {
                                AssistChip(
                                    onClick = {
                                        goodText = formatQty(batchTotal)
                                        normalPackageSummary = ""
                                        normalCalcClearSignal++
                                    },
                                    label = { Text("Use Batch Sum (${formatQty(batchTotal)})") },
                                    modifier = Modifier.testTag("use_batch_sum_button"),
                                )
                            }
                        }
                    }

                    if (!hideSystemFigures) {
                        LiveVarianceBannerCard(
                            liveStatus = liveStatus,
                            liveVariance = liveVariance,
                            uom = item.uom,
                            varBg = varBg,
                            varFg = varFg,
                        )
                    }

                    CountSheetActionRow(
                        item = item,
                        isSessionLocked = isSessionLocked,
                        isSaving = isSaving,
                        canSave = enteredQty != null && !hasIncompleteLocation,
                        onClear = { showClearConfirm = true },
                        onDismiss = onDismiss,
                        onSave = {
                            val cleanedLocations = locationRows
                                .filter { it.locationName.trim().isNotBlank() }
                                .map { row ->
                                    LocationCountBreakdown(
                                        locationName = row.locationName.trim(),
                                        warehouseId = row.warehouseId,
                                        warehouseName = row.warehouseName,
                                        quantity = parseDecimalOrNull(row.quantityText) ?: 0.0,
                                        uom = item.uom.ifBlank { "pcs" },
                                        packageSummary = row.packageSummary.trim(),
                                    )
                                }
                            onSaveCount(
                                enteredQty,
                                if (enteredQty != null) resolvedGoodQty else null,
                                if (enteredQty != null) resolvedDamagedQty else null,
                                cleanedLocations,
                                normalPackageSummary,
                                notesText.trim(),
                            ) {
                                if (blindCountMode) {
                                    justSavedReveal = true
                                } else {
                                    onDismiss()
                                }
                            }
                        },
                    )
                }

                SheetCountingMode.BATCH_LOT -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Science,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Column {
                                Text(
                                    text = "BATCHES & LOTS (${batches.size})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "Lot sum across depots: ${formatQty(batchTotal)} ${item.uom}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        FilledTonalButton(
                            onClick = {
                                editingBatch = null
                                showBatchDialog = true
                            },
                            enabled = !isSessionLocked && !isSaving,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("count_add_batch_button"),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Add Batch")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Auto-sum batches -> Physical Count",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = "Totals all warehouse lots into Physical Count & logs Count History automatically",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = autoSumBatches,
                            enabled = !isSessionLocked && !isSaving,
                            onCheckedChange = { autoSumBatches = it },
                            modifier = Modifier.testTag("auto_sum_batches_switch"),
                        )
                    }

                    if (batches.isEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "No lots counted yet. Tap \"Add Batch\" to assign quantities across warehouses, batch numbers, and manufacture/expiry dates.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    } else {
                        CompactItemBatchesTable(
                            batches = batches,
                            itemUom = item.uom,
                            isReadOnly = isSessionLocked || isSaving,
                            onEditBatch = { lot ->
                                editingBatch = lot
                                showBatchDialog = true
                            },
                            onDeleteBatch = { lot ->
                                deletingBatch = lot
                            },
                        )
                    }

                    if (warehouseTotals.isNotEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Warehouse,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = "WAREHOUSE BREAKDOWN",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                warehouseTotals.forEach { (whName, whQty) ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = whName,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                        )
                                        Text(
                                            text = "${formatQty(whQty)} ${item.uom}",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !isSaving,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp),
                    ) {
                        Text("Done & Close")
                    }
                }

                SheetCountingMode.LOCATION_WISE -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LocationOn,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Column {
                                Text(
                                    text = "LOCATION-WISE COUNT (${locationRows.size})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = if (locationRows.isEmpty()) {
                                        "Split count across multiple racks, zones, or bays"
                                    } else {
                                        "Location Sum: ${formatQty(locationTotal)} ${item.uom} -> Physical Count"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        FilledTonalButton(
                            onClick = {
                                locationRows.add(
                                    LocationDraftRow(
                                        key = nextLocationKey++,
                                        locationName = "",
                                        quantityText = "",
                                        warehouseId = item.warehouseId,
                                        warehouseName = item.warehouseName,
                                        packageSummary = "",
                                        showCalculator = true,
                                    )
                                )
                            },
                            enabled = !isSessionLocked && !isSaving,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("add_location_count_button"),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Add Location")
                        }
                    }

                    if (locationRows.isEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "Tap \"Add Location\" to enter quantities per rack, bin, or depot with the package multiplier.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    } else {
                        val warehouseDropdownOptions = remember(warehouses) {
                            listOf(DropdownOption(value = "", label = "Unassigned Depot")) +
                                warehouses.map { wh ->
                                    DropdownOption(
                                        value = wh.id,
                                        label = "${wh.code} · ${wh.name}",
                                        subtitle = wh.location,
                                    )
                                }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            locationRows.forEachIndexed { idx, row ->
                                key(row.key) {
                                    val rowMissingName = row.locationName.isBlank() &&
                                        (row.quantityText.isNotBlank() || row.warehouseId != item.warehouseId)
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(
                                            width = 1.dp,
                                            color = if (rowMissingName) {
                                                MaterialTheme.colorScheme.error.copy(alpha = 0.65f)
                                            } else {
                                                MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                                            },
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("location_row_$idx"),
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                OutlinedTextField(
                                                    value = row.locationName,
                                                    onValueChange = { input ->
                                                        if (input.length <= 60) {
                                                            locationRows[idx] = locationRows[idx].copy(locationName = input)
                                                        }
                                                    },
                                                    enabled = !isSessionLocked && !isSaving,
                                                    isError = rowMissingName,
                                                    supportingText = if (rowMissingName) {
                                                        { Text("Enter rack/zone name or remove row") }
                                                    } else {
                                                        null
                                                    },
                                                    label = { Text("Location / Rack") },
                                                    placeholder = { Text("e.g., Rack A1") },
                                                    singleLine = true,
                                                    modifier = Modifier
                                                        .weight(1.25f)
                                                        .testTag("location_name_input_$idx"),
                                                )
                                                OutlinedTextField(
                                                    value = row.quantityText,
                                                    onValueChange = { input ->
                                                        sanitizeDecimalInput(input, maxWholeDigits = 9, maxDecimals = 3)?.let { clean ->
                                                            val current = locationRows[idx]
                                                            locationRows[idx] = current.copy(
                                                                quantityText = clean,
                                                                packageSummary = "",
                                                                calcClearSignal = current.calcClearSignal + 1,
                                                            )
                                                            val newSum = roundQty3(
                                                                locationRows.sumOf {
                                                                    parseDecimalOrNull(it.quantityText) ?: 0.0
                                                                }
                                                            )
                                                            goodText = formatQty(newSum)
                                                            normalPackageSummary = ""
                                                            normalCalcClearSignal++
                                                        }
                                                    },
                                                    enabled = !isSessionLocked && !isSaving,
                                                    label = { Text("Qty (${item.uom})") },
                                                    placeholder = { Text("0.000") },
                                                    singleLine = true,
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                    modifier = Modifier
                                                        .weight(0.9f)
                                                        .testTag("location_qty_input_$idx"),
                                                )
                                                IconButton(
                                                    onClick = {
                                                        locationRows.removeAt(idx)
                                                        if (locationRows.isNotEmpty()) {
                                                            val newSum = roundQty3(
                                                                locationRows.sumOf {
                                                                    parseDecimalOrNull(it.quantityText) ?: 0.0
                                                                }
                                                            )
                                                            goodText = formatQty(newSum)
                                                            normalPackageSummary = ""
                                                            normalCalcClearSignal++
                                                        }
                                                    },
                                                    enabled = !isSessionLocked && !isSaving,
                                                    modifier = Modifier.testTag("remove_location_row_$idx"),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.DeleteOutline,
                                                        contentDescription = "Remove location",
                                                        tint = MaterialTheme.colorScheme.error,
                                                    )
                                                }
                                            }

                                            if (warehouses.isNotEmpty()) {
                                                val currentWhLabel = warehouses.firstOrNull { it.id == row.warehouseId }
                                                    ?.let { "${it.code} · ${it.name}" }
                                                    ?: row.warehouseName.ifBlank { "Unassigned Depot" }
                                                SearchableDropdownField(
                                                    label = "Warehouse / Depot",
                                                    selectedLabel = currentWhLabel,
                                                    options = warehouseDropdownOptions,
                                                    selectedValue = row.warehouseId,
                                                    onSelect = { chosenId ->
                                                        val chosenWh = warehouses.firstOrNull { it.id == chosenId }
                                                        locationRows[idx] = locationRows[idx].copy(
                                                            warehouseId = chosenId,
                                                            warehouseName = chosenWh?.name.orEmpty(),
                                                        )
                                                    },
                                                    leadingIcon = Icons.Rounded.Warehouse,
                                                    enabled = !isSessionLocked && !isSaving,
                                                    enableSearch = warehouses.size > 4,
                                                    fieldTestTag = "location_warehouse_dropdown_$idx",
                                                )
                                            }

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                OutlinedButton(
                                                    onClick = {
                                                        val current = locationRows[idx]
                                                        locationRows[idx] = current.copy(showCalculator = !current.showCalculator)
                                                    },
                                                    shape = RoundedCornerShape(10.dp),
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                    modifier = Modifier.testTag("location_pkg_toggle_$idx"),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Calculate,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = if (row.showCalculator) "Hide Pkg Calc" else "Pkg Calc",
                                                        style = MaterialTheme.typography.labelSmall,
                                                    )
                                                }
                                            }

                                            if (row.packageSummary.isNotBlank() && !row.showCalculator) {
                                                Surface(
                                                    color = EmeraldSoft,
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier.fillMaxWidth(),
                                                ) {
                                                    Text(
                                                        text = row.packageSummary,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontFamily = JetBrainsMonoFontFamily,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = EmeraldSync,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                    )
                                                }
                                            }

                                            if (row.showCalculator && !isSessionLocked) {
                                                PackageMultiplierCalculator(
                                                    itemKey = "loc_${item.id}_${row.key}",
                                                    itemUom = item.uom.ifBlank { "pcs" },
                                                    defaultUnitsPerPkg = item.qtyOfPkg,
                                                    existingSummary = row.packageSummary,
                                                    compact = true,
                                                    clearSignal = row.calcClearSignal,
                                                    maxSummaryLength = 160,
                                                    testTagPrefix = "loc_pkg_calc_$idx",
                                                    onCalculatedChange = { total, pkgSummary ->
                                                        val current = locationRows[idx]
                                                        locationRows[idx] = current.copy(
                                                            quantityText = formatQty(total),
                                                            packageSummary = pkgSummary,
                                                        )
                                                        val newSum = roundQty3(
                                                            locationRows.sumOf {
                                                                parseDecimalOrNull(it.quantityText) ?: 0.0
                                                            }
                                                        )
                                                        goodText = formatQty(newSum)
                                                        normalPackageSummary = ""
                                                        normalCalcClearSignal++
                                                    },
                                                    onPackageSummaryCleared = {
                                                        locationRows[idx] = locationRows[idx].copy(packageSummary = "")
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (hasIncompleteLocation) {
                                Text(
                                    text = "Name every location row that has a quantity or remove blank rows before saving.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = notesText,
                        onValueChange = { if (it.length <= 300) notesText = it },
                        enabled = !isSessionLocked && !isSaving,
                        label = { Text("Audit Notes (optional)") },
                        placeholder = { Text("e.g., Location breakdown verified") },
                        maxLines = 2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("count_notes_input"),
                    )

                    if (!hideSystemFigures) {
                        LiveVarianceBannerCard(
                            liveStatus = liveStatus,
                            liveVariance = liveVariance,
                            uom = item.uom,
                            varBg = varBg,
                            varFg = varFg,
                        )
                    }

                    CountSheetActionRow(
                        item = item,
                        isSessionLocked = isSessionLocked,
                        isSaving = isSaving,
                        canSave = activeEffectiveQty != null && !hasIncompleteLocation,
                        onClear = { showClearConfirm = true },
                        onDismiss = onDismiss,
                        onSave = {
                            val cleanedLocations = locationRows
                                .filter { it.locationName.trim().isNotBlank() }
                                .map { row ->
                                    LocationCountBreakdown(
                                        locationName = row.locationName.trim(),
                                        warehouseId = row.warehouseId,
                                        warehouseName = row.warehouseName,
                                        quantity = parseDecimalOrNull(row.quantityText) ?: 0.0,
                                        uom = item.uom.ifBlank { "pcs" },
                                        packageSummary = row.packageSummary.trim(),
                                    )
                                }
                            val finalGoodQty = if (locationRows.isNotEmpty()) locationTotal else resolvedGoodQty
                            val finalTotalQty = roundQty3(finalGoodQty + resolvedDamagedQty)
                            onSaveCount(
                                finalTotalQty,
                                finalGoodQty,
                                resolvedDamagedQty,
                                cleanedLocations,
                                normalPackageSummary,
                                notesText.trim(),
                            ) {
                                if (blindCountMode) {
                                    justSavedReveal = true
                                } else {
                                    onDismiss()
                                }
                            }
                        },
                    )
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { if (!isSaving) showClearConfirm = false },
            title = { Text("Clear count for ${item.sku}?") },
            text = {
                Text("This resets Physical Count and removes location-wise counts for ${item.name} until recounted. Existing Count History snapshots remain preserved.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirm = false
                        onSaveCount(null, null, null, emptyList(), "", notesText.trim()) {
                            onDismiss()
                        }
                    },
                    enabled = !isSaving,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_clear_physical_count_button"),
                ) {
                    Text("Clear Count")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearConfirm = false },
                    enabled = !isSaving,
                ) {
                    Text("Keep")
                }
            },
        )
    }

    if (showBatchDialog) {
        BatchFormDialog(
            editingBatch = editingBatch,
            availableItems = listOf(item),
            preselectedItem = item,
            warehouses = warehouses,
            isSaving = isSaving,
            onDismiss = {
                showBatchDialog = false
                editingBatch = null
            },
            onSave = { targetItem, batchNo, rcvdDate, mfgDate, expDate, qty, uom, pkgSummary, notes, whId, whName ->
                onSaveBatch(
                    editingBatch,
                    targetItem,
                    batchNo,
                    rcvdDate,
                    mfgDate,
                    expDate,
                    qty,
                    uom,
                    pkgSummary,
                    notes,
                    whId,
                    whName,
                    autoSumBatches,
                ) {
                    showBatchDialog = false
                    editingBatch = null
                }
            },
        )
    }

    deletingBatch?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingBatch = null },
            title = { Text("Delete batch ${target.batchNumber}?") },
            text = {
                Text(
                    if (autoSumBatches) {
                        "Removes lot ${target.batchNumber} (${formatQty(target.quantity)} ${target.uom}) and recalculates Physical Count."
                    } else {
                        "Removes lot ${target.batchNumber} (${formatQty(target.quantity)} ${target.uom})."
                    },
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteBatch(target, autoSumBatches)
                        deletingBatch = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingBatch = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun LiveVarianceBannerCard(
    liveStatus: CountVarianceStatus,
    liveVariance: Double?,
    uom: String,
    varBg: Color,
    varFg: Color,
) {
    Surface(
        color = varBg,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = when (liveStatus) {
                        CountVarianceStatus.MATCH -> Icons.Rounded.CheckCircle
                        CountVarianceStatus.SHORTAGE, CountVarianceStatus.OVERAGE -> Icons.Rounded.WarningAmber
                        CountVarianceStatus.UNCOUNTED -> Icons.AutoMirrored.Rounded.FactCheck
                    },
                    contentDescription = null,
                    tint = varFg,
                    modifier = Modifier.size(20.dp),
                )
                Column {
                    Text(
                        text = when (liveStatus) {
                            CountVarianceStatus.MATCH -> "MATCH (0)"
                            CountVarianceStatus.SHORTAGE -> "SHORT / MINUS (-)"
                            CountVarianceStatus.OVERAGE -> "EXTRA / PLUS (+)"
                            CountVarianceStatus.UNCOUNTED -> "VARIANCE (COUNT - CLOSING)"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = varFg,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = when (liveStatus) {
                            CountVarianceStatus.MATCH -> "Exact match with ERP closing balance"
                            CountVarianceStatus.SHORTAGE -> "Short by ${formatQty(-(liveVariance ?: 0.0))} $uom vs Access closing"
                            CountVarianceStatus.OVERAGE -> "Extra +${formatQty(liveVariance ?: 0.0)} $uom above Access closing"
                            CountVarianceStatus.UNCOUNTED -> "Enter count or location quantities above"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = varFg,
                    )
                }
            }
            Text(
                text = formatSignedVariance(liveVariance),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = varFg,
            )
        }
    }
}

@Composable
private fun CountSheetActionRow(
    item: InventoryItem,
    isSessionLocked: Boolean,
    isSaving: Boolean,
    canSave: Boolean,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
) {
    val actionHeight = if (LocalDisplayDensity.current == DisplayDensity.COMPACT) 40.dp else 44.dp
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (item.isCounted && !isSessionLocked) {
            TextButton(
                onClick = onClear,
                enabled = !isSaving,
                modifier = Modifier
                    .height(actionHeight)
                    .testTag("clear_physical_count_button"),
            ) {
                Text("Clear", color = MaterialTheme.colorScheme.error)
            }
        }
        OutlinedButton(
            onClick = onDismiss,
            enabled = !isSaving,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .weight(1f)
                .height(actionHeight),
        ) {
            Text(if (isSessionLocked) "Close" else "Cancel")
        }
        if (!isSessionLocked) {
            Button(
                onClick = onSave,
                enabled = !isSaving && canSave,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .weight(1.3f)
                    .height(actionHeight)
                    .testTag("save_physical_count_button"),
            ) {
                Text(if (isSaving) "Saving…" else "Save & Log")
            }
        }
    }
}
