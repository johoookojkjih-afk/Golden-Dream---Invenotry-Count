package com.example.ui.scans

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ErpTokens
import com.example.ui.theme.LocalErpSemanticColors
import com.example.ui.theme.erpSoftCardShadow
import com.example.ui.theme.tabularMono

data class AttachedItemTableRowUi(
    val id: String,
    val itemName: String,
    val quantityValue: String,
    val unitOfMeasure: String,
    val notes: String,
    val isChecked: Boolean,
)

@Composable
fun AttachedScanItemsErpTable(
    rows: List<AttachedItemTableRowUi>,
    showCheckColumn: Boolean,
    docked: Boolean = false,
    onToggleChecked: ((id: String, checked: Boolean) -> Unit)? = null,
    onEditRow: (id: String) -> Unit,
    onDeleteRow: (id: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalErpSemanticColors.current
    val horizontalScrollState = rememberScrollState()

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val availableWidth = maxWidth.coerceAtLeast(240.dp)
        val isWideMode = availableWidth >= 540.dp

        val checkW: Dp = if (showCheckColumn) if (isWideMode) 46.dp else 40.dp else 0.dp
        val qtyW: Dp = if (isWideMode) 72.dp else 54.dp
        val uomW: Dp = if (isWideMode) 72.dp else 56.dp
        val notesW: Dp = if (isWideMode) 140.dp else 0.dp
        val actionsW: Dp = if (isWideMode) 96.dp else 68.dp
        val hPad = 12.dp
        val fixedCols = checkW + qtyW + uomW + notesW + actionsW + hPad
        val nameW: Dp = if (isWideMode) {
            maxOf(160.dp, availableWidth - fixedCols)
        } else {
            (availableWidth - fixedCols).coerceAtLeast(96.dp)
        }
        val totalTableWidth: Dp = maxOf(availableWidth, fixedCols + nameW)

        val tableBody: @Composable () -> Unit = {
            Column(
                modifier = if (isWideMode && totalTableWidth > availableWidth) {
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(horizontalScrollState)
                } else {
                    Modifier.fillMaxWidth()
                },
            ) {
                Row(
                    modifier = Modifier
                        .width(totalTableWidth)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(horizontal = 6.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showCheckColumn) {
                        TableHeaderCell(label = "DONE", width = checkW, alignCenter = true)
                    }
                    TableHeaderCell(label = "ITEM NAME", width = nameW)
                    TableHeaderCell(label = "QTY", width = qtyW, alignCenter = true)
                    TableHeaderCell(label = "UOM", width = uomW, alignCenter = true)
                    if (isWideMode) {
                        TableHeaderCell(label = "NOTES", width = notesW)
                    }
                    TableHeaderCell(label = "ACT", width = actionsW, alignCenter = true)
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                rows.forEachIndexed { index, row ->
                    val rowBg = when {
                        row.isChecked -> semantic.matchBg.copy(alpha = 0.45f)
                        index % 2 == 1 -> MaterialTheme.colorScheme.surfaceContainerLow
                        else -> MaterialTheme.colorScheme.surface
                    }

                    Row(
                        modifier = Modifier
                            .width(totalTableWidth)
                            .heightIn(min = 48.dp)
                            .background(rowBg)
                            .clickable { onEditRow(row.id) }
                            .padding(horizontal = 6.dp)
                            .testTag("attached_item_row_${row.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (showCheckColumn) {
                            Box(
                                modifier = Modifier
                                    .width(checkW)
                                    .padding(vertical = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Checkbox(
                                    checked = row.isChecked,
                                    onCheckedChange = { checked ->
                                        onToggleChecked?.invoke(row.id, checked)
                                    },
                                    modifier = Modifier.testTag("attached_item_checkbox_${row.id}"),
                                )
                            }
                        }

                        // Item Name (+ compact Notes sub-line on mobile widths)
                        Column(
                            modifier = Modifier
                                .width(nameW)
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = row.itemName,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 12.5.sp,
                                    lineHeight = 16.sp,
                                ),
                                fontWeight = FontWeight.SemiBold,
                                textDecoration = if (row.isChecked) TextDecoration.LineThrough else TextDecoration.None,
                                color = if (row.isChecked) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!isWideMode && row.notes.isNotBlank()) {
                                Text(
                                    text = row.notes.trim(),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        // Qty column (strictly separate from UOM)
                        Box(
                            modifier = Modifier
                                .width(qtyW)
                                .padding(horizontal = 2.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = row.quantityValue.trim().ifEmpty { "—" },
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp).tabularMono(),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        // UOM column (strictly separate from Qty)
                        Box(
                            modifier = Modifier
                                .width(uomW)
                                .padding(horizontal = 2.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            val uomLabel = row.unitOfMeasure.trim()
                            if (uomLabel.isNotEmpty()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = ErpTokens.ChipShape,
                                    border = BorderStroke(
                                        0.75.dp,
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                                    ),
                                ) {
                                    Text(
                                        text = uomLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            } else {
                                Text(
                                    text = "—",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        if (isWideMode) {
                            Text(
                                text = row.notes.trim().ifEmpty { "—" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .width(notesW)
                                    .padding(horizontal = 4.dp),
                            )
                        }

                        Row(
                            modifier = Modifier.width(actionsW),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val btnWidth = if (isWideMode) 48.dp else 34.dp
                            IconButton(
                                onClick = { onEditRow(row.id) },
                                modifier = Modifier
                                    .size(width = btnWidth, height = 48.dp)
                                    .testTag("edit_attached_item_${row.id}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "Edit ${row.itemName}",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                            IconButton(
                                onClick = { onDeleteRow(row.id) },
                                modifier = Modifier
                                    .size(width = btnWidth, height = 48.dp)
                                    .testTag("delete_attached_item_${row.id}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete ${row.itemName}",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                        }
                    }

                    if (index < rows.lastIndex) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
                        )
                    }
                }
            }
        }

        if (docked) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("attached_items_erp_table"),
            ) {
                tableBody()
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
                    .testTag("attached_items_erp_table"),
            ) {
                tableBody()
            }
        }
    }
}

@Composable
private fun TableHeaderCell(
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
            overflow = TextOverflow.Ellipsis,
        )
    }
}
