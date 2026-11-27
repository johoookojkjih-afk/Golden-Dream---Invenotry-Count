package com.example.ui.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Warehouse
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.InventoryItem
import com.example.data.model.StockBatch
import com.example.data.model.Warehouse
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CrimsonSoft
import com.example.ui.theme.DisplayDensity
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.EmeraldSync
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalDisplayDensity
import com.example.util.BatchTableColumn
import com.example.util.QuantityAndSortUtils.formatQty
import com.example.util.QuantityAndSortUtils.isValidIsoDate
import com.example.util.QuantityAndSortUtils.isoDateToUtcMillis
import com.example.util.QuantityAndSortUtils.parseDecimalOrNull
import com.example.util.QuantityAndSortUtils.sanitizeDecimalInput
import com.example.util.QuantityAndSortUtils.utcMillisToIsoDate
import com.example.util.TableColumnPreferences

val BATCH_UOM_PRESETS = listOf("kg", "drum", "bags", "pcs", "liters", "g", "boxes", "pallets")

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BatchesScreen(
    uiState: UiState<BatchesUiModel>,
    warehouses: List<Warehouse> = emptyList(),
    isSaving: Boolean,
    onSearchChange: (String) -> Unit,
    onFilterSelect: (BatchFilter) -> Unit,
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
        onComplete: () -> Unit,
    ) -> Unit,
    onDeleteBatch: (StockBatch) -> Unit,
    showAddDialogExternal: Boolean = false,
    onDismissAddDialogExternal: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showAddDialog by remember { mutableStateOf(false) }
    var editingBatch by remember { mutableStateOf<StockBatch?>(null) }
    var deletingBatch by remember { mutableStateOf<StockBatch?>(null) }
    var showColumnPicker by remember { mutableStateOf(false) }
    var visibleColumns by remember {
        mutableStateOf(TableColumnPreferences.loadBatchColumns(context))
    }

    val dialogOpen = showAddDialog || showAddDialogExternal || editingBatch != null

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
                val horizontalPad = if (isCompact) 10.dp else 14.dp
                val sectionGap = if (isCompact) 8.dp else 10.dp
                val tableScrollState = rememberScrollState()

                val displayedBatches = model.tableBatches

                val filterOptions = remember {
                    BatchFilter.entries.map { DropdownOption(it, it.label) }
                }

                BoxWithConstraints(
                    modifier = Modifier
                        .widthIn(max = 960.dp)
                        .fillMaxSize(),
                ) {
                    val tableMetrics = computeBatchTableMetrics(
                        availableWidth = (maxWidth - (horizontalPad * 2)).coerceAtLeast(240.dp),
                        density = displayDensity,
                        showActions = true,
                        visibleColumns = visibleColumns,
                    )

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = horizontalPad, end = horizontalPad, top = 8.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.Top,
                    ) {
                        item(key = "batches_summary", contentType = "summary_card") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = sectionGap),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                BatchStatTile(
                                    title = "TOTAL",
                                    value = model.allBatches.size.toString(),
                                    accent = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f),
                                )
                                BatchStatTile(
                                    title = "≤30D",
                                    value = model.expiringSoonCount.toString(),
                                    accent = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.weight(1f),
                                )
                                BatchStatTile(
                                    title = "EXPIRED",
                                    value = model.expiredCount.toString(),
                                    accent = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.weight(1f),
                                )
                                BatchStatTile(
                                    title = "NO EXP",
                                    value = model.noExpiryCount.toString(),
                                    accent = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        item(key = "batch_filters", contentType = "filter_bar") {
                            CompactFilterDropdown(
                                prefixLabel = "Expiry Filter",
                                selectedValue = model.selectedFilter,
                                options = filterOptions,
                                onSelect = onFilterSelect,
                                isActiveFilter = model.selectedFilter != BatchFilter.ALL,
                                testTag = "batch_filter_dropdown",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = sectionGap),
                            )
                        }

                        if (model.allBatches.isEmpty()) {
                            item(key = "empty_batches", contentType = "empty_state") {
                                EmptyBatchesCard(
                                    hasAnyBatches = false,
                                    searchQuery = model.searchQuery,
                                    canAddBatch = model.items.isNotEmpty(),
                                    onAddBatch = { showAddDialog = true },
                                    onClearFilters = {
                                        onSearchChange("")
                                        onFilterSelect(BatchFilter.ALL)
                                    },
                                )
                            }
                        } else {
                            stickyHeader(key = "batches_table_header", contentType = "table_header") {
                                BatchesErpTableHeader(
                                    metrics = tableMetrics,
                                    horizontalScrollState = tableScrollState,
                                    searchQuery = model.searchQuery,
                                    onSearchChange = onSearchChange,
                                    filteredCount = displayedBatches.size,
                                    totalCount = model.allBatches.size,
                                    showColumnHeaders = displayedBatches.isNotEmpty(),
                                    onOpenColumnPicker = { showColumnPicker = true },
                                )
                            }

                            if (displayedBatches.isEmpty()) {
                                item(key = "empty_filtered_batches", contentType = "empty_state") {
                                    EmptyBatchesCard(
                                        hasAnyBatches = true,
                                        searchQuery = model.searchQuery,
                                        canAddBatch = model.items.isNotEmpty(),
                                        onAddBatch = { showAddDialog = true },
                                        onClearFilters = {
                                            onSearchChange("")
                                            onFilterSelect(BatchFilter.ALL)
                                        },
                                    )
                                }
                            } else {
                                itemsIndexed(
                                    items = displayedBatches,
                                    key = { _, batch -> batch.id },
                                    contentType = { _, _ -> "batch_row" },
                                ) { index, batch ->
                                    BatchesErpTableRow(
                                        batch = batch,
                                        rowIndex = index,
                                        isLastRow = index == displayedBatches.lastIndex,
                                        metrics = tableMetrics,
                                        horizontalScrollState = tableScrollState,
                                        onEdit = { editingBatch = batch },
                                        onDelete = { deletingBatch = batch },
                                    )
                                }
                            }
                        }
                    }
                }

                if (showColumnPicker) {
                    ColumnVisibilityDialog(
                        title = "Customize Batch Table Columns",
                        allColumns = BatchTableColumn.entries,
                        visibleColumns = visibleColumns,
                        columnLabel = { it.label },
                        onColumnsChange = { updated ->
                            visibleColumns = updated
                            TableColumnPreferences.saveBatchColumns(context, updated)
                        },
                        onResetDefault = {
                            visibleColumns = TableColumnPreferences.defaultBatchColumns
                            TableColumnPreferences.saveBatchColumns(context, visibleColumns)
                        },
                        onDismiss = { showColumnPicker = false },
                    )
                }

                if (dialogOpen) {
                    val itemsList = model.items
                    val preselectedItem = editingBatch?.let { b ->
                        itemsList.firstOrNull { it.id == b.itemId }
                            ?: InventoryItem(
                                id = b.itemId,
                                workspaceId = b.workspaceId,
                                warehouseId = b.warehouseId,
                                warehouseName = b.warehouseName,
                                name = b.itemName,
                                sku = b.sku,
                                uom = b.uom,
                            )
                    }
                    BatchFormDialog(
                        editingBatch = editingBatch,
                        availableItems = itemsList,
                        preselectedItem = preselectedItem,
                        warehouses = warehouses,
                        isSaving = isSaving,
                        onDismiss = {
                            showAddDialog = false
                            editingBatch = null
                            onDismissAddDialogExternal()
                        },
                        onSave = { item, batchNo, receivedDate, mfgDate, expDate, qty, uom, pkgSummary, notes, whId, whName ->
                            onSaveBatch(
                                editingBatch,
                                item,
                                batchNo,
                                receivedDate,
                                mfgDate,
                                expDate,
                                qty,
                                uom,
                                pkgSummary,
                                notes,
                                whId,
                                whName,
                            ) {
                                showAddDialog = false
                                editingBatch = null
                                onDismissAddDialogExternal()
                            }
                        },
                    )
                }
            }
        }
    }

    deletingBatch?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingBatch = null },
            title = { Text("Delete batch ${target.batchNumber}?") },
            text = {
                val dateNote = target.expiryDate.takeIf { it.isNotBlank() }?.let { "exp $it" }
                    ?: target.receivedDate.takeIf { it.isNotBlank() }?.let { "rcvd $it" }
                    ?: "no expiry"
                Text("Removes lot ${target.batchNumber} (${formatQty(target.quantity)} ${target.uom}, $dateNote) from ${target.itemName}.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteBatch(target)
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
private fun EmptyBatchesCard(
    hasAnyBatches: Boolean,
    searchQuery: String,
    canAddBatch: Boolean,
    onAddBatch: () -> Unit,
    onClearFilters: () -> Unit,
) {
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Science,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(44.dp),
            )
            Text(
                text = when {
                    !hasAnyBatches -> "No batch or expiry records yet"
                    searchQuery.isNotBlank() -> "No batches match \"${searchQuery.trim()}\""
                    else -> "No batches match this expiry filter"
                },
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Track separate chemical/packaging batches by Batch No., Manufacture Date, Expiry Date, and unit quantities (kg, drum, bags, pcs).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (hasAnyBatches) {
                OutlinedButton(
                    onClick = onClearFilters,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("Reset Filter & Search")
                }
            } else if (canAddBatch) {
                Button(
                    onClick = onAddBatch,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Batch Lot")
                }
            }
        }
    }
}

