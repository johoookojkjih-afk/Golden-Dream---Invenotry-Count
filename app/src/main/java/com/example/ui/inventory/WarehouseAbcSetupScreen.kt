package com.example.ui.inventory

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warehouse
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AbcPriorityClass
import com.example.data.model.InventoryItem
import com.example.data.model.Warehouse
import com.example.ui.theme.ErpCard
import com.example.ui.theme.ErpPrimaryButton
import com.example.ui.theme.ErpSecondaryButton
import com.example.ui.theme.ErpTokens
import com.example.ui.theme.LocalHighContrastMode
import com.example.ui.theme.erpSoftCardShadow
import com.example.ui.theme.rememberErpLayoutMetrics
import com.example.ui.theme.tabularMono
import com.example.util.InventorySearchUtils.searchAndSort
import com.example.util.QuantityAndSortUtils.formatDisplayQty
import com.example.util.QuantityAndSortUtils.formatQty
import com.example.util.QuantityAndSortUtils.parseDecimalOrNull
import com.example.util.QuantityAndSortUtils.sanitizeDecimalInput
import com.example.util.WarehouseMatchUtils

private enum class SetupAssignmentMode(val label: String) {
    SINGLE("Single Item Setup"),
    BULK("Bulk Multi-Item Setup"),
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WarehouseAbcSetupScreen(
    uiState: UiState<InventoryUiModel>,
    isMutating: Boolean,
    onAssignWarehouseToItems: (List<InventoryItem>, Warehouse?, () -> Unit) -> Unit,
    onAssignAbcClassToItems: (List<InventoryItem>, AbcPriorityClass, () -> Unit) -> Unit,
    onAssignMinOrderQtyToItems: (List<InventoryItem>, Double, () -> Unit) -> Unit = { _, _, done -> done() },
    onWarehouseFilterChange: (String?) -> Unit = {},
    onLoadMore: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var setupMode by remember { mutableStateOf(SetupAssignmentMode.SINGLE) }
    var searchQuery by remember { mutableStateOf("") }
    var filterWarehouseId by remember { mutableStateOf<String?>(null) }
    var filterAbcClass by remember { mutableStateOf<AbcPriorityClass?>(null) }

    // Single-item assignment state
    var singleItemId by remember { mutableStateOf<String?>(null) }
    var singleWarehouseSelection by remember { mutableStateOf<Warehouse?>(null) }
    var singleAbcSelection by remember { mutableStateOf(AbcPriorityClass.B) }
    var singleMinOrderText by remember { mutableStateOf("") }

    // Bulk multi-item assignment state
    var selectedIds by remember { mutableStateOf(setOf<String>()) }
    var showBulkWarehouseDialog by remember { mutableStateOf(false) }
    var showBulkAbcDialog by remember { mutableStateOf(false) }
    var showBulkMinOrderDialog by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val highContrast = LocalHighContrastMode.current

    BackHandler(enabled = selectedIds.isNotEmpty()) {
        selectedIds = emptySet()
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
                val canSupervise = model.isSupervisorOrOwner || model.isWorkspaceOwner
                val sortedItems = model.items

                val activeSingleItem = remember(sortedItems, singleItemId) {
                    sortedItems.firstOrNull { it.id == singleItemId } ?: sortedItems.firstOrNull()
                }
                LaunchedEffect(activeSingleItem?.id, model.warehouses) {
                    val chosen = activeSingleItem ?: return@LaunchedEffect
                    singleWarehouseSelection = WarehouseMatchUtils.resolveWarehouseForItem(chosen, model.warehouses)
                    singleAbcSelection = chosen.resolvedAbcClass
                    singleMinOrderText = if (chosen.minOrderQty > 0.0) formatQty(chosen.minOrderQty) else ""
                }

                var displayedItems by remember { mutableStateOf(sortedItems) }
                LaunchedEffect(sortedItems, model.warehouses, model.batchesByItemId, searchQuery, filterWarehouseId, filterAbcClass) {
                    if (searchQuery.isNotEmpty()) {
                        delay(300L)
                    }
                    displayedItems = withContext(Dispatchers.Default) {
                        searchAndSort(
                            sortedBaseItems = sortedItems,
                            query = searchQuery,
                            skuSelector = { it.sku },
                            nameSelector = { it.name },
                        ) { item ->
                            val matchesWh = WarehouseMatchUtils.itemMatchesWarehouseFilter(
                                item = item,
                                targetWarehouseId = filterWarehouseId,
                                warehouses = model.warehouses,
                                batchesForItem = model.batchesByItemId[item.id].orEmpty(),
                            )
                            val matchesAbc = filterAbcClass == null || item.resolvedAbcClass == filterAbcClass
                            matchesWh && matchesAbc
                        }
                    }
                }

                val selectedBulkItems = remember(sortedItems, selectedIds) {
                    sortedItems.filter { it.id in selectedIds }
                }
                val visibleIds = remember(displayedItems) {
                    displayedItems.map { it.id }.toSet()
                }
                val allVisibleSelected = visibleIds.isNotEmpty() && visibleIds.all { it in selectedIds }

                val layout = rememberErpLayoutMetrics()
                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 920.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = layout.screenHorizontalPad,
                        end = layout.screenHorizontalPad,
                        top = layout.screenTopPad,
                        bottom = 96.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(layout.elementGap),
                ) {
                    item(key = "setup_header_card", contentType = "setup_header") {
                        ErpCard(
                            contentPadding = PaddingValues(layout.cardPad),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("warehouse_abc_setup_header"),
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        shape = ErpTokens.ButtonShape,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Tune,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(10.dp),
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "WAREHOUSE & ABC PRIORITY SETUP",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = "${sortedItems.size} SKU(s) · ${model.warehouses.size} depot(s)",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }

                                Text(
                                    text = "Assign Warehouse / Depot locations, ABC Cycle Priorities (Class A Weekly, B Monthly, C Quarterly), and Low-Stock Min Order Qty (synced with MS Access ReorderLevel).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )

                                SearchableDropdownField(
                                    label = "Setup Mode",
                                    selectedLabel = setupMode.label,
                                    options = SetupAssignmentMode.entries.map { DropdownOption(it, it.label) },
                                    selectedValue = setupMode,
                                    onSelect = { setupMode = it },
                                    enableSearch = false,
                                    fieldTestTag = "setup_mode_dropdown",
                                )
                            }
                        }
                    }

                    if (setupMode == SetupAssignmentMode.SINGLE) {
                        item(key = "single_item_setup_card", contentType = "single_setup") {
                            ErpCard(
                                contentPadding = PaddingValues(layout.cardPad),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("single_item_setup_card"),
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = "SINGLE-ITEM ASSIGNMENT",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )

                                    if (sortedItems.isEmpty()) {
                                        Text(
                                            text = "No synced inventory items yet.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    } else {
                                        val itemOptions = remember(sortedItems) {
                                            sortedItems.map { candidate ->
                                                DropdownOption(
                                                    value = candidate.id,
                                                    label = "${candidate.sku} · ${candidate.name}",
                                                    subtitle = "${candidate.warehouseName.ifBlank { "Unassigned WH" }} · Class ${candidate.resolvedAbcClass.code}",
                                                )
                                            }
                                        }

                                        SearchableDropdownField(
                                            label = "Select Item (SKU / Name)",
                                            selectedLabel = activeSingleItem?.let { "${it.sku} · ${it.name}" }
                                                ?: "Choose an item",
                                            options = itemOptions,
                                            selectedValue = activeSingleItem?.id,
                                            onSelect = { chosenId ->
                                                singleItemId = chosenId
                                                val chosen = sortedItems.firstOrNull { it.id == chosenId }
                                                if (chosen != null) {
                                                    singleWarehouseSelection = WarehouseMatchUtils.resolveWarehouseForItem(
                                                        chosen,
                                                        model.warehouses,
                                                    )
                                                    singleAbcSelection = chosen.resolvedAbcClass
                                                    singleMinOrderText = if (chosen.minOrderQty > 0.0) formatQty(chosen.minOrderQty) else ""
                                                }
                                            },
                                            enableSearch = true,
                                            searchPlaceholder = "Search SKU or item name…",
                                            fieldTestTag = "single_setup_item_dropdown",
                                        )

                                        activeSingleItem?.let { target ->
                                            val whOptions = remember(model.warehouses) {
                                                listOf(
                                                    DropdownOption<Warehouse?>(
                                                        value = null,
                                                        label = "Unassigned Warehouse",
                                                    )
                                                ) + model.warehouses.map { wh ->
                                                    DropdownOption<Warehouse?>(
                                                        value = wh,
                                                        label = "${wh.code} · ${wh.name}",
                                                        subtitle = wh.location,
                                                    )
                                                }
                                            }
                                            SearchableDropdownField<Warehouse?>(
                                                label = "Target Warehouse / Depot",
                                                selectedLabel = singleWarehouseSelection?.let { "${it.code} · ${it.name}" }
                                                    ?: "Unassigned Warehouse",
                                                options = whOptions,
                                                selectedValue = singleWarehouseSelection,
                                                onSelect = { singleWarehouseSelection = it },
                                                leadingIcon = Icons.Rounded.Warehouse,
                                                enableSearch = model.warehouses.size > 4,
                                                fieldTestTag = "single_setup_warehouse_dropdown",
                                            )

                                            val abcOptions = remember {
                                                AbcPriorityClass.entries.map { abc ->
                                                    DropdownOption(
                                                        value = abc,
                                                        label = "Class ${abc.code} · ${abc.cadenceLabel}",
                                                        subtitle = abc.description,
                                                    )
                                                }
                                            }
                                            SearchableDropdownField(
                                                label = "ABC Cycle Priority",
                                                selectedLabel = "Class ${singleAbcSelection.code} · ${singleAbcSelection.cadenceLabel}",
                                                options = abcOptions,
                                                selectedValue = singleAbcSelection,
                                                onSelect = { singleAbcSelection = it },
                                                leadingIcon = Icons.Rounded.Checklist,
                                                enableSearch = false,
                                                fieldTestTag = "single_setup_abc_dropdown",
                                            )

                                            val parsedMinOrder = if (singleMinOrderText.isBlank()) {
                                                0.0
                                            } else {
                                                parseDecimalOrNull(singleMinOrderText)?.takeIf { it >= 0.0 }
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                OutlinedTextField(
                                                    value = singleMinOrderText,
                                                    onValueChange = { input ->
                                                        sanitizeDecimalInput(input, maxWholeDigits = 9, maxDecimals = 3)?.let {
                                                            singleMinOrderText = it
                                                        }
                                                    },
                                                    label = { Text("Min Order Qty (Reorder)") },
                                                    placeholder = { Text("0 (Not set)") },
                                                    suffix = {
                                                        Text(
                                                            text = target.uom.ifBlank { "pcs" },
                                                            style = MaterialTheme.typography.labelSmall,
                                                        )
                                                    },
                                                    enabled = !isMutating && canSupervise,
                                                    singleLine = true,
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                    modifier = Modifier
                                                        .weight(1.1f)
                                                        .testTag("single_setup_min_order_input"),
                                                )
                                                FilledTonalButton(
                                                    onClick = {
                                                        val qty = parsedMinOrder ?: return@FilledTonalButton
                                                        if (canSupervise) {
                                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            onAssignMinOrderQtyToItems(listOf(target), qty) {}
                                                        }
                                                    },
                                                    enabled = !isMutating && canSupervise && parsedMinOrder != null,
                                                    shape = ErpTokens.ButtonShape,
                                                    modifier = Modifier
                                                        .weight(0.9f)
                                                        .heightIn(min = ErpTokens.ButtonHeight)
                                                        .testTag("single_apply_min_order_button"),
                                                ) {
                                                    Text("Save Min Qty", maxLines = 1)
                                                }
                                            }

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                ErpSecondaryButton(
                                                    onClick = {
                                                        if (canSupervise) {
                                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            onAssignWarehouseToItems(listOf(target), singleWarehouseSelection) {}
                                                        }
                                                    },
                                                    enabled = !isMutating && canSupervise,
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .testTag("single_apply_warehouse_button"),
                                                ) {
                                                    Text("Save Warehouse", maxLines = 1)
                                                }
                                                ErpPrimaryButton(
                                                    onClick = {
                                                        if (canSupervise) {
                                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            onAssignAbcClassToItems(listOf(target), singleAbcSelection) {}
                                                        }
                                                    },
                                                    enabled = !isMutating && canSupervise,
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .testTag("single_apply_abc_button"),
                                                ) {
                                                    Text("Save ABC Class", maxLines = 1)
                                                }
                                            }
                                            if (!canSupervise) {
                                                Text(
                                                    text = "Supervisor or Owner role required to edit Warehouse, ABC Priority, or Min Order Setup.",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        item(key = "bulk_action_card", contentType = "bulk_actions") {
                            ErpCard(
                                containerColor = if (selectedBulkItems.isNotEmpty()) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                                borderColor = if (selectedBulkItems.isNotEmpty()) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                } else {
                                    MaterialTheme.colorScheme.outline
                                },
                                contentPadding = PaddingValues(layout.cardPad),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("bulk_setup_action_bar"),
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "${selectedBulkItems.size} item(s) selected",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            TextButton(
                                                onClick = {
                                                    selectedIds = if (allVisibleSelected) {
                                                        selectedIds - visibleIds
                                                    } else {
                                                        selectedIds + visibleIds
                                                    }
                                                },
                                                modifier = Modifier.testTag("setup_select_all_button"),
                                            ) {
                                                Text(if (allVisibleSelected) "Deselect Visible" else "Select Visible")
                                            }
                                            if (selectedIds.isNotEmpty()) {
                                                TextButton(
                                                    onClick = { selectedIds = emptySet() },
                                                    modifier = Modifier.testTag("setup_clear_selection_button"),
                                                ) {
                                                    Text("Clear")
                                                }
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        FilledTonalButton(
                                            onClick = { showBulkWarehouseDialog = true },
                                            enabled = selectedBulkItems.isNotEmpty() && !isMutating && canSupervise,
                                            shape = ErpTokens.ButtonShape,
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = ErpTokens.ButtonHeight)
                                                .testTag("setup_bulk_assign_wh_button"),
                                        ) {
                                            Icon(Icons.Rounded.Warehouse, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Assign WH (${selectedBulkItems.size})", maxLines = 1)
                                        }
                                        ErpPrimaryButton(
                                            onClick = { showBulkAbcDialog = true },
                                            enabled = selectedBulkItems.isNotEmpty() && !isMutating && canSupervise,
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("setup_bulk_assign_abc_button"),
                                        ) {
                                            Icon(Icons.Rounded.Checklist, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Assign ABC (${selectedBulkItems.size})", maxLines = 1)
                                        }
                                    }
                                    ErpSecondaryButton(
                                        onClick = { showBulkMinOrderDialog = true },
                                        enabled = selectedBulkItems.isNotEmpty() && !isMutating && canSupervise,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("setup_bulk_assign_min_order_button"),
                                    ) {
                                        Icon(Icons.Rounded.Inventory2, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Set Min Order Qty (${selectedBulkItems.size})", maxLines = 1)
                                    }
                                    if (!canSupervise) {
                                        Text(
                                            text = "Supervisor or Owner role required to save bulk setup changes.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Filter & Search header for the Assignment Table
                    stickyHeader(key = "setup_table_header", contentType = "table_header") {
                        val headerShape = if (displayedItems.isNotEmpty()) {
                            RoundedCornerShape(topStart = ErpTokens.CardRadius, topEnd = ErpTokens.CardRadius)
                        } else {
                            ErpTokens.CardShape
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = headerShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .erpSoftCardShadow(shape = headerShape)
                                .border(
                                    width = 1.dp,
                                    color = MaterialTheme.colorScheme.outline,
                                    shape = headerShape,
                                ),
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    placeholder = { Text("Search SKU or Item Name…") },
                                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = "Search setup items") },
                                    trailingIcon = {
                                        if (searchQuery.isNotEmpty()) {
                                            IconButton(onClick = { searchQuery = "" }) {
                                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                                            }
                                        }
                                    },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("setup_search_input"),
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    val whFilterOptions = remember(model.warehouses) {
                                        listOf(
                                            DropdownOption<String?>(null, "All"),
                                            DropdownOption<String?>("", "Unassigned"),
                                        ) + model.warehouses.map { DropdownOption<String?>(it.id, it.name) }
                                    }
                                    CompactFilterDropdown(
                                        prefixLabel = "WH",
                                        selectedValue = filterWarehouseId,
                                        options = whFilterOptions,
                                        onSelect = { chosenWh ->
                                            filterWarehouseId = chosenWh
                                            onWarehouseFilterChange(chosenWh)
                                        },
                                        isActiveFilter = filterWarehouseId != null,
                                        testTag = "setup_filter_warehouse_dropdown",
                                        modifier = Modifier.weight(1f),
                                    )

                                    val abcFilterOptions = remember {
                                        listOf(DropdownOption<AbcPriorityClass?>(null, "All")) +
                                            AbcPriorityClass.entries.map {
                                                DropdownOption<AbcPriorityClass?>(it, "Class ${it.code}")
                                            }
                                    }
                                    CompactFilterDropdown(
                                        prefixLabel = "ABC",
                                        selectedValue = filterAbcClass,
                                        options = abcFilterOptions,
                                        onSelect = { filterAbcClass = it },
                                        isActiveFilter = filterAbcClass != null,
                                        testTag = "setup_filter_abc_dropdown",
                                        modifier = Modifier.weight(1f),
                                    )
                                }

                                if (displayedItems.isNotEmpty()) {
                                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        if (setupMode == SetupAssignmentMode.BULK) {
                                            Spacer(modifier = Modifier.width(34.dp))
                                        }
                                        Text(
                                            text = "SKU",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.width(76.dp),
                                        )
                                        Text(
                                            text = "ITEM & WAREHOUSE",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Text(
                                            text = "ABC",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.width(40.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (displayedItems.isEmpty()) {
                        item(key = "setup_empty", contentType = "empty_state") {
                            val hasActiveFilter = searchQuery.isNotBlank() || filterWarehouseId != null || filterAbcClass != null
                            ErpEmptyState(
                                icon = Icons.Rounded.SearchOff,
                                title = "No matching items",
                                subtitle = if (hasActiveFilter) {
                                    "No items match your current search or filters."
                                } else {
                                    "Synced items will appear here for warehouse and ABC priority setup."
                                },
                                actionLabel = if (hasActiveFilter) "Clear Filters" else null,
                                onAction = if (hasActiveFilter) {
                                    {
                                        searchQuery = ""
                                        filterWarehouseId = null
                                        filterAbcClass = null
                                        onWarehouseFilterChange(null)
                                    }
                                } else null,
                            )
                        }
                    } else {
                        itemsIndexed(
                            items = displayedItems,
                            key = { _, item -> item.id },
                            contentType = { _, _ -> "setup_row" },
                        ) { idx, item ->
                            val isSelected = item.id in selectedIds
                            val isActiveSingle = setupMode == SetupAssignmentMode.SINGLE && activeSingleItem?.id == item.id
                            val rowBg = when {
                                isSelected || isActiveSingle -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.36f)
                                idx % 2 == 0 -> MaterialTheme.colorScheme.surface
                                else -> MaterialTheme.colorScheme.surfaceContainerLow
                            }
                            val isLast = idx == displayedItems.lastIndex
                            val shape = if (isLast) {
                                RoundedCornerShape(bottomStart = ErpTokens.CardRadius, bottomEnd = ErpTokens.CardRadius)
                            } else {
                                RoundedCornerShape(0.dp)
                            }

                            val onRowClick = remember(item.id, setupMode, isSelected, model.warehouses) {
                                {
                                    if (setupMode == SetupAssignmentMode.BULK) {
                                        selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                                    } else {
                                        singleItemId = item.id
                                        singleWarehouseSelection = WarehouseMatchUtils.resolveWarehouseForItem(
                                            item,
                                            model.warehouses,
                                        )
                                        singleAbcSelection = item.resolvedAbcClass
                                        singleMinOrderText = if (item.minOrderQty > 0.0) formatQty(item.minOrderQty) else ""
                                    }
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(shape)
                                    .background(rowBg)
                                    .border(
                                        width = if (highContrast) 1.dp else 0.5.dp,
                                        color = MaterialTheme.colorScheme.outline,
                                        shape = shape,
                                    )
                                    .clickable(onClick = onRowClick)
                                    .testTag("setup_item_row_${item.id}"),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                ) {
                                    if (setupMode == SetupAssignmentMode.BULK) {
                                        Icon(
                                            imageVector = if (isSelected) {
                                                Icons.Rounded.CheckBox
                                            } else {
                                                Icons.Rounded.CheckBoxOutlineBlank
                                            },
                                            contentDescription = if (isSelected) "Deselect ${item.sku}" else "Select ${item.sku}",
                                            tint = if (isSelected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier
                                                .width(34.dp)
                                                .size(20.dp),
                                        )
                                    }

                                    Box(modifier = Modifier.width(76.dp).padding(end = 5.dp)) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                                            shape = RoundedCornerShape(5.dp),
                                        ) {
                                            Text(
                                                text = item.sku.ifBlank { "—" },
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp).tabularMono(),
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                            )
                                        }
                                    }

                                    Column(modifier = Modifier.weight(1f).padding(end = 5.dp)) {
                                        Text(
                                            text = item.name,
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontSize = 11.sp,
                                                lineHeight = 13.5.sp,
                                            ),
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val whLabel = item.warehouseName.ifBlank { "Unassigned Warehouse" }
                                        val rowMeta = if (item.minOrderQty > 0.0) {
                                            "$whLabel · Min: ${formatDisplayQty(item.minOrderQty)} ${item.uom.ifBlank { "pcs" }}"
                                        } else {
                                            whLabel
                                        }
                                        Text(
                                            text = rowMeta,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                            color = if (item.isLowStockForReorder) {
                                                MaterialTheme.colorScheme.error
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            fontWeight = if (item.isLowStockForReorder) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }

                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.width(40.dp),
                                    ) {
                                        AbcPriorityBadge(
                                            abcClass = item.resolvedAbcClass,
                                            compact = true,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (model.hasMoreItems || model.isLoadingMore || model.isOfflineCacheEnd) {
                        item(key = "setup_load_more", contentType = "pagination_footer") {
                            PaginationFooterRow(
                                shownCount = displayedItems.size,
                                totalLoadedCount = sortedItems.size,
                                hasMoreItems = model.hasMoreItems,
                                isLoadingMore = model.isLoadingMore,
                                hasMoreLocal = false,
                                isOfflineCacheEnd = model.isOfflineCacheEnd,
                                itemLabel = "SKUs",
                                testTagPrefix = "setup",
                                onLoadMore = onLoadMore,
                            )
                        }
                    }
                }

                if (showBulkWarehouseDialog) {
                    val (commonWhId, commonWhName) = remember(selectedBulkItems, model.warehouses) {
                        WarehouseMatchUtils.resolveCommonWarehouseForBulk(
                            items = selectedBulkItems,
                            warehouses = model.warehouses,
                        )
                    }
                    AssignWarehouseDialog(
                        title = "Bulk Assign Warehouse / Depot",
                        subtitle = "Move ${selectedBulkItems.size} selected SKU(s) to a depot.",
                        currentWarehouseId = commonWhId,
                        currentWarehouseName = commonWhName,
                        warehouses = model.warehouses,
                        isSaving = isMutating,
                        onDismiss = { showBulkWarehouseDialog = false },
                        onConfirm = { targetWarehouse ->
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onAssignWarehouseToItems(selectedBulkItems, targetWarehouse) {
                                showBulkWarehouseDialog = false
                                selectedIds = emptySet()
                            }
                        },
                    )
                }

                if (showBulkAbcDialog) {
                    BulkAbcClassDialog(
                        title = "Bulk Assign ABC Priority",
                        subtitle = "Assign ${selectedBulkItems.size} selected SKU(s) to Class A, B, or C.",
                        initialClass = selectedBulkItems.firstOrNull()?.resolvedAbcClass ?: AbcPriorityClass.B,
                        isSaving = isMutating,
                        onDismiss = { showBulkAbcDialog = false },
                        onConfirm = { targetAbc ->
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onAssignAbcClassToItems(selectedBulkItems, targetAbc) {
                                showBulkAbcDialog = false
                                selectedIds = emptySet()
                            }
                        },
                    )
                }

                if (showBulkMinOrderDialog) {
                    BulkMinOrderQtyDialog(
                        selectedCount = selectedBulkItems.size,
                        initialQty = selectedBulkItems.firstOrNull()?.minOrderQty ?: 0.0,
                        isSaving = isMutating,
                        onDismiss = { showBulkMinOrderDialog = false },
                        onConfirm = { targetMinOrderQty ->
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onAssignMinOrderQtyToItems(selectedBulkItems, targetMinOrderQty) {
                                showBulkMinOrderDialog = false
                                selectedIds = emptySet()
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun BulkMinOrderQtyDialog(
    selectedCount: Int,
    initialQty: Double,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit,
) {
    var qtyText by remember(initialQty) {
        mutableStateOf(if (initialQty > 0.0) formatQty(initialQty) else "")
    }
    val parsedQty = if (qtyText.isBlank()) {
        0.0
    } else {
        parseDecimalOrNull(qtyText)?.takeIf { it >= 0.0 }
    }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        shape = ErpTokens.DialogShape,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Inventory2,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = { Text("Bulk Set Min Order Qty") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Set the Low-Stock Reorder Level for $selectedCount selected SKU(s). Enter 0 or leave blank to clear reorder alerts.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { input ->
                        sanitizeDecimalInput(input, maxWholeDigits = 9, maxDecimals = 3)?.let {
                            qtyText = it
                        }
                    },
                    label = { Text("Min Order Qty (Reorder Level)") },
                    placeholder = { Text("0 (Clear threshold)") },
                    singleLine = true,
                    enabled = !isSaving,
                    shape = ErpTokens.ButtonShape,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("bulk_min_order_qty_input"),
                )
            }
        },
        confirmButton = {
            ErpPrimaryButton(
                onClick = { parsedQty?.let(onConfirm) },
                enabled = !isSaving && parsedQty != null,
                modifier = Modifier.testTag("confirm_bulk_min_order_button"),
            ) {
                Text(if (isSaving) "Saving…" else "Save Min Qty")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text("Cancel")
            }
        },
    )
}

