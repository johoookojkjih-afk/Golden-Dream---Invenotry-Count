package com.example.ui.scans

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.DraftAttachedScanItem
import com.example.data.model.InventoryItem
import com.example.ui.theme.ErpPrimaryButton
import com.example.ui.theme.ErpSecondaryButton
import com.example.ui.theme.ErpTokens
import com.example.ui.theme.erpSoftCardShadow
import com.example.ui.theme.tabularMono
import com.example.util.QuantityAndSortUtils.formatDisplayQty
import java.util.UUID

private enum class MultiInventoryStep {
    PICK_ITEMS,
    REVIEW_TABLE,
}

@Composable
fun MultiSelectInventoryForScanDialog(
    inventoryItems: List<InventoryItem>,
    initialDrafts: List<DraftAttachedScanItem> = emptyList(),
    saveButtonLabel: String = "Save Items",
    onDismiss: () -> Unit,
    onSaveDrafts: (List<DraftAttachedScanItem>) -> Unit,
) {
    var step by remember {
        mutableStateOf(
            if (initialDrafts.isNotEmpty()) {
                MultiInventoryStep.REVIEW_TABLE
            } else {
                MultiInventoryStep.PICK_ITEMS
            },
        )
    }
    var search by remember { mutableStateOf("") }

    val drafts = remember {
        mutableStateListOf<DraftAttachedScanItem>().apply {
            addAll(initialDrafts)
        }
    }
    val selectedItemIds = remember {
        mutableStateListOf<String>().apply {
            initialDrafts.forEach { d ->
                val match = inventoryItems.firstOrNull {
                    it.sku == d.sku || "${it.name} (${it.sku})" == d.itemName
                }
                if (match != null && match.id !in this) {
                    add(match.id)
                }
            }
        }
    }

    val filteredItems = remember(inventoryItems, search) {
        val q = search.trim().lowercase()
        if (q.isEmpty()) {
            inventoryItems
        } else {
            inventoryItems.filter { item ->
                item.sku.lowercase().contains(q) ||
                    item.name.lowercase().contains(q) ||
                    item.category.lowercase().contains(q) ||
                    item.warehouseName.lowercase().contains(q)
            }
        }
    }

    fun syncSelectedIntoDraftsAndAdvance() {
        val existingByKey = drafts.associateBy { it.sku.ifBlank { it.itemName } }
        val chosenItems = inventoryItems.filter { it.id in selectedItemIds }
        val rebuilt = chosenItems.map { inv ->
            val key = inv.sku.ifBlank { inv.name }
            val prev = existingByKey[key]
            prev ?: DraftAttachedScanItem(
                tempId = UUID.randomUUID().toString(),
                sku = inv.sku,
                itemName = if (inv.sku.isNotBlank()) "${inv.name} (${inv.sku})" else inv.name,
                quantityValue = "1",
                unitOfMeasure = inv.uom.trim(),
                notes = if (inv.location.isNotBlank()) "Loc: ${inv.location}" else "",
                isChecked = false,
            )
        }
        // Also retain any custom drafts that weren't mapped to an inventory SKU
        val customDrafts = drafts.filter { d ->
            d.sku.isBlank() && inventoryItems.none { "${it.name} (${it.sku})" == d.itemName }
        }
        drafts.clear()
        drafts.addAll(rebuilt)
        drafts.addAll(customDrafts)
        step = MultiInventoryStep.REVIEW_TABLE
    }

    val triggerFinalSave = {
        val valid = drafts.filter { it.itemName.trim().isNotEmpty() }
        if (valid.isNotEmpty()) {
            onSaveDrafts(valid)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
        ),
    ) {
        BackHandler {
            if (step == MultiInventoryStep.REVIEW_TABLE && inventoryItems.isNotEmpty()) {
                step = MultiInventoryStep.PICK_ITEMS
            } else {
                onDismiss()
            }
        }

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
            topBar = {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        IconButton(
                            onClick = {
                                if (step == MultiInventoryStep.REVIEW_TABLE && inventoryItems.isNotEmpty()) {
                                    step = MultiInventoryStep.PICK_ITEMS
                                } else {
                                    onDismiss()
                                }
                            },
                            modifier = Modifier.testTag("multi_pick_nav_button"),
                        ) {
                            Icon(
                                imageVector = if (step == MultiInventoryStep.REVIEW_TABLE) {
                                    Icons.AutoMirrored.Rounded.ArrowBack
                                } else {
                                    Icons.Rounded.Close
                                },
                                contentDescription = if (step == MultiInventoryStep.REVIEW_TABLE) {
                                    "Back to inventory list"
                                } else {
                                    "Close picker"
                                },
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (step == MultiInventoryStep.PICK_ITEMS) {
                                    "Select Inventory Items"
                                } else {
                                    "Review Items Table (${drafts.size})"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (step == MultiInventoryStep.PICK_ITEMS) {
                                    "${selectedItemIds.size} selected · Tap rows to multi-select"
                                } else {
                                    "Enter Qty separately from UOM, then tap Save"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (step == MultiInventoryStep.PICK_ITEMS) {
                            ErpPrimaryButton(
                                onClick = { syncSelectedIntoDraftsAndAdvance() },
                                enabled = selectedItemIds.isNotEmpty(),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("multi_pick_top_next_button"),
                            ) {
                                Text("Next (${selectedItemIds.size})", maxLines = 1)
                            }
                        } else {
                            ErpPrimaryButton(
                                onClick = triggerFinalSave,
                                enabled = drafts.isNotEmpty(),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("multi_pick_top_save_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Save", maxLines = 1)
                            }
                        }
                    }
                }
            },
            bottomBar = {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (step == MultiInventoryStep.PICK_ITEMS) {
                            ErpSecondaryButton(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("multi_pick_cancel_button"),
                            ) {
                                Text("Cancel", maxLines = 1)
                            }
                            ErpPrimaryButton(
                                onClick = { syncSelectedIntoDraftsAndAdvance() },
                                enabled = selectedItemIds.isNotEmpty(),
                                modifier = Modifier
                                    .weight(1.6f)
                                    .testTag("multi_pick_bottom_next_button"),
                            ) {
                                Text("Review Table (${selectedItemIds.size})", maxLines = 1)
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        } else {
                            ErpSecondaryButton(
                                onClick = { step = MultiInventoryStep.PICK_ITEMS },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("multi_pick_add_more_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Add More", maxLines = 1)
                            }
                            ErpPrimaryButton(
                                onClick = triggerFinalSave,
                                enabled = drafts.isNotEmpty(),
                                modifier = Modifier
                                    .weight(1.6f)
                                    .testTag("multi_pick_bottom_save_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Save,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("$saveButtonLabel (${drafts.size})", maxLines = 1)
                            }
                        }
                    }
                }
            },
        ) { innerPadding ->
            if (step == MultiInventoryStep.PICK_ITEMS) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        placeholder = { Text("Search SKU, Item Name, Category, Warehouse…") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            if (search.isNotEmpty()) {
                                IconButton(onClick = { search = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        shape = ErpTokens.ButtonShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("multi_pick_search_input"),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Showing ${filteredItems.size} of ${inventoryItems.size} items",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (filteredItems.isNotEmpty()) {
                                TextButton(
                                    onClick = {
                                        filteredItems.forEach { item ->
                                            if (item.id !in selectedItemIds) {
                                                selectedItemIds.add(item.id)
                                            }
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                ) {
                                    Text("Select All")
                                }
                            }
                            if (selectedItemIds.isNotEmpty()) {
                                TextButton(
                                    onClick = { selectedItemIds.clear() },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                ) {
                                    Text("Clear (${selectedItemIds.size})")
                                }
                            }
                        }
                    }

                    if (filteredItems.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "No matching inventory items",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(
                                items = filteredItems,
                                key = { it.id },
                            ) { item ->
                                val isSelected = item.id in selectedItemIds
                                val toggle: () -> Unit = {
                                    if (isSelected) {
                                        selectedItemIds.remove(item.id)
                                    } else {
                                        selectedItemIds.add(item.id)
                                    }
                                }
                                Surface(
                                    onClick = toggle,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    },
                                    shape = ErpTokens.ButtonShape,
                                    border = BorderStroke(
                                        width = if (isSelected) 1.5.dp else 1.dp,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.outline
                                        },
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("multi_pick_inventory_row_${item.id}"),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Checkbox(
                                            checked = isSelected,
                                            onCheckedChange = { toggle() },
                                            modifier = Modifier.testTag("multi_pick_checkbox_${item.id}"),
                                        )
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Surface(
                                                    color = MaterialTheme.colorScheme.primaryContainer,
                                                    shape = ErpTokens.ChipShape,
                                                ) {
                                                    Text(
                                                        text = item.sku,
                                                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                    )
                                                }
                                                if (item.uom.isNotBlank()) {
                                                    Surface(
                                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                                        shape = ErpTokens.ChipShape,
                                                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline),
                                                    ) {
                                                        Text(
                                                            text = "UOM: ${item.uom}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                        )
                                                    }
                                                }
                                                Spacer(modifier = Modifier.weight(1f))
                                                Text(
                                                    text = formatDisplayQty(item.inStockQty),
                                                    style = MaterialTheme.typography.labelMedium.tabularMono(),
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                            Text(
                                                text = item.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            val meta = listOfNotNull(
                                                item.category.takeIf { it.isNotBlank() },
                                                item.warehouseName.takeIf { it.isNotBlank() },
                                            ).joinToString(" · ")
                                            if (meta.isNotBlank()) {
                                                Text(
                                                    text = meta,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // Step 2: Review & Edit Selected Items in Responsive Markhor ERP Table View
                val tableHorizontalScroll = rememberScrollState()
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    val availableWidth = maxWidth.coerceAtLeast(240.dp)
                    val isWideMode = availableWidth >= 560.dp
                    val idxW: Dp = if (isWideMode) 36.dp else 28.dp
                    val qtyW: Dp = if (isWideMode) 88.dp else 72.dp
                    val uomW: Dp = if (isWideMode) 82.dp else 64.dp
                    val notesW: Dp = if (isWideMode) 140.dp else 0.dp
                    val removeW: Dp = if (isWideMode) 48.dp else 40.dp
                    val hPad = 12.dp
                    val fixedW = idxW + qtyW + uomW + notesW + removeW + hPad
                    val nameW: Dp = if (isWideMode) {
                        maxOf(165.dp, availableWidth - fixedW)
                    } else {
                        (availableWidth - fixedW).coerceAtLeast(92.dp)
                    }
                    val totalW: Dp = maxOf(availableWidth, fixedW + nameW)

                    if (drafts.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "No items selected yet",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                ErpPrimaryButton(
                                    onClick = { step = MultiInventoryStep.PICK_ITEMS },
                                ) {
                                    Text("Choose Inventory Items")
                                }
                            }
                        }
                    } else {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = ErpTokens.CardShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .erpSoftCardShadow(shape = ErpTokens.CardShape)
                                .border(1.dp, MaterialTheme.colorScheme.outline, ErpTokens.CardShape)
                                .clip(ErpTokens.CardShape)
                                .testTag("multi_pick_review_table"),
                        ) {
                            Column(
                                modifier = if (isWideMode && totalW > availableWidth) {
                                    Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(tableHorizontalScroll)
                                } else {
                                    Modifier.fillMaxWidth()
                                },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .width(totalW)
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .padding(horizontal = 6.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    StagingHeaderCell("#", idxW, alignCenter = true)
                                    StagingHeaderCell("ITEM NAME", nameW)
                                    StagingHeaderCell("QTY", qtyW, alignCenter = true)
                                    StagingHeaderCell("UOM", uomW, alignCenter = true)
                                    if (isWideMode) {
                                        StagingHeaderCell("NOTES", notesW)
                                    }
                                    StagingHeaderCell("DEL", removeW, alignCenter = true)
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                                LazyColumn(
                                    modifier = Modifier.width(totalW),
                                ) {
                                    itemsIndexed(
                                        items = drafts,
                                        key = { _, d -> d.tempId },
                                    ) { index, draft ->
                                        val rowBg = if (index % 2 == 1) {
                                            MaterialTheme.colorScheme.surfaceContainerLow
                                        } else {
                                            MaterialTheme.colorScheme.surface
                                        }

                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(rowBg)
                                                .padding(horizontal = 6.dp, vertical = 8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = "${index + 1}",
                                                    style = MaterialTheme.typography.labelMedium.tabularMono(),
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.width(idxW),
                                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                                )

                                                Text(
                                                    text = draft.itemName,
                                                    style = MaterialTheme.typography.bodySmall.copy(
                                                        fontSize = 12.sp,
                                                        lineHeight = 15.5.sp,
                                                    ),
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier
                                                        .width(nameW)
                                                        .padding(horizontal = 4.dp),
                                                )

                                                // Qty cell (strictly Qty only)
                                                Box(
                                                    modifier = Modifier
                                                        .width(qtyW)
                                                        .padding(horizontal = 3.dp),
                                                ) {
                                                    CompactTableInputCell(
                                                        value = draft.quantityValue,
                                                        placeholder = "Qty",
                                                        keyboardType = KeyboardType.Decimal,
                                                        onValueChange = { newQty ->
                                                            drafts[index] = draft.copy(quantityValue = newQty)
                                                        },
                                                        modifier = Modifier.testTag("staging_qty_input_${draft.tempId}"),
                                                    )
                                                }

                                                // UOM cell (strictly separate from Qty)
                                                Box(
                                                    modifier = Modifier
                                                        .width(uomW)
                                                        .padding(horizontal = 3.dp),
                                                ) {
                                                    CompactTableInputCell(
                                                        value = draft.unitOfMeasure,
                                                        placeholder = "UOM",
                                                        keyboardType = KeyboardType.Text,
                                                        onValueChange = { newUom ->
                                                            drafts[index] = draft.copy(unitOfMeasure = newUom)
                                                        },
                                                        modifier = Modifier.testTag("staging_uom_input_${draft.tempId}"),
                                                    )
                                                }

                                                if (isWideMode) {
                                                    Box(
                                                        modifier = Modifier
                                                            .width(notesW)
                                                            .padding(horizontal = 3.dp),
                                                    ) {
                                                        CompactTableInputCell(
                                                            value = draft.notes,
                                                            placeholder = "Optional notes",
                                                            keyboardType = KeyboardType.Text,
                                                            onValueChange = { newNotes ->
                                                                drafts[index] = draft.copy(notes = newNotes)
                                                            },
                                                            modifier = Modifier.testTag("staging_notes_input_${draft.tempId}"),
                                                        )
                                                    }
                                                }

                                                Box(
                                                    modifier = Modifier.width(removeW),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    IconButton(
                                                        onClick = {
                                                            drafts.removeAt(index)
                                                            val match = inventoryItems.firstOrNull {
                                                                it.sku == draft.sku || "${it.name} (${it.sku})" == draft.itemName
                                                            }
                                                            if (match != null) {
                                                                selectedItemIds.remove(match.id)
                                                            }
                                                        },
                                                        modifier = Modifier.size(36.dp),
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.DeleteOutline,
                                                            contentDescription = "Remove ${draft.itemName}",
                                                            tint = MaterialTheme.colorScheme.error,
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                    }
                                                }
                                            }

                                            if (!isWideMode) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(start = idxW + 4.dp, end = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    CompactTableInputCell(
                                                        value = draft.notes,
                                                        placeholder = "Optional note / rack / remark…",
                                                        keyboardType = KeyboardType.Text,
                                                        onValueChange = { newNotes ->
                                                            drafts[index] = draft.copy(notes = newNotes)
                                                        },
                                                        modifier = Modifier.testTag("staging_notes_input_${draft.tempId}"),
                                                    )
                                                }
                                            }
                                        }

                                        if (index < drafts.lastIndex) {
                                            HorizontalDivider(
                                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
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
    }
}

@Composable
private fun StagingHeaderCell(
    label: String,
    width: Dp,
    alignCenter: Boolean = false,
) {
    Box(
        modifier = Modifier
            .width(width)
            .padding(horizontal = 4.dp),
        contentAlignment = if (alignCenter) Alignment.Center else Alignment.CenterStart,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                letterSpacing = 0.4.sp,
            ),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun CompactTableInputCell(
    value: String,
    placeholder: String,
    keyboardType: KeyboardType,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = ErpTokens.ChipShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 38.dp),
    ) {
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                textStyle = MaterialTheme.typography.bodySmall.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { innerTextField ->
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    innerTextField()
                },
            )
        }
    }
}
