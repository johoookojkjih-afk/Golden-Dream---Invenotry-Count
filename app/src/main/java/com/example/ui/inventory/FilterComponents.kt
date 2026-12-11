package com.example.ui.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Warehouse
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AbcPriorityClass
import com.example.data.model.StockBatch
import com.example.data.model.Warehouse
import com.example.ui.theme.ErpPrimaryButton
import com.example.ui.theme.ErpSecondaryButton
import com.example.ui.theme.ErpTokens
import com.example.util.QuantityAndSortUtils.isValidIsoDate
import com.example.util.WarehouseMatchUtils

@Composable
fun CompactFilterAndStatusBar(
    quickStatusFilter: QuickCountStatusFilter,
    activeAdvancedFilterCount: Int,
    activeFilterSummary: String,
    filterButtonTestTag: String,
    quickStatusTestTagPrefix: String,
    onOpenFilterSheet: () -> Unit,
    onQuickStatusSelect: (QuickCountStatusFilter) -> Unit,
    onClearAllFilters: () -> Unit,
    showSelectButton: Boolean = false,
    selectionMode: Boolean = false,
    onToggleSelectionMode: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val statusOptions = remember {
        QuickCountStatusFilter.entries.map { DropdownOption(it, it.label) }
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CompactFilterDropdown(
                prefixLabel = "Status",
                selectedValue = quickStatusFilter,
                options = statusOptions,
                onSelect = onQuickStatusSelect,
                isActiveFilter = quickStatusFilter != QuickCountStatusFilter.ALL,
                testTag = "${quickStatusTestTagPrefix}_dropdown",
                modifier = Modifier.weight(1f),
            )

            OutlinedButton(
                onClick = onOpenFilterSheet,
                shape = ErpTokens.ButtonShape,
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier
                    .height(ErpTokens.ButtonHeight)
                    .testTag(filterButtonTestTag),
            ) {
                Icon(
                    imageVector = Icons.Rounded.FilterList,
                    contentDescription = "Open filters",
                    modifier = Modifier.size(ErpTokens.IconInline),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Filter",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                if (activeAdvancedFilterCount > 0) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = CircleShape,
                    ) {
                        Text(
                            text = activeAdvancedFilterCount.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            if (showSelectButton) {
                OutlinedButton(
                    onClick = onToggleSelectionMode,
                    shape = ErpTokens.ButtonShape,
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier
                        .height(ErpTokens.ButtonHeight)
                        .testTag("toggle_multi_select_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Checklist,
                        contentDescription = "Select items",
                        modifier = Modifier.size(ErpTokens.IconInline),
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (selectionMode) "Done" else "Select",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }

        if (activeFilterSummary.isNotBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = ErpTokens.ChipShape,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = activeFilterSummary,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = onClearAllFilters,
                        shape = ErpTokens.ButtonShape,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.testTag("active_filter_clear_button"),
                    ) {
                        Text(
                            text = "Clear",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryFilterBottomSheet(
    title: String,
    warehouses: List<Warehouse>,
    categories: List<String>,
    allSubCategoriesByCategory: Map<String, List<String>>,
    allSubCategories: List<String>,
    locations: List<String>,
    initialWarehouseId: String?,
    initialCategory: String?,
    initialSubCategory: String?,
    initialLocation: String?,
    initialAbcClass: AbcPriorityClass? = null,
    showStockHealth: Boolean = false,
    initialStockHealth: StockFilter = StockFilter.ALL,
    onDismiss: () -> Unit,
    onApply: (
        warehouseId: String?,
        category: String?,
        subCategory: String?,
        location: String?,
        abcClass: AbcPriorityClass?,
        stockHealth: StockFilter,
    ) -> Unit,
    onClearAll: () -> Unit,
) {
    var draftWarehouseId by remember(initialWarehouseId) { mutableStateOf(initialWarehouseId) }
    var draftCategory by remember(initialCategory) { mutableStateOf(initialCategory) }
    var draftSubCategory by remember(initialSubCategory) { mutableStateOf(initialSubCategory) }
    var draftLocation by remember(initialLocation) { mutableStateOf(initialLocation) }
    var draftAbcClass by remember(initialAbcClass) { mutableStateOf(initialAbcClass) }
    var draftStockHealth by remember(initialStockHealth) { mutableStateOf(initialStockHealth) }

    val availableSubCategories = remember(draftCategory, allSubCategoriesByCategory, allSubCategories) {
        if (draftCategory == null) {
            allSubCategories
        } else {
            allSubCategoriesByCategory[draftCategory].orEmpty()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = ErpTokens.BottomSheetShape,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .testTag("inventory_filter_bottom_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Filter by warehouse, category, sub-category, or zone",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close filter sheet")
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

            // Warehouse / Depot selector
            val warehouseOptions = remember(warehouses) {
                listOf<Pair<String?, String>>(
                    null to "All Warehouses",
                    "" to "Unassigned Warehouse",
                ) + warehouses.map { it.id to "${it.code} · ${it.name}" }
            }
            val selectedWarehouseLabel = warehouseOptions.firstOrNull { it.first == draftWarehouseId }?.second
                ?: "All Warehouses"
            FilterDropdownField(
                label = "Warehouse / Depot",
                selectedLabel = selectedWarehouseLabel,
                options = warehouseOptions,
                onSelect = { draftWarehouseId = it },
                fieldTestTag = "filter_sheet_warehouse_dropdown",
            )

            // Category selector
            val categoryOptions = remember(categories) {
                listOf<Pair<String?, String>>(null to "All Categories") + categories.map { it to it }
            }
            FilterDropdownField(
                label = "Category",
                selectedLabel = draftCategory ?: "All Categories",
                options = categoryOptions,
                onSelect = { next ->
                    draftCategory = next
                    if (next != null) {
                        val validSubs = allSubCategoriesByCategory[next].orEmpty()
                        if (draftSubCategory !in validSubs) {
                            draftSubCategory = null
                        }
                    }
                },
                fieldTestTag = "filter_sheet_category_dropdown",
            )

            // Sub-Category selector
            val subCategoryOptions = remember(availableSubCategories) {
                listOf<Pair<String?, String>>(null to "All Sub-Categories") + availableSubCategories.map { it to it }
            }
            FilterDropdownField(
                label = "Sub-Category",
                selectedLabel = draftSubCategory ?: "All Sub-Categories",
                options = subCategoryOptions,
                onSelect = { draftSubCategory = it },
                fieldTestTag = "filter_sheet_subcategory_dropdown",
            )

            // Location / Rack / Zone selector
            val locationOptions = remember(locations) {
                listOf<Pair<String?, String>>(null to "All Locations / Zones") + locations.map { it to it }
            }
            FilterDropdownField(
                label = "Location / Zone",
                selectedLabel = draftLocation ?: "All Locations / Zones",
                options = locationOptions,
                onSelect = { draftLocation = it },
                fieldTestTag = "filter_sheet_location_dropdown",
                searchPlaceholder = "Search Dock, Block, Rack…",
            )

            // ABC Cycle Count Priority selector
            val abcOptions = remember {
                listOf<Pair<AbcPriorityClass?, String>>(
                    null to "All ABC Priorities",
                    AbcPriorityClass.A to "Class A · Critical (Weekly)",
                    AbcPriorityClass.B to "Class B · Standard (Monthly)",
                    AbcPriorityClass.C to "Class C · Consumables (Quarterly)",
                )
            }
            FilterDropdownField(
                label = "ABC Cycle Count Priority",
                selectedLabel = abcOptions.firstOrNull { it.first == draftAbcClass }?.second
                    ?: "All ABC Priorities",
                options = abcOptions,
                onSelect = { draftAbcClass = it },
                fieldTestTag = "filter_sheet_abc_dropdown",
            )

            if (showStockHealth) {
                val healthOptions = listOf(
                    StockFilter.ALL to "All Stock Levels",
                    StockFilter.IN_STOCK to "In Stock",
                    StockFilter.OUT_OF_STOCK to "Out of Stock",
                )
                FilterDropdownField(
                    label = "ERP Stock Health",
                    selectedLabel = healthOptions.firstOrNull { it.first == draftStockHealth }?.second
                        ?: "All Stock Levels",
                    options = healthOptions,
                    onSelect = { draftStockHealth = it },
                    fieldTestTag = "filter_sheet_stock_health_dropdown",
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ErpSecondaryButton(
                    onClick = {
                        draftWarehouseId = null
                        draftCategory = null
                        draftSubCategory = null
                        draftLocation = null
                        draftAbcClass = null
                        draftStockHealth = StockFilter.ALL
                        onClearAll()
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("filter_sheet_clear_button"),
                ) {
                    Text("Clear All", style = MaterialTheme.typography.labelLarge)
                }
                ErpPrimaryButton(
                    onClick = {
                        onApply(
                            draftWarehouseId,
                            draftCategory,
                            draftSubCategory,
                            draftLocation,
                            draftAbcClass,
                            draftStockHealth,
                        )
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1.3f)
                        .testTag("filter_sheet_apply_button"),
                ) {
                    Text("Apply Filters", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun <T> FilterDropdownField(
    label: String,
    selectedLabel: String,
    options: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
    fieldTestTag: String,
    searchPlaceholder: String = "Filter options…",
) {
    val selectedValue = remember(options, selectedLabel) {
        options.firstOrNull { it.second == selectedLabel }?.first
    }
    SearchableDropdownField(
        label = label,
        selectedLabel = selectedLabel,
        options = options.map { DropdownOption(it.first, it.second) },
        selectedValue = selectedValue,
        onSelect = onSelect,
        fieldTestTag = fieldTestTag,
        enableSearch = options.size > 4,
        compact = true,
        searchPlaceholder = searchPlaceholder,
    )
}

@Composable
fun AssignWarehouseDialog(
    title: String,
    subtitle: String,
    currentWarehouseId: String?,
    warehouses: List<Warehouse>,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (Warehouse?) -> Unit,
    currentWarehouseName: String? = null,
) {
    var selectedWarehouse by remember(currentWarehouseId, currentWarehouseName, warehouses) {
        mutableStateOf(
            WarehouseMatchUtils.resolveDialogWarehouseSelection(
                currentWarehouseId = currentWarehouseId,
                currentWarehouseName = currentWarehouseName,
                warehouses = warehouses,
            ),
        )
    }
    val whOptions = remember(warehouses) {
        listOf(DropdownOption<Warehouse?>(null, "Unassigned Warehouse")) +
            warehouses.map { wh ->
                DropdownOption<Warehouse?>(
                    value = wh,
                    label = "${wh.code} · ${wh.name}",
                    subtitle = wh.location,
                )
            }
    }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        shape = ErpTokens.DialogShape,
        containerColor = MaterialTheme.colorScheme.surface,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Warehouse,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                SearchableDropdownField(
                    label = "Target Warehouse / Depot",
                    selectedLabel = selectedWarehouse?.let { "${it.code} · ${it.name}" }
                        ?: "Unassigned Warehouse",
                    options = whOptions,
                    selectedValue = selectedWarehouse,
                    onSelect = { selectedWarehouse = it },
                    leadingIcon = Icons.Rounded.Warehouse,
                    enabled = !isSaving,
                    enableSearch = warehouses.size > 4,
                    fieldTestTag = "assign_wh_dropdown",
                )
            }
        },
        confirmButton = {
            ErpPrimaryButton(
                onClick = { onConfirm(selectedWarehouse) },
                enabled = !isSaving,
                modifier = Modifier.testTag("confirm_assign_warehouse_button"),
            ) {
                Text(if (isSaving) "Assigning…" else "Assign Warehouse", style = MaterialTheme.typography.labelLarge)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving, shape = ErpTokens.ButtonShape) {
                Text("Cancel", style = MaterialTheme.typography.labelLarge)
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CountHistoryFilterBottomSheet(
    dateFilter: CountHistoryDateFilter,
    customDate: String,
    warehouseNames: List<String>,
    selectedWarehouseName: String?,
    categories: List<String>,
    selectedCategory: String?,
    staffNames: List<String>,
    selectedStaffName: String?,
    onDismiss: () -> Unit,
    onApply: (
        dateFilter: CountHistoryDateFilter,
        customDate: String,
        warehouseName: String?,
        category: String?,
        staffName: String?,
    ) -> Unit,
    onClearAll: () -> Unit,
) {
    var draftDateFilter by remember(dateFilter) { mutableStateOf(dateFilter) }
    var draftCustomDate by remember(customDate) { mutableStateOf(customDate) }
    var draftWarehouseName by remember(selectedWarehouseName) { mutableStateOf(selectedWarehouseName) }
    var draftCategory by remember(selectedCategory) { mutableStateOf(selectedCategory) }
    var draftStaffName by remember(selectedStaffName) { mutableStateOf(selectedStaffName) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = ErpTokens.BottomSheetShape,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .testTag("history_filter_bottom_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "Filter Count History",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Filter audits by date range, warehouse, category, or staff",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close history filters")
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

            val dateOptions = remember {
                CountHistoryDateFilter.entries.map { it to it.label }
            }
            FilterDropdownField(
                label = "Date Range",
                selectedLabel = draftDateFilter.label,
                options = dateOptions,
                onSelect = { next ->
                    draftDateFilter = next
                    if (next == CountHistoryDateFilter.CUSTOM && draftCustomDate.isBlank()) {
                        draftCustomDate = StockBatch.todayIsoDate()
                    }
                },
                fieldTestTag = "history_filter_sheet_date_dropdown",
            )

            val customDateValid = draftDateFilter != CountHistoryDateFilter.CUSTOM ||
                isValidIsoDate(draftCustomDate)

            if (draftDateFilter == CountHistoryDateFilter.CUSTOM) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = draftCustomDate,
                        onValueChange = { if (it.length <= 10) draftCustomDate = it },
                        label = { Text("Custom Date (YYYY-MM-DD)") },
                        placeholder = { Text("e.g., 2026-05-14") },
                        isError = !customDateValid,
                        supportingText = if (!customDateValid) {
                            { Text("Enter a valid calendar date in YYYY-MM-DD format") }
                        } else null,
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("history_filter_sheet_custom_date_input"),
                    )
                    AssistChip(
                        onClick = { draftCustomDate = StockBatch.todayIsoDate() },
                        label = { Text("Today (${StockBatch.todayIsoDate()})") },
                    )
                }
            }

            val warehouseOptions = remember(warehouseNames) {
                listOf<Pair<String?, String>>(null to "All Warehouses / Depots") +
                    warehouseNames.map { it to it }
            }
            FilterDropdownField(
                label = "Warehouse / Depot",
                selectedLabel = draftWarehouseName ?: "All Warehouses / Depots",
                options = warehouseOptions,
                onSelect = { draftWarehouseName = it },
                fieldTestTag = "history_filter_sheet_warehouse_dropdown",
            )

            val categoryOptions = remember(categories) {
                listOf<Pair<String?, String>>(null to "All Categories") +
                    categories.map { it to it }
            }
            FilterDropdownField(
                label = "Category",
                selectedLabel = draftCategory ?: "All Categories",
                options = categoryOptions,
                onSelect = { draftCategory = it },
                fieldTestTag = "history_filter_sheet_category_dropdown",
            )

            val staffOptions = remember(staffNames) {
                listOf<Pair<String?, String>>(null to "All Staff") +
                    staffNames.map { it to it }
            }
            FilterDropdownField(
                label = "Counted By (Staff)",
                selectedLabel = draftStaffName ?: "All Staff",
                options = staffOptions,
                onSelect = { draftStaffName = it },
                fieldTestTag = "history_filter_sheet_staff_dropdown",
            )

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ErpSecondaryButton(
                    onClick = {
                        draftDateFilter = CountHistoryDateFilter.ALL
                        draftCustomDate = ""
                        draftWarehouseName = null
                        draftCategory = null
                        draftStaffName = null
                        onClearAll()
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("history_filter_sheet_clear_button"),
                ) {
                    Text("Clear All", style = MaterialTheme.typography.labelLarge)
                }
                ErpPrimaryButton(
                    onClick = {
                        onApply(
                            draftDateFilter,
                            draftCustomDate.trim(),
                            draftWarehouseName,
                            draftCategory,
                            draftStaffName,
                        )
                        onDismiss()
                    },
                    enabled = customDateValid,
                    modifier = Modifier
                        .weight(1.3f)
                        .testTag("history_filter_sheet_apply_button"),
                ) {
                    Text("Apply Filters", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
fun BulkAbcClassDialog(
    title: String,
    subtitle: String,
    initialClass: AbcPriorityClass = AbcPriorityClass.B,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (AbcPriorityClass) -> Unit,
) {
    var selectedClass by remember(initialClass) { mutableStateOf(initialClass) }
    val abcOptions = remember {
        AbcPriorityClass.entries.map { priority ->
            DropdownOption(
                value = priority,
                label = "${priority.title} (${priority.cadenceLabel})",
                subtitle = priority.description,
            )
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        shape = ErpTokens.DialogShape,
        containerColor = MaterialTheme.colorScheme.surface,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Checklist,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                SearchableDropdownField(
                    label = "Target ABC Cycle Priority",
                    selectedLabel = "${selectedClass.title} (${selectedClass.cadenceLabel})",
                    options = abcOptions,
                    selectedValue = selectedClass,
                    onSelect = { selectedClass = it },
                    leadingIcon = Icons.Rounded.Checklist,
                    enabled = !isSaving,
                    enableSearch = false,
                    fieldTestTag = "assign_abc_dropdown",
                )
            }
        },
        confirmButton = {
            ErpPrimaryButton(
                onClick = { onConfirm(selectedClass) },
                enabled = !isSaving,
                modifier = Modifier.testTag("confirm_assign_abc_button"),
            ) {
                Text(if (isSaving) "Saving…" else "Save Priority", style = MaterialTheme.typography.labelLarge)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving, shape = ErpTokens.ButtonShape) {
                Text("Cancel", style = MaterialTheme.typography.labelLarge)
            }
        },
    )
}