@Composable
private fun BatchStatTile(
    title: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.24f)),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = accent,
            )
        }
    }
}

private const val CUSTOM_WH_SENTINEL = "__CUSTOM_WAREHOUSE__"

private enum class BatchDateFieldTarget(val title: String) {
    RECEIVED("Select Received Date"),
    MFG("Select Manufacture Date"),
    EXPIRY("Select Expiry Date"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatchFormDialog(
    editingBatch: StockBatch?,
    availableItems: List<InventoryItem>,
    preselectedItem: InventoryItem?,
    warehouses: List<Warehouse> = emptyList(),
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (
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
    ) -> Unit,
) {
    var selectedItem by remember(editingBatch, preselectedItem, availableItems) {
        mutableStateOf(preselectedItem ?: availableItems.firstOrNull())
    }

    var batchNumber by remember(editingBatch) { mutableStateOf(editingBatch?.batchNumber.orEmpty()) }
    var receivedDate by remember(editingBatch) {
        mutableStateOf(editingBatch?.receivedDate?.ifBlank { StockBatch.todayIsoDate() } ?: StockBatch.todayIsoDate())
    }
    var manufactureDate by remember(editingBatch) { mutableStateOf(editingBatch?.manufactureDate.orEmpty()) }
    var expiryDate by remember(editingBatch) { mutableStateOf(editingBatch?.expiryDate.orEmpty()) }
    var activeDateTarget by remember { mutableStateOf<BatchDateFieldTarget?>(null) }

    var quantityText by remember(editingBatch) {
        mutableStateOf(editingBatch?.quantity?.let { formatQty(it) }.orEmpty())
    }
    var packageSummary by remember(editingBatch) { mutableStateOf(editingBatch?.packageSummary.orEmpty()) }
    var calcClearSignal by remember(editingBatch) { mutableIntStateOf(0) }
    var uomEdited by remember(editingBatch) { mutableStateOf(editingBatch != null) }
    var warehouseEdited by remember(editingBatch) { mutableStateOf(editingBatch != null) }
    var uom by remember(editingBatch, preselectedItem) {
        mutableStateOf(editingBatch?.uom ?: selectedItem?.uom ?: "kg")
    }
    var warehouseId by remember(editingBatch, preselectedItem) {
        mutableStateOf(editingBatch?.warehouseId?.takeIf { it.isNotBlank() } ?: selectedItem?.warehouseId.orEmpty())
    }
    var warehouseName by remember(editingBatch, preselectedItem) {
        mutableStateOf(editingBatch?.warehouseName?.takeIf { it.isNotBlank() } ?: selectedItem?.warehouseName.orEmpty())
    }
    var useCustomWarehouseInput by remember(editingBatch, warehouses) {
        val currentName = editingBatch?.warehouseName?.takeIf { it.isNotBlank() }
            ?: selectedItem?.warehouseName.orEmpty()
        val matchesExisting = warehouses.any { it.name.equals(currentName, ignoreCase = true) }
        mutableStateOf(warehouses.isEmpty() || (currentName.isNotBlank() && !matchesExisting))
    }
    var notes by remember(editingBatch) { mutableStateOf(editingBatch?.notes.orEmpty()) }

    val parsedQty = parseDecimalOrNull(quantityText)
    val qtyValid = parsedQty != null && parsedQty > 0.0
    val trimmedRcvd = receivedDate.trim()
    val trimmedMfg = manufactureDate.trim()
    val trimmedExp = expiryDate.trim()
    val rcvdDateError = trimmedRcvd.isNotEmpty() && !isValidIsoDate(trimmedRcvd)
    val mfgDateError = trimmedMfg.isNotEmpty() && !isValidIsoDate(trimmedMfg)
    val expFormatError = trimmedExp.isNotEmpty() && !isValidIsoDate(trimmedExp)
    val expOrderError = !expFormatError && !mfgDateError &&
        trimmedMfg.isNotEmpty() && trimmedExp.isNotEmpty() && trimmedExp < trimmedMfg
    val expDateError = expFormatError || expOrderError
    val canSave = selectedItem != null &&
        batchNumber.trim().isNotBlank() &&
        (trimmedRcvd.isNotEmpty() || trimmedExp.isNotEmpty()) &&
        !rcvdDateError &&
        !mfgDateError &&
        !expDateError &&
        qtyValid &&
        !isSaving

    val resolvedDisplayUom = uom.trim().ifBlank { selectedItem?.uom?.ifBlank { "pcs" } ?: "pcs" }

    Dialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.24f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 16.dp)
                .widthIn(max = 560.dp)
                .heightIn(max = 700.dp)
                .testTag("batch_form_dialog"),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Sticky Header
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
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
                                    imageVector = Icons.Rounded.Science,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier
                                        .padding(6.dp)
                                        .size(18.dp),
                                )
                            }
                            Column {
                                Text(
                                    text = if (editingBatch == null) "Add Batch / Lot" else "Edit Batch ${editingBatch.batchNumber}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (selectedItem != null && !(editingBatch == null && preselectedItem == null && availableItems.isNotEmpty())) {
                                    Text(
                                        text = "${selectedItem!!.sku} · ${selectedItem!!.name}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = { if (!isSaving) onDismiss() },
                            enabled = !isSaving,
                            modifier = Modifier.size(44.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close batch form",
                            )
                        }
                    }

                    if (editingBatch == null && preselectedItem == null && availableItems.isNotEmpty()) {
                        val itemOptions = remember(availableItems) {
                            availableItems.map { item ->
                                DropdownOption(
                                    value = item,
                                    label = "${item.sku} · ${item.name}",
                                    subtitle = item.uom.ifBlank { "pcs" },
                                )
                            }
                        }
                        SearchableDropdownField(
                            label = "Item *",
                            selectedLabel = selectedItem?.let { "${it.sku} · ${it.name}" } ?: "Select Item",
                            options = itemOptions,
                            selectedValue = selectedItem,
                            onSelect = { item ->
                                selectedItem = item
                                if (!uomEdited || uom.isBlank()) {
                                    uom = item.uom.ifBlank { "kg" }
                                }
                                if (!warehouseEdited || warehouseName.isBlank()) {
                                    warehouseName = item.warehouseName
                                    warehouseId = item.warehouseId
                                    useCustomWarehouseInput = warehouses.isEmpty() ||
                                        (item.warehouseName.isNotBlank() && warehouses.none {
                                            it.name.equals(item.warehouseName, ignoreCase = true)
                                        })
                                }
                            },
                            enableSearch = availableItems.size > 4,
                            searchPlaceholder = "Search SKU or item name…",
                            fieldTestTag = "batch_item_dropdown",
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                // Scrollable Structured Form Body
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Row 1 (2 columns): Batch / Lot Number + Warehouse / Depot dropdown
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CompactBatchTextField(
                            value = batchNumber,
                            onValueChange = { if (it.length <= 48) batchNumber = it.uppercase() },
                            label = "Batch / Lot No. *",
                            placeholder = "LOT-2026-01",
                            monospace = true,
                            capitalization = KeyboardCapitalization.Characters,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("batch_number_input"),
                        )

                        if (warehouses.isNotEmpty()) {
                            val warehouseOptions = remember(warehouses) {
                                warehouses.map { wh ->
                                    DropdownOption(
                                        value = wh.id,
                                        label = "${wh.code} · ${wh.name}",
                                        subtitle = wh.location,
                                    )
                                } + DropdownOption(
                                    value = CUSTOM_WH_SENTINEL,
                                    label = "Other / Custom Depot",
                                )
                            }
                            val selectedKey = if (useCustomWarehouseInput) {
                                CUSTOM_WH_SENTINEL
                            } else {
                                warehouses.firstOrNull {
                                    it.id == warehouseId || it.name.equals(warehouseName.trim(), ignoreCase = true)
                                }?.id ?: CUSTOM_WH_SENTINEL
                            }
                            val selectedLabel = if (useCustomWarehouseInput) {
                                warehouseName.ifBlank { "Custom Depot" }
                            } else {
                                warehouses.firstOrNull { it.id == selectedKey }?.name
                                    ?: warehouseName.ifBlank { "Select Depot" }
                            }

                            CompactBatchDropdownField(
                                label = "Warehouse / Depot *",
                                selectedText = selectedLabel,
                                options = warehouseOptions,
                                selectedValue = selectedKey,
                                enableSearch = warehouses.size > 4,
                                onSelect = { key ->
                                    warehouseEdited = true
                                    if (key == CUSTOM_WH_SENTINEL) {
                                        useCustomWarehouseInput = true
                                    } else {
                                        useCustomWarehouseInput = false
                                        val chosen = warehouses.firstOrNull { it.id == key }
                                        if (chosen != null) {
                                            warehouseId = chosen.id
                                            warehouseName = chosen.name
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("batch_warehouse_dropdown"),
                            )
                        } else {
                            CompactBatchTextField(
                                value = warehouseName,
                                onValueChange = { input ->
                                    if (input.length <= 60) {
                                        warehouseEdited = true
                                        warehouseName = input
                                    }
                                },
                                label = "Warehouse / Depot *",
                                placeholder = "Main Warehouse",
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("batch_warehouse_input"),
                            )
                        }
                    }

                    if (warehouses.isNotEmpty() && useCustomWarehouseInput) {
                        CompactBatchTextField(
                            value = warehouseName,
                            onValueChange = { input ->
                                if (input.length <= 60) {
                                    warehouseEdited = true
                                    warehouseName = input
                                    warehouseId = warehouses.firstOrNull {
                                        it.name.equals(input.trim(), ignoreCase = true)
                                    }?.id.orEmpty()
                                }
                            },
                            label = "Custom Depot / Storage Area *",
                            placeholder = "Enter depot or storage area",
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("batch_warehouse_input"),
                        )
                    }

                    // Row 2 (3 columns): Received Date + Mfg Date (Opt) + Expiry Date (Opt)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        CompactBatchDatePickerCell(
                            label = "Recv. Date *",
                            value = receivedDate,
                            placeholder = "Today",
                            isError = rcvdDateError,
                            onClick = { activeDateTarget = BatchDateFieldTarget.RECEIVED },
                            onClear = null,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("batch_received_date_input"),
                        )
                        CompactBatchDatePickerCell(
                            label = "Mfg (Opt)",
                            value = manufactureDate,
                            placeholder = "Optional",
                            isError = mfgDateError,
                            onClick = { activeDateTarget = BatchDateFieldTarget.MFG },
                            onClear = if (manufactureDate.isNotBlank()) {
                                { manufactureDate = "" }
                            } else {
                                null
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("batch_mfg_date_input"),
                        )
                        CompactBatchDatePickerCell(
                            label = "Expiry (Opt)",
                            value = expiryDate,
                            placeholder = "Optional",
                            isError = expDateError,
                            onClick = { activeDateTarget = BatchDateFieldTarget.EXPIRY },
                            onClear = if (expiryDate.isNotBlank()) {
                                { expiryDate = "" }
                            } else {
                                null
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("batch_expiry_date_input"),
                        )
                    }

                    if (rcvdDateError || mfgDateError || expDateError) {
                        Text(
                            text = when {
                                expOrderError -> "Expiry Date must be on or after Manufacture Date."
                                else -> "Please choose valid dates (YYYY-MM-DD)."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    // Row 3 (Package Multiplier): Compact + Add Line calculator + Batch Total badge + Qty / Unit
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (qtyValid) {
                                EmeraldSync.copy(alpha = 0.4f)
                            } else {
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)
                            },
                        ),
                        modifier = Modifier.fillMaxWidth(),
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
                                    text = "PACKAGE MULTIPLIER & BATCH QTY",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Surface(
                                    color = if (qtyValid) {
                                        EmeraldSoft
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier.testTag("batch_total_badge"),
                                ) {
                                    Text(
                                        text = if (qtyValid) {
                                            "Batch Total: ${formatQty(parsedQty!!)} $resolvedDisplayUom"
                                        } else {
                                            "Batch Total: 0 $resolvedDisplayUom"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        color = if (qtyValid) {
                                            EmeraldSync
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    )
                                }
                            }

                            PackageMultiplierCalculator(
                                itemKey = "batch_${editingBatch?.id ?: "new"}_${selectedItem?.id ?: "none"}",
                                itemUom = resolvedDisplayUom,
                                defaultUnitsPerPkg = selectedItem?.qtyOfPkg ?: 1.0,
                                existingSummary = editingBatch?.packageSummary.orEmpty(),
                                compact = true,
                                showTypeChips = false,
                                showFormulaBanner = false,
                                clearSignal = calcClearSignal,
                                maxSummaryLength = 160,
                                testTagPrefix = "batch_pkg_calc",
                                onCalculatedChange = { total, pkgSummary ->
                                    quantityText = formatQty(total)
                                    packageSummary = pkgSummary
                                },
                                onPackageSummaryCleared = {
                                    packageSummary = ""
                                },
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CompactBatchTextField(
                                    value = quantityText,
                                    onValueChange = { input ->
                                        sanitizeDecimalInput(input, maxWholeDigits = 9, maxDecimals = 3)?.let {
                                            quantityText = it
                                            packageSummary = ""
                                            calcClearSignal++
                                        }
                                    },
                                    label = "Batch Qty *",
                                    placeholder = "0.000",
                                    monospace = true,
                                    keyboardType = KeyboardType.Decimal,
                                    isError = quantityText.isNotEmpty() && !qtyValid,
                                    modifier = Modifier
                                        .weight(1.25f)
                                        .testTag("batch_quantity_input"),
                                )
                                CompactBatchUnitField(
                                    value = uom,
                                    onValueChange = {
                                        if (it.length <= 24) {
                                            uomEdited = true
                                            uom = it
                                        }
                                    },
                                    presets = BATCH_UOM_PRESETS,
                                    onSelectPreset = { preset ->
                                        uomEdited = true
                                        uom = preset
                                    },
                                    modifier = Modifier
                                        .weight(0.95f)
                                        .testTag("batch_uom_input"),
                                )
                            }
                        }
                    }

                    // Row 4: Single-line Batch Notes (Optional)
                    CompactBatchTextField(
                        value = notes,
                        onValueChange = { if (it.length <= 300) notes = it },
                        label = "Batch Notes (Optional)",
                        placeholder = "e.g., 40 kg HDPE drum · Cool dry storage",
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("batch_notes_input"),
                    )
                }

                // Sticky Cancel & Save Batch Footer
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !isSaving,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("cancel_batch_button"),
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            val item = selectedItem ?: return@Button
                            val matchedWh = warehouses.firstOrNull {
                                it.name.equals(warehouseName.trim(), ignoreCase = true)
                            }
                            onSave(
                                item,
                                batchNumber.trim(),
                                receivedDate.trim(),
                                manufactureDate.trim(),
                                expiryDate.trim(),
                                parseDecimalOrNull(quantityText) ?: 0.0,
                                uom.trim().ifBlank { item.uom.ifBlank { "pcs" } },
                                packageSummary.trim(),
                                notes.trim(),
                                matchedWh?.id ?: warehouseId,
                                warehouseName.trim(),
                            )
                        },
                        enabled = canSave,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1.35f)
                            .height(48.dp)
                            .testTag("save_batch_button"),
                    ) {
                        Text(if (isSaving) "Saving…" else "Save Batch")
                    }
                }
            }
        }
    }

    activeDateTarget?.let { target ->
        val currentRaw = when (target) {
            BatchDateFieldTarget.RECEIVED -> receivedDate
            BatchDateFieldTarget.MFG -> manufactureDate
            BatchDateFieldTarget.EXPIRY -> expiryDate
        }
        val initialMillis = isoDateToUtcMillis(currentRaw)
            ?: if (target == BatchDateFieldTarget.RECEIVED) isoDateToUtcMillis(StockBatch.todayIsoDate()) else null
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)

        DatePickerDialog(
            onDismissRequest = { activeDateTarget = null },
            confirmButton = {
                Button(
                    onClick = {
                        val picked = datePickerState.selectedDateMillis?.let { utcMillisToIsoDate(it) }
                        if (picked != null) {
                            when (target) {
                                BatchDateFieldTarget.RECEIVED -> receivedDate = picked
                                BatchDateFieldTarget.MFG -> manufactureDate = picked
                                BatchDateFieldTarget.EXPIRY -> expiryDate = picked
                            }
                        }
                        activeDateTarget = null
                    },
                ) {
                    Text("Apply")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (target == BatchDateFieldTarget.RECEIVED) {
                        TextButton(
                            onClick = {
                                receivedDate = StockBatch.todayIsoDate()
                                activeDateTarget = null
                            },
                        ) {
                            Text("Today")
                        }
                    } else {
                        TextButton(
                            onClick = {
                                when (target) {
                                    BatchDateFieldTarget.MFG -> manufactureDate = ""
                                    BatchDateFieldTarget.EXPIRY -> expiryDate = ""
                                    BatchDateFieldTarget.RECEIVED -> Unit
                                }
                                activeDateTarget = null
                            },
                        ) {
                            Text("Clear")
                        }
                    }
                    TextButton(onClick = { activeDateTarget = null }) {
                        Text("Cancel")
                    }
                }
            },
        ) {
            DatePicker(
                state = datePickerState,
                title = {
                    Text(
                        text = target.title,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(start = 24.dp, top = 16.dp),
                    )
                },
            )
        }
    }
}

