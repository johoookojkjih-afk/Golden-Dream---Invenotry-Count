package com.example.ui.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.VerifiedUser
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.AbcPriorityClass
import com.example.data.model.CountVarianceStatus
import com.example.data.model.InventoryItem
import com.example.data.model.LocationCountBreakdown
import com.example.data.model.StockBatch
import com.example.data.model.VarianceReasonCode
import com.example.data.model.Warehouse
import com.example.data.model.Workspace
import com.example.ui.theme.DisplayDensity
import com.example.ui.theme.ErpCard
import com.example.ui.theme.ErpDangerButton
import com.example.ui.theme.ErpPrimaryButton
import com.example.ui.theme.ErpSecondaryButton
import com.example.ui.theme.ErpTokens
import com.example.ui.theme.LocalDisplayDensity
import com.example.ui.theme.LocalErpSemanticColors
import com.example.ui.theme.erpSoftCardShadow
import com.example.ui.theme.rememberErpLayoutMetrics
import com.example.ui.theme.tabularMono
import com.example.util.AuditAndMergeUtils.computeVariancePct
import com.example.util.AuditAndMergeUtils.formatRecentTeammateCountBanner
import com.example.util.ErpItemColumn
import com.example.util.QuantityAndSortUtils.computeAggregateAverageSummary
import com.example.util.QuantityAndSortUtils.formatDisplayQty
import com.example.util.QuantityAndSortUtils.formatQty
import com.example.util.QuantityAndSortUtils.formatSignedDisplayQty
import com.example.util.QuantityAndSortUtils.isZeroQty
import com.example.util.QuantityAndSortUtils.mergeFacilityLocations
import com.example.util.QuantityAndSortUtils.parseDecimalOrNull
import com.example.util.QuantityAndSortUtils.roundQty3
import com.example.util.QuantityAndSortUtils.sanitizeDecimalInput
import com.example.util.TableColumnPreferences
import com.example.util.TableColumnScope
import kotlinx.coroutines.delay

@Composable
fun varianceColors(status: CountVarianceStatus): Pair<Color, Color> {
    val semantic = LocalErpSemanticColors.current
    return when (status) {
        CountVarianceStatus.MATCH -> semantic.matchBg to semantic.matchFg
        CountVarianceStatus.SHORTAGE -> semantic.shortBg to semantic.shortFg
        CountVarianceStatus.OVERAGE -> semantic.overageBg to semantic.overageFg
        CountVarianceStatus.UNCOUNTED -> semantic.pendingBg to semantic.pendingFg
    }
}

