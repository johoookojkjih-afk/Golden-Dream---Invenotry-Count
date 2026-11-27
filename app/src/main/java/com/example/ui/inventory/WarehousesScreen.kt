package com.example.ui.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Visibility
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.Warehouse
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.util.QuantityAndSortUtils.formatQty
import com.example.util.QuantityAndSortUtils.roundQty3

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
    modifier: Modifier = Modifier,
) {
    var editingWarehouse by remember { mutableStateOf<Warehouse?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var deletingWarehouse by remember { mutableStateOf<Warehouse?>(null) }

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
                    Text(
                        text = uiState.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            is UiState.Success -> {
                val model = uiState.data
                val totalWarehouses = model.warehouses.size
                val assignedSkus = model.itemCountByWarehouse.values.sum()
                val totalUnits = roundQty3(model.stockUnitsByWarehouse.values.sum())

                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 880.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "wh_header_metrics", contentType = "metrics_row") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                                value = formatQty(totalUnits),
                                accentColor = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    item(key = "wh_action_bar", contentType = "action_bar") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(
                                    text = "Managed Facilities",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "Add, modify, or remove storage warehouses",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Button(
                                onClick = { showCreateDialog = true },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("add_warehouse_button"),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Add Warehouse")
                            }
                        }
                    }

                    if (model.warehouses.isEmpty()) {
                        item(key = "empty_warehouses", contentType = "empty_state") {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(20.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Warehouse,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(44.dp),
                                    )
                                    Text(
                                        text = "No warehouses configured",
                                        style = MaterialTheme.typography.titleMedium,
                                        textAlign = TextAlign.Center,
                                    )
                                    Text(
                                        text = "Create your first physical warehouse or store to organize inventory locations across your team.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                    )
                                    Button(
                                        onClick = { showCreateDialog = true },
                                        shape = RoundedCornerShape(12.dp),
                                    ) {
                                        Text("Create Warehouse")
                                    }
                                }
                            }
                        }
                    } else {
                        items(
                            items = model.warehouses,
                            key = { it.id },
                            contentType = { "warehouse_card" },
                        ) { warehouse ->
                            val skuCount = model.itemCountByWarehouse[warehouse.id] ?: 0
                            val unitCount = model.stockUnitsByWarehouse[warehouse.id] ?: 0.0
                            WarehouseCard(
                                warehouse = warehouse,
                                skuCount = skuCount,
                                unitCount = unitCount,
                                canDelete = model.warehouses.size > 1 || skuCount == 0,
                                onViewStock = { onViewWarehouseInventory(warehouse) },
                                onEdit = { editingWarehouse = warehouse },
                                onDelete = { deletingWarehouse = warehouse },
                            )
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
                onSaveWarehouse(target, code, name, location, manager, isDefault, notes) {
                    showCreateDialog = false
                    editingWarehouse = null
                    onDismissAddDialogExternal()
                }
            },
        )
    }

    deletingWarehouse?.let { wh ->
        val skuCount = (uiState as? UiState.Success)?.data?.itemCountByWarehouse?.get(wh.id) ?: 0
        AlertDialog(
            onDismissRequest = { deletingWarehouse = null },
            title = { Text("Delete ${wh.name}?") },
            text = {
                Text(
                    if (skuCount > 0) {
                        "$skuCount item(s) are currently assigned to this warehouse. Deleting it will reassign those items to your remaining default warehouse."
                    } else {
                        "This removes the warehouse across all synced team devices."
                    },
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        deletingWarehouse = null
                        onDeleteWarehouse(wh)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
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
    accentColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = accentColor,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun WarehouseCard(
    warehouse: Warehouse,
    skuCount: Int,
    unitCount: Double,
    canDelete: Boolean,
    onViewStock: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(
            width = if (warehouse.isDefault) 1.5.dp else 1.dp,
            color = if (warehouse.isDefault) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
            },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("warehouse_card_${warehouse.id}"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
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
                        Text(
                            text = warehouse.code,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    if (warehouse.isDefault) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text(
                                text = "DEFAULT",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                            )
                        }
                    }
                    if (warehouse.hasPendingWrites) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = "Queued for sync",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier.testTag("edit_warehouse_${warehouse.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Modify ${warehouse.name}",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (canDelete) {
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.testTag("delete_warehouse_${warehouse.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete ${warehouse.name}",
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }

            Text(
                text = warehouse.name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
            )

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (warehouse.location.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocationOn,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = warehouse.location,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (warehouse.managerName.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PersonOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = "Supervisor: ${warehouse.managerName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (warehouse.notes.isNotBlank()) {
                    Text(
                        text = warehouse.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "$skuCount SKU(s) · ${formatQty(unitCount)} units in stock",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                )
                OutlinedButton(
                    onClick = onViewStock,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Visibility,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("View Stock", style = MaterialTheme.typography.labelMedium)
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

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = {
            Text(if (editingWarehouse == null) "Add Warehouse" else "Modify Warehouse")
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = code,
                    onValueChange = { if (it.length <= 24) code = it.uppercase() },
                    label = { Text("Warehouse Code *") },
                    placeholder = { Text("WH-02") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("warehouse_code_input"),
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 60) name = it },
                    label = { Text("Warehouse Name *") },
                    placeholder = { Text("Raw Material Depot") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("warehouse_name_input"),
                )
                OutlinedTextField(
                    value = location,
                    onValueChange = { if (it.length <= 100) location = it },
                    label = { Text("Location / Zone") },
                    placeholder = { Text("Building B · Dock 3") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = manager,
                    onValueChange = { if (it.length <= 60) manager = it },
                    label = { Text("Supervisor / Manager") },
                    placeholder = { Text("e.g., Bilal Ahmed") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { if (it.length <= 300) notes = it },
                    label = { Text("Notes") },
                    minLines = 2,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Set as Default Warehouse",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Switch(
                        checked = isDefault,
                        onCheckedChange = { isDefault = it },
                    )
                }
            }
        },
        confirmButton = {
            Button(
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
                enabled = name.trim().length >= 2 && code.trim().isNotBlank() && !isSaving,
                modifier = Modifier.testTag("save_warehouse_button"),
            ) {
                Text(if (isSaving) "Saving…" else if (editingWarehouse == null) "Add" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text("Cancel")
            }
        },
    )
}