@Composable
private fun CompactBatchTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    modifier: Modifier = Modifier,
    monospace: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    isError: Boolean = false,
) {
    var isFocused by remember { mutableStateOf(false) }
    val borderColor = when {
        isError -> MaterialTheme.colorScheme.error
        isFocused -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.36f)
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(if (isFocused || isError) 1.5.dp else 1.dp, borderColor),
        modifier = modifier.height(46.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 9.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 11.sp),
                color = when {
                    isError -> MaterialTheme.colorScheme.error
                    isFocused -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = TextStyle(
                            fontFamily = if (monospace) JetBrainsMonoFontFamily else MaterialTheme.typography.bodyMedium.fontFamily,
                            fontSize = 13.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = keyboardType,
                        capitalization = capitalization,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    textStyle = TextStyle(
                        fontFamily = if (monospace) JetBrainsMonoFontFamily else MaterialTheme.typography.bodyMedium.fontFamily,
                        fontSize = 13.5.sp,
                        fontWeight = if (monospace) FontWeight.Bold else FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { isFocused = it.isFocused },
                )
            }
        }
    }
}

@Composable
private fun CompactBatchDatePickerCell(
    label: String,
    value: String,
    placeholder: String,
    isError: Boolean,
    onClick: () -> Unit,
    onClear: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val hasValue = value.isNotBlank()
    val borderColor = when {
        isError -> MaterialTheme.colorScheme.error
        hasValue -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.36f)
    }

    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(if (isError) 1.5.dp else 1.dp, borderColor),
        modifier = modifier.height(46.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 8.dp, end = if (onClear != null) 2.dp else 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, lineHeight = 11.sp),
                    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (hasValue) value else placeholder,
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp),
                    fontFamily = if (hasValue) JetBrainsMonoFontFamily else MaterialTheme.typography.bodySmall.fontFamily,
                    fontWeight = if (hasValue) FontWeight.Bold else FontWeight.Normal,
                    color = if (hasValue) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (onClear != null) {
                IconButton(
                    onClick = onClear,
                    modifier = Modifier.size(26.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear $label",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(13.dp),
                    )
                }
            } else {
                Icon(
                    imageVector = Icons.Rounded.CalendarToday,
                    contentDescription = "Pick $label",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}

@Composable
private fun <T> CompactBatchDropdownField(
    label: String,
    selectedText: String,
    options: List<DropdownOption<T>>,
    selectedValue: T?,
    enableSearch: Boolean,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val filteredOptions = remember(options, searchQuery, enableSearch) {
        if (!enableSearch || searchQuery.isBlank()) {
            options
        } else {
            val q = searchQuery.trim()
            options.filter {
                it.label.contains(q, ignoreCase = true) || it.subtitle.contains(q, ignoreCase = true)
            }
        }
    }

    Box(modifier = modifier) {
        Surface(
            onClick = { expanded = true },
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(
                width = if (expanded) 1.5.dp else 1.dp,
                color = if (expanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.36f),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 9.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 11.sp),
                        color = if (expanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = selectedText,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ArrowDropDown,
                    contentDescription = "Choose $label",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = {
                expanded = false
                searchQuery = ""
            },
            modifier = Modifier.heightIn(max = 280.dp),
        ) {
            if (enableSearch) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search depot…") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Search depots",
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
            }
            filteredOptions.forEach { option ->
                val isSelected = option.value == selectedValue
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                text = option.label,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                            if (option.subtitle.isNotBlank()) {
                                Text(
                                    text = option.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    },
                    trailingIcon = if (isSelected) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Selected",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    } else {
                        null
                    },
                    onClick = {
                        onSelect(option.value)
                        expanded = false
                        searchQuery = ""
                    },
                )
            }
        }
    }
}

@Composable
private fun CompactBatchUnitField(
    value: String,
    onValueChange: (String) -> Unit,
    presets: List<String>,
    onSelectPreset: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    var showPresets by remember { mutableStateOf(false) }
    val borderColor = if (isFocused || showPresets) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.36f)
    }

    Box(modifier = modifier) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(if (isFocused || showPresets) 1.5.dp else 1.dp, borderColor),
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 9.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = "Unit *",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 11.sp),
                        color = if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        singleLine = true,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        textStyle = TextStyle(
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { isFocused = it.isFocused },
                    )
                }
                IconButton(
                    onClick = { showPresets = true },
                    modifier = Modifier
                        .size(32.dp)
                        .testTag("batch_uom_preset_dropdown"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = "Choose unit preset",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        DropdownMenu(
            expanded = showPresets,
            onDismissRequest = { showPresets = false },
        ) {
            presets.forEach { preset ->
                val isSelected = value.trim().equals(preset, ignoreCase = true)
                DropdownMenuItem(
                    text = {
                        Text(
                            text = preset,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    trailingIcon = if (isSelected) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Selected",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    } else {
                        null
                    },
                    onClick = {
                        onSelectPreset(preset)
                        showPresets = false
                    },
                )
            }
        }
    }
}
