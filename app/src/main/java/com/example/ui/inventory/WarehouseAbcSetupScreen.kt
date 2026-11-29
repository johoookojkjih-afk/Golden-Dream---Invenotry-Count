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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warehouse
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AbcPriorityClass
import com.example.data.model.InventoryItem
import com.example.data.model.Warehouse
import com.example.ui.theme.tabularMono
import com.example.util.InventorySearchUtils.searchAndSort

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

    // Bulk multi-item assignment state
    var selectedIds by remember { mutableStateOf(setOf<String>()) }
    var showBulkWarehouseDialog by remember { mutableStateOf(false) }
    var showBulkAbcDialog by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current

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
                val sortedItems = model.items

                val activeSingleItem = remember(sortedItems, singleItemId) {
                    sortedItems.firstOrNull { it.id == singleItemId } ?: sortedItems.firstOrNull()
                }

                var displayedItems by remember { mutableStateOf(sortedItems) }
                LaunchedEffect(sortedItems, searchQuery, filterWarehouseId, filterAbcClass) {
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
                            val matchesWh = when (filterWarehouseId) {
                                null -> true
                                "" -> item.warehouseId.isBlank()
                                else -> item.warehouseId == filterWarehouseId
                            }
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

                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 920.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "setup_header_card", contentType = "setup_header") {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("warehouse_abc_setup_header"),
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        shape = RoundedCornerShape(12.dp),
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
                                    text = "Assign Warehouse / Depot locations and ABC Cycle Priorities (Class A Weekly, B Monthly, C Quarterly) here. Access stock sync preserves these tags automatically.",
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
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("single_item_setup_card"),
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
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
                                                    singleWarehouseSelection = model.warehouses.firstOrNull {
                                                        it.id == chosen.warehouseId
                                                    }
                                                    singleAbcSelection = chosen.resolvedAbcClass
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

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                FilledTonalButton(
                                                    onClick = {
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        onAssignWarehouseToItems(listOf(target), singleWarehouseSelection) {}
                                                    },
                                                    enabled = !isMutating,
                                                    shape = RoundedCornerShape(10.dp),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .heightIn(min = 48.dp)
                                                        .testTag("single_apply_warehouse_button"),
                                                ) {
                                                    Text("Save Warehouse", maxLines = 1)
                                                }
                                                Button(
                                                    onClick = {
                                                        if (model.isWorkspaceOwner) {
                                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            onAssignAbcClassToItems(listOf(target), singleAbcSelection) {}
                                                        }
                                                    },
                                                    enabled = !isMutating && model.isWorkspaceOwner,
                                                    shape = RoundedCornerShape(10.dp),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .heightIn(min = 48.dp)
                                                        .testTag("single_apply_abc_button"),
                                                ) {
                                                    Text("Save ABC Class", maxLines = 1)
                                                }
                                            }
                                            if (!model.isWorkspaceOwner) {
                                                Text(
                                                    text = "Only the workspace owner can change ABC Cycle Priority.",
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
                            Surface(
                                color = if (selectedBulkItems.isNotEmpty()) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (selectedBulkItems.isNotEmpty()) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                    } else {
                                        MaterialTheme.colorScheme.outline
                                    },
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("bulk_setup_action_bar"),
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
                                            enabled = selectedBulkItems.isNotEmpty() && !isMutating,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("setup_bulk_assign_wh_button"),
                                        ) {
                                            Icon(Icons.Rounded.Warehouse, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Assign WH (${selectedBulkItems.size})", maxLines = 1)
                                        }
                                        Button(
                                            onClick = { showBulkAbcDialog = true },
                                            enabled = selectedBulkItems.isNotEmpty() && !isMutating && model.isWorkspaceOwner,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("setup_bulk_assign_abc_button"),
                                        ) {
                                            Icon(Icons.Rounded.Checklist, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Assign ABC (${selectedBulkItems.size})", maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Filter & Search header for the Assignment Table
                    stickyHeader(key = "setup_table_header", contentType = "table_header") {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = if (displayedItems.isNotEmpty()) {
                                RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
                            } else {
                                RoundedCornerShape(12.dp)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    width = 1.dp,
                                    color = MaterialTheme.colorScheme.outline,
                                    shape = if (displayedItems.isNotEmpty()) {
                                        RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
                                    } else {
                                        RoundedCornerShape(12.dp)
                                    },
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
                                        onSelect = { filterWarehouseId = it },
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
                                RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp)
                            } else {
                                RoundedCornerShape(0.dp)
                            }

                            val onRowClick = remember(item.id, setupMode, isSelected, model.warehouses) {
                                {
                                    if (setupMode == SetupAssignmentMode.BULK) {
                                        selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                                    } else {
                                        singleItemId = item.id
                                        singleWarehouseSelection = model.warehouses.firstOrNull { it.id == item.warehouseId }
                                        singleAbcSelection = item.resolvedAbcClass
                                    }
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(shape)
                                    .background(rowBg)
                                    .border(
                                        width = 0.5.dp,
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
                                        Text(
                                            text = item.warehouseName.ifBlank { "Unassigned Warehouse" },
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                }

                if (showBulkWarehouseDialog) {
                    AssignWarehouseDialog(
                        title = "Bulk Assign Warehouse / Depot",
                        subtitle = "Move ${selectedBulkItems.size} selected SKU(s) to a depot.",
                        currentWarehouseId = selectedBulkItems.firstOrNull()?.warehouseId,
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
            }
        }
    }
}
