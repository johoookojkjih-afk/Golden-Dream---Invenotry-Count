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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Warehouse
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.Warehouse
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
import com.example.util.QuantityAndSortUtils.formatDisplayQty
import com.example.util.QuantityAndSortUtils.roundQty3

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WarehousesScreen(
    uiState: UiState<WarehousesUiModel>,
    isSaving: Boolean,
    onSaveWarehouse: (
        editing: Warehouse?,
        code: String,
        name: String,
        location: String,
        managerName: String,
        isDefault: Boolean,
        notes: String,
        onComplete: () -> Unit,
    ) -> Unit,
    onDeleteWarehouse: (Warehouse) -> Unit,
    onViewWarehouseInventory: (Warehouse) -> Unit,
    showAddDialogExternal: Boolean,
    onDismissAddDialogExternal: () -> Unit,
    onRefresh: () -> Unit = {},
    onLoadMore: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var editingWarehouse by remember { mutableStateOf<Warehouse?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var deletingWarehouse by remember { mutableStateOf<Warehouse?>(null) }
    val haptics = LocalHapticFeedback.current

    val dialogOpen = showCreateDialog || showAddDialogExternal || editingWarehouse != null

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
                    SyncErrorStateCard(
                        title = "Unable to Load Warehouses",
                        message = uiState.message,
                        onRetry = onRefresh,
                        modifier = Modifier.widthIn(max = 460.dp),
                    )
                }
            }

            is UiState.Success -> {
                val model = uiState.data
                val displayDensity = LocalDisplayDensity.current
                val layout = rememberErpLayoutMetrics()
                val horizontalPad = layout.screenHorizontalPad
                val sectionGap = layout.elementGap
                val totalWarehouses = model.warehouses.size
                val assignedSkus = model.itemCountByWarehouse.values.sum()
                val totalUnits = roundQty3(model.stockUnitsByWarehouse.values.sum())
                val canManageWarehouses = model.isSupervisorOrOwner

                BoxWithConstraints(
                    modifier = Modifier
                        .widthIn(max = 920.dp)
                        .fillMaxSize(),
                ) {
                    val availableTableWidth = (maxWidth - (horizontalPad * 2)).coerceAtLeast(240.dp)
                    val tableMetrics = rememberFittedWarehouseTableMetrics(
                        warehouses = model.warehouses,
                        itemCountByWarehouse = model.itemCountByWarehouse,
                        stockUnitsByWarehouse = model.stockUnitsByWarehouse,
                        availableWidth = availableTableWidth,
                        density = displayDensity,
                        showActions = canManageWarehouses,
                    )
                    val tableScrollState = rememberScrollState()

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = horizontalPad, end = horizontalPad, top = layout.screenTopPad, bottom = 96.dp),
                        verticalArrangement = Arrangement.Top,
                    ) {
                    if (model.syncErrorMessage != null) {
                        item(key = "wh_sync_error_banner", contentType = "sync_error_banner") {
                            AuxiliarySyncErrorBanner(
                                warehousesError = model.syncErrorMessage,
                                onRetry = onRefresh,
                                modifier = Modifier.padding(bottom = sectionGap),
                            )
                        }
                    }

                    item(key = "wh_header_metrics", contentType = "metrics_row") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = sectionGap),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            WarehouseStatCard(
                                label = "WAREHOUSES",
                                value = totalWarehouses.toString(),
                                accentColor = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f),
                            )
                            WarehouseStatCard(
                                label = "ASSIGNED SKUs",
                                value = assignedSkus.toString(),
                                accentColor = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.weight(1f),
                            )
                            WarehouseStatCard(
                                label = "STORED UNITS",
                                value = formatDisplayQty(totalUnits),
                                accentColor = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    item(key = "wh_action_bar", contentType = "action_bar") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = sectionGap),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Managed Facilities",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "Tap any warehouse row to inspect its assigned inventory",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            if (canManageWarehouses) {
                                ErpPrimaryButton(
                                    onClick = { showCreateDialog = true },
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                    modifier = Modifier.testTag("add_warehouse_button"),
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Add Warehouse")
                                }
                            }
                        }
                    }

                    if (model.warehouses.isEmpty()) {
                        item(key = "empty_warehouses", contentType = "empty_state") {
                            ErpEmptyState(
                                icon = Icons.Rounded.Warehouse,
                                title = "No warehouses configured",
                                subtitle = if (canManageWarehouses) {
                                    "Create your first physical warehouse or store to organize inventory locations across your team."
                                } else {
                                    "Ask a workspace Supervisor or Owner to configure warehouse locations."
                                },
                                actionLabel = if (canManageWarehouses) "Create Warehouse" else null,
                                onAction = if (canManageWarehouses) {
                                    { showCreateDialog = true }
                                } else {
                                    null
                                },
                            )
                        }
                    } else {
                        stickyHeader(key = "wh_table_header", contentType = "table_header") {
                            WarehousesTableHeader(
                                metrics = tableMetrics,
                                horizontalScrollState = tableScrollState,
                            )
                        }

                        itemsIndexed(
                            items = model.warehouses,
                            key = { _, wh -> wh.id },
                            contentType = { _, _ -> "warehouse_row" },
                        ) { index, warehouse ->
                            val skuCount = model.itemCountByWarehouse[warehouse.id] ?: 0
                            val unitCount = model.stockUnitsByWarehouse[warehouse.id] ?: 0.0
                            val canDelete = canManageWarehouses && (model.warehouses.size > 1 || skuCount == 0)
                            val deleteEnabled = !model.isSessionLocked
                            val onViewClick = remember(warehouse.id) { { onViewWarehouseInventory(warehouse) } }
                            val onEditClick = remember(warehouse.id) { { editingWarehouse = warehouse } }
                            val onDeleteClick = remember(warehouse.id) { { deletingWarehouse = warehouse } }

                            WarehouseTableRow(
                                warehouse = warehouse,
                                rowIndex = index,
                                isLastRow = index == model.warehouses.lastIndex,
                                metrics = tableMetrics,
                                horizontalScrollState = tableScrollState,
                                skuCount = skuCount,
                                unitCount = unitCount,
                                canDelete = canDelete,
                                deleteEnabled = deleteEnabled,
                                onViewStock = onViewClick,
                                onEdit = onEditClick,
                                onDelete = onDeleteClick,
                            )
                        }
                    }

                    if (model.hasMoreItems || model.isLoadingMore || model.isOfflineCacheEnd) {
                        item(key = "warehouses_load_more", contentType = "pagination_footer") {
                            PaginationFooterRow(
                                shownCount = model.loadedSkusCount,
                                totalLoadedCount = model.loadedSkusCount,
                                hasMoreItems = model.hasMoreItems,
                                isLoadingMore = model.isLoadingMore,
                                hasMoreLocal = false,
                                isOfflineCacheEnd = model.isOfflineCacheEnd,
                                itemLabel = "loaded SKUs",
                                testTagPrefix = "warehouses",
                                onLoadMore = onLoadMore,
                            )
                        }
                    }
                }
                }
            }
        }
    }

    if (dialogOpen) {
        val target = editingWarehouse
        val nextCodeIdx = ((uiState as? UiState.Success)?.data?.warehouses?.size ?: 0) + 1
        WarehouseFormDialog(
            editingWarehouse = target,
            suggestedCode = "WH-${nextCodeIdx.toString().padStart(2, '0')}",
            isSaving = isSaving,
            onDismiss = {
                showCreateDialog = false
                editingWarehouse = null
                onDismissAddDialogExternal()
            },
            onSave = { code, name, location, manager, isDefault, notes ->
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onSaveWarehouse(target, code, name, location, manager, isDefault, notes) {
                    showCreateDialog = false
                    editingWarehouse = null
                    onDismissAddDialogExternal()
                }
            },
        )
    }

    deletingWarehouse?.let { wh ->
        val successModel = (uiState as? UiState.Success)?.data
        val skuCount = successModel?.itemCountByWarehouse?.get(wh.id) ?: 0
        val sessionLocked = successModel?.isSessionLocked == true
        AlertDialog(
            onDismissRequest = { deletingWarehouse = null },
            shape = ErpTokens.DialogShape,
            title = { Text("Delete ${wh.name}?") },
            text = {
                Text(
                    when {
                        sessionLocked -> LOCKED_SESSION_DELETE_WAREHOUSE_MESSAGE
                        skuCount > 0 -> "$skuCount item(s) are currently assigned to this warehouse. Deleting it will reassign those items to your remaining default warehouse."
                        else -> "This removes the warehouse across all synced team devices."
                    },
                )
            },
            confirmButton = {
                ErpDangerButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        deletingWarehouse = null
                        onDeleteWarehouse(wh)
                    },
                    enabled = !sessionLocked,
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingWarehouse = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun WarehouseStatCard(
    label: String,
    value: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    ErpCard(
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
        modifier = modifier,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.sp).tabularMono(),
                color = accentColor,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Immutable
data class WarehouseTableColumnMetrics(
    val isCompact: Boolean,
    val rowHeight: Dp,
    val headerHeight: Dp,
    val cellHorizontalPad: Dp,
    val codeWidth: Dp,
    val nameWidth: Dp,
    val locationWidth: Dp,
    val skuCountWidth: Dp,
    val totalQtyWidth: Dp,
    val actionsWidth: Dp,
    val totalTableWidth: Dp,
)

fun computeWarehouseTableMetrics(
    availableWidth: Dp,
    density: DisplayDensity,
    showActions: Boolean = true,
): WarehouseTableColumnMetrics {
    val isCompact = density == DisplayDensity.COMPACT || availableWidth < 370.dp
    val rowHeight = 48.dp
    val headerHeight = if (isCompact) 32.dp else 36.dp
    val cellPad = if (isCompact) 3.dp else 5.dp
    val codeWidth = if (isCompact) 62.dp else 74.dp
    val baseNameWidth = if (isCompact) 112.dp else 148.dp
    val locationWidth = if (isCompact) 76.dp else 96.dp
    val skuCountWidth = if (isCompact) 38.dp else 46.dp
    val totalQtyWidth = if (isCompact) 76.dp else 88.dp
    val actionsWidth = if (showActions) (if (isCompact) 96.dp else 100.dp) else 0.dp

    val baseMinWidth = (cellPad * 2) +
        codeWidth +
        baseNameWidth +
        locationWidth +
        skuCountWidth +
        totalQtyWidth +
        actionsWidth
    val resolvedTotal = maxOf(availableWidth, baseMinWidth)
    val extraWidth = (resolvedTotal - baseMinWidth).coerceAtLeast(0.dp)

    return WarehouseTableColumnMetrics(
        isCompact = isCompact,
        rowHeight = rowHeight,
        headerHeight = headerHeight,
        cellHorizontalPad = cellPad,
        codeWidth = codeWidth,
        nameWidth = baseNameWidth + extraWidth,
        locationWidth = locationWidth,
        skuCountWidth = skuCountWidth,
        totalQtyWidth = totalQtyWidth,
        actionsWidth = actionsWidth,
        totalTableWidth = resolvedTotal,
    )
}

@Composable
private fun rememberFittedWarehouseTableMetrics(
    warehouses: List<Warehouse>,
    itemCountByWarehouse: Map<String, Int>,
    stockUnitsByWarehouse: Map<String, Double>,
    availableWidth: Dp,
    density: DisplayDensity,
    showActions: Boolean = true,
): WarehouseTableColumnMetrics {
    val base = remember(availableWidth, density, showActions) {
        computeWarehouseTableMetrics(availableWidth, density, showActions)
    }
    if (warehouses.isEmpty()) return base

    val textMeasurer = rememberTextMeasurer()
    val composeDensity = LocalDensity.current
    val typography = MaterialTheme.typography

    return remember(warehouses, itemCountByWarehouse, stockUnitsByWarehouse, base, composeDensity) {
        val headerStyle = typography.labelSmall.copy(
            fontSize = if (base.isCompact) 9.sp else 10.sp,
            fontWeight = FontWeight.Bold,
        )
        val cellStyle = typography.labelSmall.copy(
            fontSize = if (base.isCompact) 9.5.sp else 10.5.sp,
        ).tabularMono()

        val codeCand = longestVisualCandidate(warehouses.asSequence().map { it.code }, "WH01")
        val codeW = measureFittedColumnDp(textMeasurer, composeDensity, "CODE", headerStyle, codeCand, cellStyle, 14.dp, 52.dp, 96.dp)

        val locCand = longestVisualCandidate(warehouses.asSequence().map { it.location.ifBlank { "—" } }, "Zone")
        val locW = measureFittedColumnDp(textMeasurer, composeDensity, "LOCATION", headerStyle, locCand, cellStyle, 10.dp, 54.dp, 120.dp)

        val skuCand = longestVisualCandidate(warehouses.asSequence().map { (itemCountByWarehouse[it.id] ?: 0).toString() }, "0")
        val skuW = measureFittedColumnDp(textMeasurer, composeDensity, "SKUs", headerStyle, skuCand, cellStyle, 10.dp, 36.dp, 64.dp)

        val qtyCand = longestVisualCandidate(warehouses.asSequence().map { formatDisplayQty(stockUnitsByWarehouse[it.id] ?: 0.0) }, "0")
        val qtyW = measureFittedColumnDp(textMeasurer, composeDensity, "TOTAL QTY", headerStyle, qtyCand, cellStyle, 10.dp, 62.dp, 128.dp)

        val fixedWithoutName = (base.cellHorizontalPad * 2) + codeW + locW + skuW + qtyW + base.actionsWidth
        val nameW = (availableWidth - fixedWithoutName).coerceAtLeast(if (base.isCompact) 120.dp else 148.dp)
        val total = maxOf(availableWidth, fixedWithoutName + nameW)

        base.copy(
            codeWidth = codeW,
            nameWidth = nameW,
            locationWidth = locW,
            skuCountWidth = skuW,
            totalQtyWidth = qtyW,
            totalTableWidth = total,
        )
    }
}

@Composable
private fun WarehousesTableHeader(
    metrics: WarehouseTableColumnMetrics,
    horizontalScrollState: ScrollState,
) {
    val headerShape = RoundedCornerShape(topStart = ErpTokens.CardRadius, topEnd = ErpTokens.CardRadius)
    val headerFont = if (metrics.isCompact) 9.sp else 10.sp

    Box(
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
            .testTag("warehouses_table_header"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(horizontalScrollState)
                .width(metrics.totalTableWidth)
                .heightIn(min = metrics.headerHeight)
                .padding(horizontal = metrics.cellHorizontalPad, vertical = 4.dp),
        ) {
            Text(
                text = "CODE",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = headerFont),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                modifier = Modifier
                    .width(metrics.codeWidth)
                    .padding(horizontal = 3.dp),
            )
            Text(
                text = "WAREHOUSE NAME",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = headerFont),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                modifier = Modifier
                    .width(metrics.nameWidth)
                    .padding(horizontal = 3.dp),
            )
            Text(
                text = "LOCATION",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = headerFont),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier
                    .width(metrics.locationWidth)
                    .padding(horizontal = 3.dp),
            )
            Text(
                text = "SKUs",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = headerFont),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                maxLines = 1,
                modifier = Modifier
                    .width(metrics.skuCountWidth)
                    .padding(horizontal = 3.dp),
            )
            Text(
                text = "TOTAL QTY",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = headerFont),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.End,
                maxLines = 1,
                modifier = Modifier
                    .width(metrics.totalQtyWidth)
                    .padding(horizontal = 3.dp),
            )
            if (metrics.actionsWidth > 0.dp) {
                Text(
                    text = "ACT",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = headerFont),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.width(metrics.actionsWidth),
                )
            }
        }
    }
}