fun formatSignedVariance(variance: Double?): String = formatSignedDisplayQty(variance)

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
            style = MaterialTheme.typography.labelSmall.tabularMono(),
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
    auditCheckRequestTrigger: Int = 0,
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
        initialLocationCounts: List<LocationCountBreakdown>,
        initialDamagedCountQty: Double?,
        packageSummary: String,
        varianceReason: String,
        notes: String,
        onComplete: () -> Unit,
    ) -> Unit,
    onUpdateVarianceReason: (item: InventoryItem, reason: String) -> Unit = { _, _ -> },
    onVerifyRecount: (item: InventoryItem, onComplete: () -> Unit) -> Unit = { _, done -> done() },
    onBulkConfirmZero: (items: List<InventoryItem>, onComplete: () -> Unit) -> Unit = { _, done -> done() },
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
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    onLoadMore: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var countingItemId by remember { mutableStateOf<String?>(null) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showColumnPicker by remember { mutableStateOf(false) }
    var showAuditReadinessDialog by remember { mutableStateOf(false) }
    var visibleColumns by remember {
        mutableStateOf(TableColumnPreferences.loadErpColumns(context, TableColumnScope.STOCK_COUNT))
    }

    LaunchedEffect(auditCheckRequestTrigger) {
        if (auditCheckRequestTrigger > 0) {
            showAuditReadinessDialog = true
        }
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
                val layout = rememberErpLayoutMetrics()
                val semantic = LocalErpSemanticColors.current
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

                val sortedAllItems = model.allItems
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
                            showQuickCountAction = true,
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
                            item(key = "count_aux_sync_error", contentType = "sync_error_banner") {
                                AuxiliarySyncErrorBanner(
                                    warehousesError = model.warehousesError,
                                    batchesError = model.batchesError,
                                    onRetry = onRefresh,
                                    modifier = Modifier.padding(bottom = sectionGap),
                                )
                            }
                        }

                        item(key = "count_summary_card", contentType = "summary_card") {
                            ErpCard(
                                contentPadding = PaddingValues(layout.cardPad),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = sectionGap)
                                    .testTag("stock_count_summary_card"),
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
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
                                                style = MaterialTheme.typography.titleMedium.tabularMono(),
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            FlashlightTorchIconButton(
                                                testTag = "stock_count_header_torch_button",
                                            )
                                            Column(
                                                horizontalAlignment = Alignment.End,
                                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                Surface(
                                                    color = if (model.isSessionLocked) semantic.overageBg else semantic.infoBg,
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
                                                                tint = semantic.overageFg,
                                                                modifier = Modifier.size(12.dp),
                                                            )
                                                        }
                                                        Text(
                                                            text = if (model.isSessionLocked) "Locked" else model.activeSessionTitle,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = if (model.isSessionLocked) semantic.overageFg else semantic.infoFg,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                }
                                                val report = model.auditReadinessReport
                                                Box(
                                                    contentAlignment = Alignment.CenterEnd,
                                                    modifier = Modifier
                                                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .clickable { showAuditReadinessDialog = true }
                                                        .testTag("stock_count_audit_check_button"),
                                                ) {
                                                    Surface(
                                                        color = if (report.isReadyToLock) semantic.matchBg else semantic.overageBg,
                                                        shape = RoundedCornerShape(8.dp),
                                                        border = BorderStroke(
                                                            1.dp,
                                                            if (report.isReadyToLock) {
                                                                semantic.matchFg.copy(alpha = 0.35f)
                                                            } else {
                                                                semantic.overageFg.copy(alpha = 0.35f)
                                                            },
                                                        ),
                                                    ) {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.AutoMirrored.Rounded.FactCheck,
                                                                contentDescription = "Open Pre-Lock Audit Check",
                                                                tint = if (report.isReadyToLock) semantic.matchFg else semantic.overageFg,
                                                                modifier = Modifier.size(13.dp),
                                                            )
                                                            Text(
                                                                text = "Audit Check",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                fontWeight = FontWeight.Bold,
                                                                color = if (report.isReadyToLock) semantic.matchFg else semantic.overageFg,
                                                                maxLines = 1,
                                                            )
                                                        }
                                                    }
                                                }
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
                                        color = semantic.matchFg,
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
                                            bg = semantic.matchBg,
                                            fg = semantic.matchFg,
                                            modifier = Modifier.weight(1f),
                                        )
                                        AuditStatMiniChip(
                                            label = "Short (-)",
                                            count = model.shortageSkus,
                                            bg = semantic.shortBg,
                                            fg = semantic.shortFg,
                                            modifier = Modifier.weight(1f),
                                        )
                                        AuditStatMiniChip(
                                            label = "Extra (+)",
                                            count = model.overageSkus,
                                            bg = semantic.overageBg,
                                            fg = semantic.overageFg,
                                            modifier = Modifier.weight(1f),
                                        )
                                        AuditStatMiniChip(
                                            label = "Pending",
                                            count = model.uncountedSkus,
                                            bg = semantic.pendingBg,
                                            fg = semantic.pendingFg,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }

                                    val maskSummaryBalances = model.blindCountMode && model.uncountedSkus > 0
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = if (maskSummaryBalances) {
                                                "ERP: Hidden (Blind)"
                                            } else {
                                                "ERP: ${formatDisplayQty(model.totalSystemUnits)}"
                                            },
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 13.sp).tabularMono(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Text(
                                            text = "Phys: ${formatDisplayQty(model.totalCountedUnits)}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 13.sp).tabularMono(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                            maxLines = 2,
                                            modifier = Modifier.weight(1f),
                                        )
                                        val netColor = when {
                                            maskSummaryBalances -> semantic.infoFg
                                            model.countedSkus == 0 -> MaterialTheme.colorScheme.onSurfaceVariant
                                            isZeroQty(model.netVariance) -> semantic.matchFg
                                            model.netVariance < 0.0 -> semantic.shortFg
                                            else -> semantic.overageFg
                                        }
                                        Text(
                                            text = when {
                                                maskSummaryBalances -> "Net: Blind"
                                                model.countedSkus == 0 -> "Net: —"
                                                else -> "Net: ${formatSignedVariance(model.netVariance)}"
                                            },
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 13.sp).tabularMono(),
                                            fontWeight = FontWeight.Bold,
                                            color = netColor,
                                            textAlign = TextAlign.End,
                                            maxLines = 2,
                                            modifier = Modifier.weight(1f),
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
                                onClearAllFilters = {
                                    localSearchQuery = ""
                                    onClearFilters()
                                },
                                modifier = Modifier.padding(bottom = sectionGap),
                            )
                        }

                        if (model.allItems.isEmpty()) {
                            item(key = "count_empty", contentType = "empty_state") {
                                ErpEmptyState(
                                    icon = Icons.AutoMirrored.Rounded.FactCheck,
                                    title = "No inventory items synced yet",
                                    subtitle = "Master SKUs and ERP Closing Balances are synced automatically from your desktop Access database (sync.py).",
                                )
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
                                    filteredCount = model.totalFilteredCount,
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
                                    ErpEmptyState(
                                        icon = Icons.AutoMirrored.Rounded.FactCheck,
                                        title = if (localSearchQuery.isNotBlank()) {
                                            "No items match \"${localSearchQuery.trim()}\""
                                        } else {
                                            "No items match this count filter"
                                        },
                                        subtitle = "Search by SKU code or item name, or reset active status/warehouse filters.",
                                        actionLabel = "Reset Filters",
                                        onAction = {
                                            localSearchQuery = ""
                                            onClearFilters()
                                        },
                                        secondaryActionLabel = if (localSearchQuery.isNotBlank()) "Clear Search" else null,
                                        onSecondaryAction = if (localSearchQuery.isNotBlank()) {
                                            {
                                                localSearchQuery = ""
                                                onSearchChange("")
                                            }
                                        } else {
                                            null
                                        },
                                        modifier = Modifier.padding(top = 8.dp),
                                    )
                                }
                            } else {
                                itemsIndexed(
                                    items = displayedItems,
                                    key = { _, item -> item.id },
                                    contentType = { _, _ -> "erp_row" },
                                ) { index, item ->
                                    val onItemClick = remember(item.id) {
                                        { countingItemId = item.id }
                                    }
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
                                        onClick = onItemClick,
                                        onQuickCountClick = onItemClick,
                                    )
                                }
                            }
                            if (model.hasMoreItems || model.isLoadingMore || model.isOfflineCacheEnd) {
                                item(key = "stock_count_load_more", contentType = "pagination_footer") {
                                    PaginationFooterRow(
                                        shownCount = displayedItems.size,
                                        totalLoadedCount = model.totalFilteredCount,
                                        hasMoreItems = model.hasMoreItems,
                                        isLoadingMore = model.isLoadingMore,
                                        hasMoreLocal = model.hasMoreLocal,
                                        isOfflineCacheEnd = model.isOfflineCacheEnd,
                                        itemLabel = "SKUs",
                                        testTagPrefix = "stock_count",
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

                if (showAuditReadinessDialog) {
                    AuditReadinessDialog(
                        report = model.auditReadinessReport,
                        sessionTitle = model.activeSessionTitle,
                        isSessionLocked = model.isSessionLocked,
                        showLockAction = false,
                        canBulkConfirmZero = model.isSupervisorOrOwner && !model.isSessionLocked,
                        blindCountMode = model.blindCountMode,
                        isMutating = isMutating,
                        onShowPendingOnly = {
                            onQuickStatusSelect(QuickCountStatusFilter.PENDING)
                        },
                        onInspectOrFixItem = { targetId ->
                            countingItemId = targetId
                        },
                        onBulkConfirmZero = onBulkConfirmZero,
                        onDismiss = { showAuditReadinessDialog = false },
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
                        varianceTolerancePct = model.varianceTolerancePct,
                        isWorkspaceOwner = model.isWorkspaceOwner,
                        isSupervisorOrOwner = model.isSupervisorOrOwner,
                        isSessionLocked = model.isSessionLocked,
                        activeSessionTitle = model.activeSessionTitle,
                        currentUserId = model.currentUserId,
                        onDismiss = { countingItemId = null },
                        onSaveCount = { countedQty, goodQty, damagedQty, locationCounts, initialLocationCounts, initialDamagedQty, pkgSummary, varianceReason, notes, done ->
                            onSavePhysicalCount(
                                activeCountingItem,
                                countedQty,
                                goodQty,
                                damagedQty,
                                locationCounts,
                                initialLocationCounts,
                                initialDamagedQty,
                                pkgSummary,
                                varianceReason,
                                notes,
                                done,
                            )
                        },
                        onUpdateVarianceReason = { chosenReason ->
                            onUpdateVarianceReason(activeCountingItem, chosenReason)
                        },
                        onVerifyRecount = { done ->
                            onVerifyRecount(activeCountingItem, done)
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
        shape = RoundedCornerShape(8.dp),
        modifier = modifier,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(vertical = if (isCompact) 5.dp else 8.dp, horizontal = 4.dp),
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleMedium.tabularMono(),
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
    LOCATION_WISE("Location-Wise System"),
    BATCH_LOT("Batch / Lot System"),
}

internal fun resolveSmartCountingMode(
    hasBatches: Boolean,
    hasLocations: Boolean = false,
): SheetCountingMode = if (hasBatches) {
    SheetCountingMode.BATCH_LOT
} else {
    SheetCountingMode.LOCATION_WISE
}

private data class LocationDraftRow(
    val key: Int,
    val locationName: String,
    val quantityText: String,
    val warehouseId: String,
    val warehouseName: String,
    val packageSummary: String = "",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StockCountSheet(
    item: InventoryItem,
    batches: List<StockBatch>,
    warehouses: List<Warehouse>,
    isSaving: Boolean,
    blindCountMode: Boolean = false,
    varianceTolerancePct: Double = Workspace.DEFAULT_VARIANCE_TOLERANCE_PCT,
    isWorkspaceOwner: Boolean = false,
    isSupervisorOrOwner: Boolean = false,
    isSessionLocked: Boolean = false,
    activeSessionTitle: String = "Continuous Stocktake",
    currentUserId: String = "",
    onDismiss: () -> Unit,
    onSaveCount: (
        countedQty: Double?,
        goodCountQty: Double?,
        damagedCountQty: Double?,
        locationCounts: List<LocationCountBreakdown>,
        initialLocationCounts: List<LocationCountBreakdown>,
        initialDamagedCountQty: Double?,
        packageSummary: String,
        varianceReason: String,
        notes: String,
        onComplete: () -> Unit,
    ) -> Unit,
    onUpdateVarianceReason: (String) -> Unit = {},
    onVerifyRecount: (onComplete: () -> Unit) -> Unit = { it() },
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
    var goodText by remember(item.id) {
        mutableStateOf(item.effectiveGoodCountQty?.let { formatQty(it) }.orEmpty())
    }
    var damagedText by remember(item.id) {
        mutableStateOf(if (item.isCounted) formatQty(item.effectiveDamagedCountQty ?: 0.0) else "0")
    }
    var justSavedReveal by remember(item.id) { mutableStateOf(false) }
    var notesText by remember(item.id) { mutableStateOf(item.countNotes) }
    var selectedVarianceReason by remember(item.id) {
        mutableStateOf(item.varianceReason)
    }
    var isGoodDirty by remember(item.id) { mutableStateOf(false) }
    var isDamagedDirty by remember(item.id) { mutableStateOf(false) }
    var isNotesDirty by remember(item.id) { mutableStateOf(false) }
    var isVarianceReasonDirty by remember(item.id) { mutableStateOf(false) }
    var autoSumBatches by remember(item.id) { mutableStateOf(true) }
    var showBatchDialog by remember { mutableStateOf(false) }
    var editingBatch by remember { mutableStateOf<StockBatch?>(null) }
    var deletingBatch by remember { mutableStateOf<StockBatch?>(null) }
    var showLocationDialog by remember { mutableStateOf(false) }
    var editingLocationRow by remember { mutableStateOf<LocationDraftRow?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }
    val initialLocationSnapshot = remember(item.id) { item.locationCounts }
    val initialDamagedSnapshot = remember(item.id) { item.effectiveDamagedCountQty ?: 0.0 }
    var nowMillis by remember(item.id) { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(item.id, item.lastCountedAt) {
        nowMillis = System.currentTimeMillis()
        while (true) {
            delay(30_000L)
            nowMillis = System.currentTimeMillis()
        }
    }
    val recentWorkerBanner = remember(
        item.id,
        item.countedByUid,
        item.countedByName,
        item.lastCountedAt,
        item.isCounted,
        currentUserId,
        nowMillis,
    ) {
        formatRecentTeammateCountBanner(
            item = item,
            currentUserId = currentUserId,
            nowMillis = nowMillis,
        )
    }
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
                    )
                )
            }
        }
    }
    val batchAggregate = remember(batches) {
        computeAggregateAverageSummary(batches.map { it.quantity to it.packageSummary })
    }
    val batchTotal = batchAggregate.totalQty
    val locationAggregate by remember(item.id) {
        derivedStateOf {
            computeAggregateAverageSummary(
                locationRows.map { (parseDecimalOrNull(it.quantityText) ?: 0.0) to it.packageSummary },
            )
        }
    }
    val locationTotal = locationAggregate.totalQty
    val warehouseTotals = remember(batches, item.warehouseName) {
        batches.groupBy { it.warehouseName.ifBlank { item.warehouseName.ifBlank { "Unassigned" } } }
            .entries
            .map { (wh, lots) ->
                wh to roundQty3(lots.sumOf { it.quantity })
            }
            .sortedByDescending { it.second }
    }

    LaunchedEffect(item.id, item.physicalCountQty, item.goodCountQty, item.damagedCountQty, item.countNotes, item.varianceReason) {
        val syncedDraft = reconcileStockCountDraftFromRemote(
            item = item,
            current = StockCountDraftState(
                goodText = goodText,
                damagedText = damagedText,
                notesText = notesText,
                selectedVarianceReason = selectedVarianceReason,
                isGoodDirty = isGoodDirty,
                isDamagedDirty = isDamagedDirty,
                isNotesDirty = isNotesDirty,
                isVarianceReasonDirty = isVarianceReasonDirty,
            ),
            justSavedReveal = justSavedReveal,
        )
        goodText = syncedDraft.goodText
        damagedText = syncedDraft.damagedText
        notesText = syncedDraft.notesText
        selectedVarianceReason = syncedDraft.selectedVarianceReason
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
        SheetCountingMode.BATCH_LOT -> if (batches.isNotEmpty() && autoSumBatches) {
            batchTotal
        } else {
            enteredQty
        }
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
    val semantic = LocalErpSemanticColors.current
    val haptics = LocalHapticFeedback.current
    val sheetHPad = if (isCompactSheet) 12.dp else 16.dp
    val actionHeight = ErpTokens.ButtonHeight
    val resolvedUom = item.uom.ifBlank { "pcs" }

    ModalBottomSheet(
        onDismissRequest = { if (!isSaving) onDismiss() },
        shape = ErpTokens.BottomSheetShape,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 680.dp),
        ) {
            // 1. Pinned Top Header: Compact Title Bar, Counting Mode Dropdown & Single-Row Reconciliation Strip
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = sheetHPad)
                    .padding(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("stock_count_sheet_title_bar"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text(
                                    text = item.sku.ifBlank { "—" },
                                    style = MaterialTheme.typography.labelSmall.tabularMono(),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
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
                        }
                        Text(
                            text = item.name,
                            style = if (isCompactSheet) {
                                MaterialTheme.typography.titleSmall
                            } else {
                                MaterialTheme.typography.titleMedium
                            },
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FlashlightTorchIconButton(
                            testTag = "sheet_torch_button",
                        )
                        if (hideSystemFigures) {
                            Surface(
                                color = semantic.infoBg,
                                shape = RoundedCornerShape(8.dp),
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
                                        tint = semantic.infoFg,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = "Blind Mode",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = semantic.infoFg,
                                    )
                                }
                            }
                        } else {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.testTag("sheet_erp_closing_badge"),
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    horizontalAlignment = Alignment.End,
                                ) {
                                    Text(
                                        text = "ERP Bal.",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = "${formatDisplayQty(item.inStockQty)} $resolvedUom",
                                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.5.sp).tabularMono(),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }

                // Counting Mode Dropdown (Location-Wise System & Batch / Lot System)
                val countingModeOptions = remember(batches.size, locationRows.size) {
                    SheetCountingMode.entries.map { mode ->
                        val subtitle = when (mode) {
                            SheetCountingMode.LOCATION_WISE -> "Split counts by warehouse & rack (${locationRows.size} rows)"
                            SheetCountingMode.BATCH_LOT -> "Track batch lots & expiry dates (${batches.size} lots)"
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

                // Single-Row Live Reconciliation Strip
                SheetLiveReconciliationStrip(
                    erpClosing = item.inStockQty,
                    totalCounted = activeEffectiveQty,
                    liveVariance = liveVariance,
                    liveStatus = liveStatus,
                    uom = resolvedUom,
                    hideSystemFigures = hideSystemFigures,
                    varBg = varBg,
                    varFg = varFg,
                )

                if (isSessionLocked) {
                    Surface(
                        color = semantic.overageBg,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, semantic.overageFg.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sheet_session_locked_banner"),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "Session locked",
                                tint = semantic.overageFg,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "LOCKED · $activeSessionTitle (Read-only)",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = semantic.overageFg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                if (recentWorkerBanner != null) {
                    Surface(
                        color = semantic.infoBg,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, semantic.infoFg.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sheet_recent_worker_banner"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Group,
                                contentDescription = null,
                                tint = semantic.infoFg,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = recentWorkerBanner,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = semantic.infoFg,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)

            // 2. Scrollable Middle Body
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = sheetHPad, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (justSavedReveal) {
                    Surface(
                        color = varBg,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, varFg.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("blind_reconciliation_reveal_card"),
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
                                        text = "${formatDisplayQty(item.inStockQty)} $resolvedUom",
                                        style = MaterialTheme.typography.titleSmall.tabularMono(),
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
                                        text = "${formatDisplayQty(activeEffectiveQty ?: 0.0)} $resolvedUom",
                                        style = MaterialTheme.typography.titleSmall.tabularMono(),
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
                                        text = "${formatDisplayQty(resolvedGoodQty)} / ${formatDisplayQty(resolvedDamagedQty)}",
                                        style = MaterialTheme.typography.titleSmall.tabularMono(),
                                        fontWeight = FontWeight.Bold,
                                        color = varFg,
                                    )
                                }
                            }
                            if (liveStatus == CountVarianceStatus.SHORTAGE || liveStatus == CountVarianceStatus.OVERAGE) {
                                val varianceReasonOptions = remember {
                                    listOf(DropdownOption("", "No reason selected")) +
                                        VarianceReasonCode.allLabels.map { DropdownOption(it, it) }
                                }
                                SearchableDropdownField(
                                    label = "Variance Reason",
                                    selectedLabel = selectedVarianceReason.ifBlank { "Select variance reason…" },
                                    options = varianceReasonOptions,
                                    selectedValue = selectedVarianceReason,
                                    onSelect = { chosen ->
                                        isVarianceReasonDirty = true
                                        selectedVarianceReason = chosen
                                        if (!isSessionLocked && !isSaving) {
                                            onUpdateVarianceReason(chosen)
                                        }
                                    },
                                    enabled = !isSessionLocked && !isSaving,
                                    enableSearch = false,
                                    compact = true,
                                    fieldTestTag = "variance_reason_dropdown",
                                )
                            }
                        }
                    }
                }

                // Maker-Checker Recount Verification Banner / Clear Control (Supervisor / Owner Only)
                if (!hideSystemFigures && item.recountRequired) {
                    val canVerifyThisRecount = !isSessionLocked && !isSaving &&
                        (isSupervisorOrOwner || isWorkspaceOwner)
                    val variancePctValue = computeVariancePct(
                        erpClosingQty = item.inStockQty,
                        physicalCountQty = activeEffectiveQty ?: item.physicalCountQty ?: 0.0,
                    )
                    Surface(
                        color = semantic.recountBg,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, semantic.recountBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sheet_recount_required_banner"),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Flag,
                                    contentDescription = "Recount required",
                                    tint = semantic.recountFg,
                                    modifier = Modifier.size(18.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "RECOUNT REQUIRED · ${formatDisplayQty(variancePctValue)}% Variance",
                                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                                        fontWeight = FontWeight.Bold,
                                        color = semantic.recountFg,
                                    )
                                    Text(
                                        text = "Exceeds ${formatQty(varianceTolerancePct)}% workspace tolerance. Double-check stock & approve.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = semantic.recountFg.copy(alpha = 0.9f),
                                    )
                                }
                            }
                            if (canVerifyThisRecount) {
                                Button(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onVerifyRecount {}
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = semantic.recountFg),
                                    shape = ErpTokens.ButtonShape,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(ErpTokens.ButtonHeight)
                                        .testTag("verify_approve_recount_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.VerifiedUser,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Verify & Approve Recount")
                                }
                            } else if (!isSessionLocked) {
                                Text(
                                    text = "Supervisor / Owner approval required to verify and clear this recount.",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = semantic.recountFg,
                                )
                            }
                        }
                    }
                } else if (!hideSystemFigures && item.recountVerifiedByName.isNotBlank()) {
                    Surface(
                        color = semantic.matchBg,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sheet_recount_verified_banner"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VerifiedUser,
                                contentDescription = null,
                                tint = semantic.matchFg,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = "Recount Verified & Approved by ${item.recountVerifiedByName}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = semantic.matchFg,
                            )
                        }
                    }
                }

                // Standardized Variance Reason Code selector (shown when Short/Extra & Blind Mode is off)
                if (!justSavedReveal && !hideSystemFigures &&
                    (liveStatus == CountVarianceStatus.SHORTAGE || liveStatus == CountVarianceStatus.OVERAGE)
                ) {
                    val varianceReasonOptions = remember {
                        listOf(DropdownOption("", "No reason selected")) +
                            VarianceReasonCode.allLabels.map { DropdownOption(it, it) }
                    }
                    SearchableDropdownField(
                        label = "Variance Reason Code (${liveStatus.label})",
                        selectedLabel = selectedVarianceReason.ifBlank { "Select reason for Short / Extra…" },
                        options = varianceReasonOptions,
                        selectedValue = selectedVarianceReason,
                        onSelect = { chosen ->
                            isVarianceReasonDirty = true
                            selectedVarianceReason = chosen
                            val persistImmediately = !isSessionLocked && !isSaving && item.isCounted &&
                                ((countingMode == SheetCountingMode.BATCH_LOT && autoSumBatches) ||
                                    countingMode == SheetCountingMode.LOCATION_WISE)
                            if (persistImmediately) {
                                onUpdateVarianceReason(chosen)
                            }
                        },
                        enabled = !isSessionLocked && !isSaving,
                        enableSearch = false,
                        compact = true,
                        fieldTestTag = "variance_reason_dropdown",
                    )
                }

                when (countingMode) {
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
                                    val batchHeaderSummary = buildString {
                                        append("Lot sum across depots: ${formatDisplayQty(batchTotal)} $resolvedUom")
                                        if (batchAggregate.entryCount > 0) {
                                            batchAggregate.avgPerEntry?.let { avgLot ->
                                                append(" · Avg ${formatDisplayQty(avgLot)}/lot")
                                            }
                                            batchAggregate.avgWeightPerPkg?.let { avgPkg ->
                                                append(" · ${formatDisplayQty(avgPkg)}/${batchAggregate.pkgTypeLabel}")
                                            }
                                        }
                                    }
                                    Text(
                                        text = batchHeaderSummary,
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
                                itemUom = resolvedUom,
                                isReadOnly = isSessionLocked || isSaving,
                                canDelete = !isSessionLocked && !isSaving && (isSupervisorOrOwner || isWorkspaceOwner),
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
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.32f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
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
                                                text = "${formatDisplayQty(whQty)} $resolvedUom",
                                                style = MaterialTheme.typography.bodySmall.tabularMono(),
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (!autoSumBatches) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = goodText,
                                    onValueChange = { input ->
                                        sanitizeDecimalInput(input, maxWholeDigits = 9, maxDecimals = 3)?.let {
                                            isGoodDirty = true
                                            goodText = it
                                        }
                                    },
                                    enabled = !isSessionLocked && !isSaving,
                                    label = { Text("Good Usable Qty ($resolvedUom)") },
                                    placeholder = { Text("0") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("good_count_input"),
                                )
                                OutlinedTextField(
                                    value = damagedText,
                                    onValueChange = { input ->
                                        sanitizeDecimalInput(input, maxWholeDigits = 9, maxDecimals = 3)?.let {
                                            isDamagedDirty = true
                                            damagedText = it
                                        }
                                    },
                                    enabled = !isSessionLocked && !isSaving,
                                    label = { Text("Damaged / Hold ($resolvedUom)") },
                                    placeholder = { Text("0") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("damaged_count_input"),
                                )
                            }
                            OutlinedTextField(
                                value = notesText,
                                onValueChange = {
                                    if (it.length <= 300) {
                                        isNotesDirty = true
                                        notesText = it
                                    }
                                },
                                enabled = !isSessionLocked && !isSaving,
                                label = { Text("Audit Notes (optional)") },
                                placeholder = { Text("Manual physical count or batch override note") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("count_notes_input"),
                            )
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
                                    val locationHeaderSummary = if (locationRows.isEmpty()) {
                                        "Split count across racks, zones, or depots"
                                    } else {
                                        buildString {
                                            append("Location sum: ${formatDisplayQty(locationTotal)} $resolvedUom")
                                            locationAggregate.avgPerEntry?.let { avgBin ->
                                                append(" · Avg ${formatDisplayQty(avgBin)}/bin")
                                            }
                                            locationAggregate.avgWeightPerPkg?.let { avgPkg ->
                                                append(" · ${formatDisplayQty(avgPkg)}/${locationAggregate.pkgTypeLabel}")
                                            }
                                        }
                                    }
                                    Text(
                                        text = locationHeaderSummary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            FilledTonalButton(
                                onClick = {
                                    editingLocationRow = null
                                    showLocationDialog = true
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
                                    text = "No rack/bin locations counted yet. Enter Good Usable Qty directly below, or tap \"Add Location\" to split counts across racks, bins, or depots.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                            OutlinedTextField(
                                value = goodText,
                                onValueChange = { input ->
                                    sanitizeDecimalInput(input, maxWholeDigits = 9, maxDecimals = 3)?.let {
                                        isGoodDirty = true
                                        goodText = it
                                    }
                                },
                                enabled = !isSessionLocked && !isSaving,
                                label = { Text("Good Usable Qty ($resolvedUom)") },
                                placeholder = { Text("0") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("good_count_input"),
                            )
                        } else {
                            CompactItemLocationsTable(
                                locationRows = locationRows,
                                itemUom = resolvedUom,
                                isReadOnly = isSessionLocked || isSaving,
                                onEditLocation = { row ->
                                    editingLocationRow = row
                                    showLocationDialog = true
                                },
                                onDeleteLocation = { idx ->
                                    locationRows.removeAt(idx)
                                    val newSum = roundQty3(
                                        locationRows.sumOf { parseDecimalOrNull(it.quantityText) ?: 0.0 }
                                    )
                                    isGoodDirty = true
                                    goodText = if (locationRows.isEmpty()) "" else formatQty(newSum)
                                },
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = damagedText,
                                onValueChange = { input ->
                                    sanitizeDecimalInput(input, maxWholeDigits = 9, maxDecimals = 3)?.let {
                                        isDamagedDirty = true
                                        damagedText = it
                                    }
                                },
                                enabled = !isSessionLocked && !isSaving,
                                label = { Text("Damaged / Hold ($resolvedUom)") },
                                placeholder = { Text("0") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier
                                    .weight(0.95f)
                                    .testTag("damaged_count_input"),
                            )
                            OutlinedTextField(
                                value = notesText,
                                onValueChange = {
                                    if (it.length <= 300) {
                                        isNotesDirty = true
                                        notesText = it
                                    }
                                },
                                enabled = !isSessionLocked && !isSaving,
                                label = { Text("Audit Notes (optional)") },
                                placeholder = { Text("Location breakdown verified") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1.25f)
                                    .testTag("count_notes_input"),
                            )
                        }
                    }
                }
            }

            // 3. Pinned Sticky Bottom Action Bar
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = sheetHPad, vertical = if (isCompactSheet) 8.dp else 10.dp),
                ) {
                    when {
                        justSavedReveal -> {
                            ErpPrimaryButton(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("blind_reveal_done_button"),
                            ) {
                                Text("Done & Close", style = MaterialTheme.typography.labelLarge)
                            }
                        }

                        countingMode == SheetCountingMode.BATCH_LOT && autoSumBatches -> {
                            ErpSecondaryButton(
                                onClick = onDismiss,
                                enabled = !isSaving,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Done & Close", style = MaterialTheme.typography.labelLarge)
                            }
                        }

                        else -> {
                            val canSaveCurrent = activeEffectiveQty != null &&
                                (countingMode != SheetCountingMode.LOCATION_WISE || !hasIncompleteLocation)
                            CountSheetActionRow(
                                item = item,
                                isSessionLocked = isSessionLocked,
                                isSaving = isSaving,
                                canSave = canSaveCurrent,
                                onClear = { showClearConfirm = true },
                                onDismiss = onDismiss,
                                onSave = {
                                    val cleanedLocations = if (countingMode == SheetCountingMode.LOCATION_WISE) {
                                        locationRows
                                            .filter { it.locationName.trim().isNotBlank() }
                                            .map { row ->
                                                LocationCountBreakdown(
                                                    locationName = row.locationName.trim(),
                                                    warehouseId = row.warehouseId,
                                                    warehouseName = row.warehouseName,
                                                    quantity = parseDecimalOrNull(row.quantityText) ?: 0.0,
                                                    uom = resolvedUom,
                                                    packageSummary = row.packageSummary.trim(),
                                                )
                                            }
                                    } else {
                                        item.locationCounts
                                    }
                                    val finalGoodQty = if (countingMode == SheetCountingMode.LOCATION_WISE && locationRows.isNotEmpty()) {
                                        locationTotal
                                    } else {
                                        resolvedGoodQty
                                    }
                                    val finalTotalQty = if (activeEffectiveQty != null) {
                                        roundQty3(finalGoodQty + resolvedDamagedQty)
                                    } else {
                                        null
                                    }
                                    val combinedPkgSummary = if (countingMode == SheetCountingMode.LOCATION_WISE) {
                                        cleanedLocations
                                            .mapNotNull { loc ->
                                                loc.packageSummary.takeIf { it.isNotBlank() }?.let { "${loc.locationName}: $it" }
                                            }
                                            .joinToString(" | ")
                                            .take(300)
                                    } else {
                                        item.packageSummary
                                    }
                                    val finalVarianceReason = if (liveStatus == CountVarianceStatus.SHORTAGE ||
                                        liveStatus == CountVarianceStatus.OVERAGE
                                    ) {
                                        selectedVarianceReason.trim()
                                    } else {
                                        ""
                                    }
                                    onSaveCount(
                                        finalTotalQty,
                                        if (finalTotalQty != null) finalGoodQty else null,
                                        if (finalTotalQty != null) resolvedDamagedQty else null,
                                        cleanedLocations,
                                        initialLocationSnapshot,
                                        initialDamagedSnapshot,
                                        combinedPkgSummary,
                                        finalVarianceReason,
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
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { if (!isSaving) showClearConfirm = false },
            shape = ErpTokens.DialogShape,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Clear count for ${item.sku}?") },
            text = {
                Text("This resets Physical Count and removes location-wise counts for ${item.name} until recounted. Existing Count History snapshots remain preserved.")
            },
            confirmButton = {
                ErpDangerButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        showClearConfirm = false
                        selectedVarianceReason = ""
                        onSaveCount(
                            null,
                            null,
                            null,
                            emptyList(),
                            initialLocationSnapshot,
                            initialDamagedSnapshot,
                            "",
                            "",
                            notesText.trim(),
                        ) {
                            onDismiss()
                        }
                    },
                    enabled = !isSaving,
                    modifier = Modifier.testTag("confirm_clear_physical_count_button"),
                ) {
                    Text("Clear Count", style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearConfirm = false },
                    enabled = !isSaving,
                    shape = ErpTokens.ButtonShape,
                ) {
                    Text("Keep", style = MaterialTheme.typography.labelLarge)
                }
            },
        )
    }

    if (showLocationDialog) {
        LocationFormDialog(
            editingRow = editingLocationRow,
            item = item,
            warehouses = warehouses,
            isSaving = isSaving,
            onDismiss = {
                showLocationDialog = false
                editingLocationRow = null
            },
            onSave = { locationName, qty, warehouseId, warehouseName, pkgSummary ->
                val targetEdit = editingLocationRow
                if (targetEdit != null) {
                    val idx = locationRows.indexOfFirst { it.key == targetEdit.key }
                    if (idx >= 0) {
                        locationRows[idx] = targetEdit.copy(
                            locationName = locationName,
                            quantityText = formatQty(qty),
                            warehouseId = warehouseId,
                            warehouseName = warehouseName,
                            packageSummary = pkgSummary,
                        )
                    }
                } else {
                    locationRows.add(
                        LocationDraftRow(
                            key = nextLocationKey++,
                            locationName = locationName,
                            quantityText = formatQty(qty),
                            warehouseId = warehouseId,
                            warehouseName = warehouseName,
                            packageSummary = pkgSummary,
                        )
                    )
                }
                val newSum = roundQty3(
                    locationRows.sumOf { parseDecimalOrNull(it.quantityText) ?: 0.0 }
                )
                isGoodDirty = true
                goodText = formatQty(newSum)
                showLocationDialog = false
                editingLocationRow = null
            },
        )
    }

    if (showBatchDialog) {
        BatchFormDialog(
            editingBatch = editingBatch,
            availableItems = listOf(item),
            preselectedItem = item,
            warehouses = warehouses,
            existingBatches = batches,
            isSaving = isSaving,
            onDismiss = {
                showBatchDialog = false
                editingBatch = null
            },
            onSave = { resolvedEditingBatch, targetItem, batchNo, rcvdDate, mfgDate, expDate, qty, uom, pkgSummary, notes, whId, whName ->
                onSaveBatch(
                    resolvedEditingBatch,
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
            shape = ErpTokens.DialogShape,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Delete batch ${target.batchNumber}?") },
            text = {
                Text(
                    if (autoSumBatches) {
                        "Removes lot ${target.batchNumber} (${formatDisplayQty(target.quantity)} ${target.uom}) and recalculates Physical Count."
                    } else {
                        "Removes lot ${target.batchNumber} (${formatDisplayQty(target.quantity)} ${target.uom})."
                    },
                )
            },
            confirmButton = {
                ErpDangerButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onDeleteBatch(target, autoSumBatches)
                        deletingBatch = null
                    },
                ) {
                    Text("Delete", style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingBatch = null }, shape = ErpTokens.ButtonShape) {
                    Text("Cancel", style = MaterialTheme.typography.labelLarge)
                }
            },
        )
    }
}

@Composable
private fun SheetLiveReconciliationStrip(
    erpClosing: Double,
    totalCounted: Double?,
    liveVariance: Double?,
    liveStatus: CountVarianceStatus,
    uom: String,
    hideSystemFigures: Boolean,
    varBg: Color,
    varFg: Color,
) {
    val semantic = LocalErpSemanticColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sheet_live_reconciliation_strip"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.weight(1f),
        ) {
            Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp)) {
                Text(
                    text = "ERP CLOSING",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Text(
                    text = if (hideSystemFigures) "Hidden" else "${formatDisplayQty(erpClosing)} $uom",
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.5.sp, lineHeight = 13.sp).tabularMono(),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
            modifier = Modifier.weight(1f),
        ) {
            Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp)) {
                Text(
                    text = "TOTAL COUNTED",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
                Text(
                    text = totalCounted?.let { "${formatDisplayQty(it)} $uom" } ?: "—",
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.5.sp, lineHeight = 13.sp).tabularMono(),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Surface(
            color = if (hideSystemFigures) semantic.infoBg else varBg,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(
                width = 1.dp,
                color = if (hideSystemFigures) semantic.infoFg.copy(alpha = 0.25f) else varFg.copy(alpha = 0.3f),
            ),
            modifier = Modifier.weight(0.95f),
        ) {
            Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp)) {
                Text(
                    text = when {
                        hideSystemFigures -> "VARIANCE"
                        liveStatus == CountVarianceStatus.MATCH -> "MATCH"
                        liveStatus == CountVarianceStatus.SHORTAGE -> "SHORT (-)"
                        liveStatus == CountVarianceStatus.OVERAGE -> "EXTRA (+)"
                        else -> "VARIANCE"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                    color = if (hideSystemFigures) semantic.infoFg else varFg,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                Text(
                    text = if (hideSystemFigures) "Blind" else formatSignedVariance(liveVariance),
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.5.sp, lineHeight = 13.sp).tabularMono(),
                    fontWeight = FontWeight.Bold,
                    color = if (hideSystemFigures) semantic.infoFg else varFg,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompactItemLocationsTable(
    locationRows: List<LocationDraftRow>,
    itemUom: String,
    isReadOnly: Boolean,
    onEditLocation: (LocationDraftRow) -> Unit,
    onDeleteLocation: (Int) -> Unit,
) {
    val rowsSnapshot = locationRows.toList()
    val locationAggregate = remember(rowsSnapshot) {
        computeAggregateAverageSummary(
            rowsSnapshot.map { (parseDecimalOrNull(it.quantityText) ?: 0.0) to it.packageSummary },
        )
    }
    val horizontalScrollState = rememberScrollState()
    val bodyScrollState = rememberScrollState()
    val semantic = LocalErpSemanticColors.current
    val textMeasurer = rememberTextMeasurer()
    val composeDensity = LocalDensity.current
    val typography = MaterialTheme.typography

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sheet_locations_summary_table"),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val availableWidth = maxWidth.coerceAtLeast(240.dp)
            val colMetrics = remember(rowsSnapshot, itemUom, availableWidth, composeDensity) {
                val hPad = 16.dp
                val colGap = 6.dp
                val actWidth = 58.dp
                val headerStyle = typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                )
                val locStyle = typography.bodyMedium.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                val qtyStyle = typography.labelMedium.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                ).tabularMono()

                val locCandidate = longestVisualCandidate(
                    rowsSnapshot.asSequence().map { it.locationName.ifBlank { "Unnamed" } },
                    fallback = "C1",
                )
                val locWidth = measureFittedColumnDp(
                    textMeasurer = textMeasurer,
                    density = composeDensity,
                    headerText = "LOC",
                    headerStyle = headerStyle,
                    contentCandidate = locCandidate,
                    contentStyle = locStyle,
                    extraPadding = 6.dp,
                    minWidth = 36.dp,
                    maxWidth = 108.dp,
                )

                val qtyCandidate = longestVisualCandidate(
                    rowsSnapshot.asSequence().map { row ->
                        val q = parseDecimalOrNull(row.quantityText) ?: 0.0
                        "${formatDisplayQty(q)} $itemUom"
                    },
                    fallback = "0 $itemUom",
                )
                val qtyWidth = measureFittedColumnDp(
                    textMeasurer = textMeasurer,
                    density = composeDensity,
                    headerText = "QTY",
                    headerStyle = headerStyle,
                    contentCandidate = qtyCandidate,
                    contentStyle = qtyStyle,
                    extraPadding = 6.dp,
                    minWidth = 50.dp,
                    maxWidth = 136.dp,
                )

                val fixedWidth = hPad + locWidth + colGap + colGap + qtyWidth + colGap + actWidth
                val depotWidth = (availableWidth - fixedWidth).coerceAtLeast(136.dp)
                val totalWidth = maxOf(availableWidth, fixedWidth + depotWidth)
                Triple(locWidth, depotWidth, Pair(qtyWidth, totalWidth))
            }
            val locColWidth = colMetrics.first
            val depotColWidth = colMetrics.second
            val qtyColWidth = colMetrics.third.first
            val totalTableWidth = colMetrics.third.second
            val actColWidth = 58.dp
            val useHorizontalScroll = totalTableWidth > availableWidth

            val contentModifier = if (useHorizontalScroll) {
                Modifier
                    .horizontalScroll(horizontalScrollState)
                    .width(totalTableWidth)
            } else {
                Modifier.fillMaxWidth()
            }

            Column(modifier = contentModifier) {
                // Sticky 4-column header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                        .testTag("sheet_locations_table_header"),
                ) {
                    Text(
                        text = "LOC",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        modifier = Modifier.width(locColWidth),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "DEPOT / PKG",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.width(depotColWidth),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "QTY",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        modifier = Modifier.width(qtyColWidth),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "ACT",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier.width(actColWidth),
                    )
                }
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .verticalScroll(bodyScrollState),
                ) {
                    locationRows.forEachIndexed { idx, row ->
                        val rowBg = if (idx % 2 == 0) {
                            MaterialTheme.colorScheme.surface
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        }
                        val parsedQty = parseDecimalOrNull(row.quantityText) ?: 0.0
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .background(rowBg)
                                .clickable(enabled = !isReadOnly) { onEditLocation(row) }
                                .padding(horizontal = 8.dp)
                                .testTag("location_row_$idx"),
                        ) {
                            Text(
                                text = row.locationName.ifBlank { "Unnamed" },
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 13.sp,
                                    lineHeight = 16.sp,
                                ),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .width(locColWidth)
                                    .padding(vertical = 6.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Column(
                                modifier = Modifier
                                    .width(depotColWidth)
                                    .padding(vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = row.warehouseName.ifBlank { "Unassigned" },
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 11.sp,
                                        lineHeight = 14.sp,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (row.packageSummary.isNotBlank()) {
                                    Text(
                                        text = row.packageSummary,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 10.5.sp,
                                            lineHeight = 13.5.sp,
                                        ).tabularMono(),
                                        color = semantic.matchFg,
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "${formatDisplayQty(parsedQty)} $itemUom",
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp).tabularMono(),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                textAlign = TextAlign.End,
                                softWrap = false,
                                maxLines = 1,
                                modifier = Modifier.width(qtyColWidth),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Row(
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.width(actColWidth),
                            ) {
                                IconButton(
                                    onClick = { onEditLocation(row) },
                                    enabled = !isReadOnly,
                                    modifier = Modifier
                                        .size(width = 29.dp, height = 48.dp)
                                        .testTag("sheet_location_edit_${row.key}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Edit location ${row.locationName}",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteLocation(idx) },
                                    enabled = !isReadOnly,
                                    modifier = Modifier
                                        .size(width = 29.dp, height = 48.dp)
                                        .testTag("remove_location_row_$idx"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Remove location ${row.locationName}",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                        if (idx < locationRows.lastIndex) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outline,
                            )
                        }
                    }
                }

                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outline,
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f))
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                        .testTag("sheet_location_total_sum_footer"),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "TOTAL LOCATION SUM (${locationAggregate.entryCount} ${if (locationAggregate.entryCount == 1) "bin" else "bins"})",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "${formatDisplayQty(locationAggregate.totalQty)} $itemUom",
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.5.sp).tabularMono(),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                        )
                    }
                    if (locationAggregate.entryCount > 0) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            locationAggregate.avgPerEntry?.let { avgBin ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                                    modifier = Modifier.testTag("sheet_location_avg_per_bin_badge"),
                                ) {
                                    Text(
                                        text = "Avg / Bin: ${formatDisplayQty(avgBin)} $itemUom",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp).tabularMono(),
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            locationAggregate.avgWeightPerPkg?.let { avgPkg ->
                                Surface(
                                    color = semantic.matchBg,
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(0.5.dp, semantic.matchFg.copy(alpha = 0.35f)),
                                    modifier = Modifier.testTag("sheet_location_avg_pkg_weight_badge"),
                                ) {
                                    Text(
                                        text = "Avg Wt: ${formatDisplayQty(avgPkg)} $itemUom / ${locationAggregate.pkgTypeLabel} (${formatQty(locationAggregate.totalPkgCount)} ${locationAggregate.pkgTypeLabel})",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp).tabularMono(),
                                        fontWeight = FontWeight.Bold,
                                        color = semantic.matchFg,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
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

@Composable
private fun LocationFormDialog(
    editingRow: LocationDraftRow?,
    item: InventoryItem,
    warehouses: List<Warehouse>,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        locationName: String,
        quantity: Double,
        warehouseId: String,
        warehouseName: String,
        packageSummary: String,
    ) -> Unit,
) {
    val resolvedUom = item.uom.ifBlank { "pcs" }
    var locationName by remember(editingRow) { mutableStateOf(editingRow?.locationName.orEmpty()) }
    var warehouseId by remember(editingRow) {
        mutableStateOf(editingRow?.warehouseId ?: item.warehouseId)
    }
    var warehouseName by remember(editingRow) {
        mutableStateOf(editingRow?.warehouseName ?: item.warehouseName)
    }
    var quantityText by remember(editingRow) { mutableStateOf(editingRow?.quantityText.orEmpty()) }
    var packageSummary by remember(editingRow) { mutableStateOf(editingRow?.packageSummary.orEmpty()) }
    var calcClearSignal by remember(editingRow) { mutableIntStateOf(0) }

    val parsedQty = parseDecimalOrNull(quantityText)
    val canSave = locationName.trim().isNotEmpty() && parsedQty != null && parsedQty >= 0.0 && !isSaving

    val allowedLocations = remember(editingRow?.locationName) {
        val current = editingRow?.locationName?.trim().orEmpty()
        if (current.isNotEmpty()) {
            mergeFacilityLocations(listOf(current))
        } else {
            mergeFacilityLocations(emptyList())
        }
    }
    val locationDropdownOptions = remember(allowedLocations) {
        allowedLocations.map { loc -> DropdownOption(value = loc, label = loc) }
    }

    val warehouseOptions = remember(warehouses) {
        listOf(DropdownOption(value = "", label = "Unassigned Depot")) +
            warehouses.map { wh ->
                DropdownOption(
                    value = wh.id,
                    label = "${wh.code} · ${wh.name}",
                    subtitle = wh.location,
                )
            }
    }

    Dialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = ErpTokens.DialogShape,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 16.dp)
                .widthIn(max = 560.dp)
                .heightIn(max = 680.dp)
                .erpSoftCardShadow(shape = ErpTokens.DialogShape, elevation = 4.dp)
                .testTag("location_form_dialog"),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Sticky Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LocationOn,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier
                                    .padding(6.dp)
                                    .size(18.dp),
                            )
                        }
                        Column {
                            Text(
                                text = if (editingRow == null) "Add Location Count" else "Edit Location Count",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${item.sku} · ${item.name}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(onClick = { if (!isSaving) onDismiss() }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close location dialog",
                        )
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)

                // Scrollable Body
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Row 1: Predefined Location Dropdown (full width for clear text) + Warehouse / Depot
                    SearchableDropdownField(
                        label = "Location *",
                        selectedLabel = locationName.ifBlank { "Select Location…" },
                        options = locationDropdownOptions,
                        selectedValue = locationName,
                        onSelect = { chosen -> locationName = chosen },
                        leadingIcon = Icons.Rounded.LocationOn,
                        enableSearch = true,
                        compact = false,
                        searchPlaceholder = "Search Dock, Block, Rack…",
                        fieldTestTag = "location_dialog_name_dropdown",
                    )
                    if (warehouses.isNotEmpty()) {
                        val selectedWhLabel = warehouses.firstOrNull { it.id == warehouseId }
                            ?.let { "${it.code} · ${it.name}" }
                            ?: warehouseName.ifBlank { "Unassigned Depot" }
                        SearchableDropdownField(
                            label = "Warehouse / Depot",
                            selectedLabel = selectedWhLabel,
                            options = warehouseOptions,
                            selectedValue = warehouseId,
                            onSelect = { chosenId ->
                                val chosen = warehouses.firstOrNull { it.id == chosenId }
                                warehouseId = chosenId
                                warehouseName = chosen?.name.orEmpty()
                            },
                            leadingIcon = Icons.Rounded.Warehouse,
                            enableSearch = warehouses.size > 4,
                            compact = false,
                            fieldTestTag = "location_dialog_warehouse_dropdown",
                        )
                    }

                    // Row 2: Package Multiplier Calculator (+ Add Line)
                    PackageMultiplierCalculator(
                        itemKey = "loc_dialog_${item.id}_${editingRow?.key ?: 0}",
                        itemUom = resolvedUom,
                        defaultUnitsPerPkg = item.qtyOfPkg,
                        existingSummary = packageSummary,
                        compact = true,
                        clearSignal = calcClearSignal,
                        maxSummaryLength = 160,
                        testTagPrefix = "location_dialog_pkg_calc",
                        onCalculatedChange = { total, pkgSummary ->
                            quantityText = formatQty(total)
                            packageSummary = pkgSummary
                        },
                        onPackageSummaryCleared = {
                            packageSummary = ""
                        },
                    )

                    // Row 3: Manual Qty + Location Total badge
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = quantityText,
                            onValueChange = { input ->
                                sanitizeDecimalInput(input, maxWholeDigits = 9, maxDecimals = 3)?.let { clean ->
                                    quantityText = clean
                                    packageSummary = ""
                                }
                            },
                            label = { Text("Location Qty ($resolvedUom) *") },
                            placeholder = { Text("0.000") },
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                            ).tabularMono(),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier
                                .weight(1.1f)
                                .testTag("location_dialog_qty_input"),
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                            modifier = Modifier.weight(0.9f),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                horizontalAlignment = Alignment.End,
                            ) {
                                Text(
                                    text = "LOCATION TOTAL",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "${formatDisplayQty(parsedQty ?: 0.0)} $resolvedUom",
                                    style = MaterialTheme.typography.titleSmall.tabularMono(),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                // Sticky Bottom Actions
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ErpSecondaryButton(
                        onClick = onDismiss,
                        enabled = !isSaving,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Cancel", style = MaterialTheme.typography.labelLarge)
                    }
                    ErpPrimaryButton(
                        onClick = {
                            onSave(
                                locationName.trim(),
                                parsedQty ?: 0.0,
                                warehouseId,
                                warehouseName,
                                packageSummary.trim(),
                            )
                        },
                        enabled = canSave,
                        modifier = Modifier
                            .weight(1.3f)
                            .testTag("location_dialog_save_button"),
                    ) {
                        Text(
                            text = if (editingRow == null) "Add Location" else "Update Location",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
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
    val actionHeight = ErpTokens.ButtonHeight
    val haptics = LocalHapticFeedback.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (item.isCounted && !isSessionLocked) {
            TextButton(
                onClick = onClear,
                enabled = !isSaving,
                shape = ErpTokens.ButtonShape,
                modifier = Modifier
                    .height(actionHeight)
                    .testTag("clear_physical_count_button"),
            ) {
                Text("Clear", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
            }
        }
        ErpSecondaryButton(
            onClick = onDismiss,
            enabled = !isSaving,
            modifier = Modifier.weight(1f),
        ) {
            Text(if (isSessionLocked) "Close" else "Cancel", style = MaterialTheme.typography.labelLarge)
        }
        if (!isSessionLocked) {
            ErpPrimaryButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSave()
                },
                enabled = !isSaving && canSave,
                modifier = Modifier
                    .weight(1.3f)
                    .testTag("save_physical_count_button"),
            ) {
                Text(if (isSaving) "Saving…" else "Save & Log", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

internal data class StockCountDraftState(
    val goodText: String,
    val damagedText: String,
    val notesText: String,
    val selectedVarianceReason: String,
    val isGoodDirty: Boolean,
    val isDamagedDirty: Boolean,
    val isNotesDirty: Boolean,
    val isVarianceReasonDirty: Boolean,
)

internal fun reconcileStockCountDraftFromRemote(
    item: InventoryItem,
    current: StockCountDraftState,
    justSavedReveal: Boolean,
): StockCountDraftState {
    if (item.physicalCountQty == null || justSavedReveal) {
        return current
    }
    return current.copy(
        goodText = if (!current.isGoodDirty) {
            item.effectiveGoodCountQty?.let { formatQty(it) }.orEmpty()
        } else {
            current.goodText
        },
        damagedText = if (!current.isDamagedDirty) {
            formatQty(item.effectiveDamagedCountQty ?: 0.0)
        } else {
            current.damagedText
        },
        notesText = if (!current.isNotesDirty && current.notesText.isBlank() && item.countNotes.isNotBlank()) {
            item.countNotes
        } else {
            current.notesText
        },
        selectedVarianceReason = if (!current.isVarianceReasonDirty) {
            item.varianceReason
        } else {
            current.selectedVarianceReason
        },
    )
}