@Composable
private fun WarehouseTableRow(
    warehouse: Warehouse,
    rowIndex: Int,
    isLastRow: Boolean,
    metrics: WarehouseTableColumnMetrics,
    horizontalScrollState: ScrollState,
    skuCount: Int,
    unitCount: Double,
    canDelete: Boolean,
    deleteEnabled: Boolean,
    onViewStock: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val semantic = LocalErpSemanticColors.current
    val rowBg = if (rowIndex % 2 == 0) {
        MaterialTheme.colorScheme.surface
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val cellFont = if (metrics.isCompact) 9.5.sp else 10.5.sp
    val nameFont = if (metrics.isCompact) 10.sp else 11.sp
    val rowShape = if (isLastRow) {
        RoundedCornerShape(bottomStart = ErpTokens.CardRadius, bottomEnd = ErpTokens.CardRadius)
    } else {
        RoundedCornerShape(0.dp)
    }
    val borderColor = if (warehouse.isDefault) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.outline
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(rowBg)
            .border(width = 0.5.dp, color = borderColor, shape = rowShape)
            .clickable(onClick = onViewStock)
            .testTag("warehouse_card_${warehouse.id}"),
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
            // Col 1: Code + DEFAULT pill + pending sync icon
            Column(
                modifier = Modifier
                    .width(metrics.codeWidth)
                    .padding(horizontal = 3.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = warehouse.code,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = cellFont).tabularMono(),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false,
                    )
                    if (warehouse.hasPendingWrites) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = "Queued for sync",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(11.dp),
                        )
                    }
                }
                if (warehouse.isDefault) {
                    Surface(
                        color = semantic.matchBg,
                        shape = RoundedCornerShape(4.dp),
                    ) {
                        Text(
                            text = "DEFAULT",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                            fontWeight = FontWeight.Bold,
                            color = semantic.matchFg,
                            modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp),
                        )
                    }
                }
            }

            // Col 2: Name (+ Supervisor subtitle if present)
            Column(
                modifier = Modifier
                    .width(metrics.nameWidth)
                    .padding(horizontal = 3.dp),
            ) {
                Text(
                    text = warehouse.name,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = nameFont,
                        lineHeight = if (metrics.isCompact) 13.sp else 14.sp,
                    ),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (warehouse.managerName.isNotBlank()) {
                    Text(
                        text = "Sup: ${warehouse.managerName}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Col 3: Location
            Text(
                text = warehouse.location.ifBlank { "—" },
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = cellFont,
                    lineHeight = 13.sp,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .width(metrics.locationWidth)
                    .padding(horizontal = 3.dp),
            )

            // Col 4: SKUs
            Text(
                text = skuCount.toString(),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = cellFont).tabularMono(),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .width(metrics.skuCountWidth)
                    .padding(horizontal = 3.dp),
            )

            // Col 5: Total Qty
            Text(
                text = formatDisplayQty(unitCount),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = cellFont).tabularMono(),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.End,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .width(metrics.totalQtyWidth)
                    .padding(horizontal = 3.dp),
            )

            // Col 6: Accessible 48dp Edit + Delete Actions (Supervisor / Owner only)
            if (metrics.actionsWidth > 0.dp) {
                val btnSize = 48.dp
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.width(metrics.actionsWidth),
                ) {
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier
                            .size(btnSize)
                            .testTag("edit_warehouse_${warehouse.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Modify ${warehouse.name}",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    if (canDelete) {
                        IconButton(
                            onClick = onDelete,
                            enabled = deleteEnabled,
                            modifier = Modifier
                                .size(btnSize)
                                .testTag("delete_warehouse_${warehouse.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = if (deleteEnabled) {
                                    "Delete ${warehouse.name}"
                                } else {
                                    LOCKED_SESSION_DELETE_WAREHOUSE_MESSAGE
                                },
                                tint = if (deleteEnabled) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                },
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WarehouseFormDialog(
    editingWarehouse: Warehouse?,
    suggestedCode: String,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        code: String,
        name: String,
        location: String,
        managerName: String,
        isDefault: Boolean,
        notes: String,
    ) -> Unit,
) {
    var code by remember(editingWarehouse) {
        mutableStateOf(editingWarehouse?.code ?: suggestedCode)
    }
    var name by remember(editingWarehouse) {
        mutableStateOf(editingWarehouse?.name.orEmpty())
    }
    var location by remember(editingWarehouse) {
        mutableStateOf(editingWarehouse?.location.orEmpty())
    }
    var manager by remember(editingWarehouse) {
        mutableStateOf(editingWarehouse?.managerName.orEmpty())
    }
    var isDefault by remember(editingWarehouse) {
        mutableStateOf(editingWarehouse?.isDefault ?: false)
    }
    var notes by remember(editingWarehouse) {
        mutableStateOf(editingWarehouse?.notes.orEmpty())
    }

    val canSave = name.trim().length >= 2 && code.trim().isNotBlank() && !isSaving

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
                .padding(horizontal = 12.dp, vertical = 16.dp)
                .widthIn(max = 560.dp)
                .heightIn(max = 640.dp)
                .erpSoftCardShadow(shape = ErpTokens.DialogShape, elevation = 4.dp)
                .testTag("warehouse_form_dialog"),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Sticky Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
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
                                imageVector = Icons.Rounded.Warehouse,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier
                                    .padding(6.dp)
                                    .size(18.dp),
                            )
                        }
                        Text(
                            text = if (editingWarehouse == null) "Add Warehouse" else "Modify Warehouse",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = { if (!isSaving) onDismiss() }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close warehouse dialog",
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

                // 2-Column Scrollable Body
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Row 1 (2 columns): Code + Name
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = code,
                            onValueChange = { if (it.length <= 24) code = it.uppercase() },
                            label = { Text("Code *") },
                            placeholder = { Text("WH-02") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(0.85f)
                                .testTag("warehouse_code_input"),
                        )
                        OutlinedTextField(
                            value = name,
                            onValueChange = { if (it.length <= 60) name = it },
                            label = { Text("Warehouse Name *") },
                            placeholder = { Text("Raw Material Depot") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1.35f)
                                .testTag("warehouse_name_input"),
                        )
                    }

                    // Row 2 (2 columns): Location / Zone + Supervisor / Manager
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = location,
                            onValueChange = { if (it.length <= 100) location = it },
                            label = { Text("Location / Zone") },
                            placeholder = { Text("Building B · Dock 3") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = manager,
                            onValueChange = { if (it.length <= 60) manager = it },
                            label = { Text("Supervisor / Manager") },
                            placeholder = { Text("Bilal Ahmed") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    // Row 3: Set as Default Switch
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Set as Default Warehouse",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Switch(
                                checked = isDefault,
                                onCheckedChange = { isDefault = it },
                            )
                        }
                    }

                    // Row 4: Notes
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { if (it.length <= 300) notes = it },
                        label = { Text("Notes (optional)") },
                        minLines = 2,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // Sticky Action Row
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ErpSecondaryButton(
                        onClick = onDismiss,
                        enabled = !isSaving,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Cancel")
                    }
                    ErpPrimaryButton(
                        onClick = {
                            onSave(
                                code.trim().uppercase(),
                                name.trim(),
                                location.trim(),
                                manager.trim(),
                                isDefault,
                                notes.trim(),
                            )
                        },
                        enabled = canSave,
                        modifier = Modifier
                            .weight(1.3f)
                            .testTag("save_warehouse_button"),
                    ) {
                        Text(if (isSaving) "Saving…" else if (editingWarehouse == null) "Add Warehouse" else "Save")
                    }
                }
            }
        }
    }
}
