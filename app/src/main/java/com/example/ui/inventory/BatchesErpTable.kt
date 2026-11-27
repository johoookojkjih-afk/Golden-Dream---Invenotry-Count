package com.example.ui.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.BatchExpiryStatus
import com.example.data.model.StockBatch
import com.example.ui.theme.AmberShortage
import com.example.ui.theme.AmberShortageSoft
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CrimsonSoft
import com.example.ui.theme.DisplayDensity
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.EmeraldSync
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.util.BatchTableColumn
import com.example.util.QuantityAndSortUtils.formatQty
import com.example.util.QuantityAndSortUtils.roundQty3
import com.example.util.TableColumnPreferences

@Immutable
data class BatchTableColumnMetrics(
    val isCompact: Boolean,
    val rowHeight: Dp,
    val headerHeight: Dp,
    val cellHorizontalPad: Dp,
    val skuWidth: Dp,
    val nameWidth: Dp,
    val batchNoWidth: Dp,
    val qtyWidth: Dp,
    val receivedWidth: Dp,
    val expiryWidth: Dp,
    val statusWidth: Dp,
    val actionsWidth: Dp,
    val totalTableWidth: Dp,
    val visibleColumns: Set<BatchTableColumn>,
)

fun computeBatchTableMetrics(
    availableWidth: Dp,
    density: DisplayDensity,
    showActions: Boolean = true,
    visibleColumns: Set<BatchTableColumn> = TableColumnPreferences.defaultBatchColumns,
): BatchTableColumnMetrics {
    val safeColumns = visibleColumns.ifEmpty { TableColumnPreferences.defaultBatchColumns }
    val isCompact = density == DisplayDensity.COMPACT || availableWidth < 370.dp
    val rowHeight = if (isCompact) 42.dp else 48.dp
    val headerHeight = if (isCompact) 34.dp else 38.dp
    val cellPad = if (isCompact) 3.dp else 6.dp

    val baseSkuWidth = if (BatchTableColumn.SKU in safeColumns) (if (isCompact) 72.dp else 88.dp) else 0.dp
    val baseNameWidth = if (BatchTableColumn.ITEM_NAME in safeColumns) (if (isCompact) 108.dp else 142.dp) else 0.dp
    val baseBatchNoWidth = if (BatchTableColumn.BATCH_NO in safeColumns) (if (isCompact) 92.dp else 112.dp) else 0.dp
    val baseQtyWidth = if (BatchTableColumn.QTY in safeColumns) (if (isCompact) 62.dp else 76.dp) else 0.dp
    val baseReceivedWidth = if (BatchTableColumn.RECEIVED in safeColumns) (if (isCompact) 78.dp else 90.dp) else 0.dp
    val baseExpiryWidth = if (BatchTableColumn.EXPIRY in safeColumns) (if (isCompact) 78.dp else 90.dp) else 0.dp
    val baseStatusWidth = if (BatchTableColumn.STATUS in safeColumns) (if (isCompact) 76.dp else 88.dp) else 0.dp
    val actionsWidth = if (showActions) (if (isCompact) 74.dp else 82.dp) else 0.dp

    val baseMinWidth = (cellPad * 2) +
        baseSkuWidth +
        baseNameWidth +
        baseBatchNoWidth +
        baseQtyWidth +
        baseReceivedWidth +
        baseExpiryWidth +
        baseStatusWidth +
        actionsWidth
    val resolvedTotal = maxOf(availableWidth, baseMinWidth)
    val extraWidth = (resolvedTotal - baseMinWidth).coerceAtLeast(0.dp)

    var skuWidth = baseSkuWidth
    var nameWidth = baseNameWidth
    var batchNoWidth = baseBatchNoWidth
    var qtyWidth = baseQtyWidth
    var receivedWidth = baseReceivedWidth
    var expiryWidth = baseExpiryWidth
    var statusWidth = baseStatusWidth

    when {
        BatchTableColumn.ITEM_NAME in safeColumns -> nameWidth += extraWidth
        BatchTableColumn.BATCH_NO in safeColumns -> batchNoWidth += extraWidth
        BatchTableColumn.SKU in safeColumns -> skuWidth += extraWidth
        BatchTableColumn.QTY in safeColumns -> qtyWidth += extraWidth
        BatchTableColumn.EXPIRY in safeColumns -> expiryWidth += extraWidth
        BatchTableColumn.RECEIVED in safeColumns -> receivedWidth += extraWidth
        BatchTableColumn.STATUS in safeColumns -> statusWidth += extraWidth
    }

    return BatchTableColumnMetrics(
        isCompact = isCompact,
        rowHeight = rowHeight,
        headerHeight = headerHeight,
        cellHorizontalPad = cellPad,
        skuWidth = skuWidth,
        nameWidth = nameWidth,
        batchNoWidth = batchNoWidth,
        qtyWidth = qtyWidth,
        receivedWidth = receivedWidth,
        expiryWidth = expiryWidth,
        statusWidth = statusWidth,
        actionsWidth = actionsWidth,
        totalTableWidth = resolvedTotal,
        visibleColumns = safeColumns,
    )
}

@Composable
fun BatchesErpTableHeader(
    metrics: BatchTableColumnMetrics,
    horizontalScrollState: ScrollState,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    filteredCount: Int,
    totalCount: Int,
    showColumnHeaders: Boolean = true,
    onOpenColumnPicker: () -> Unit,
    searchTestTag: String = "batch_search_input",
    modifier: Modifier = Modifier,
) {
    val headerShape = if (showColumnHeaders) {
        RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)
    } else {
        RoundedCornerShape(14.dp)
    }
    val headerBg = MaterialTheme.colorScheme.surfaceContainerHigh
    val headerTextSize = if (metrics.isCompact) 10.sp else 11.sp
    val focusManager = LocalFocusManager.current
    var isSearchFocused by remember { mutableStateOf(false) }

    Surface(
        color = headerBg,
        shape = headerShape,
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                shape = headerShape,
            )
            .testTag("batches_table_sticky_header"),
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (metrics.isCompact) 6.dp else 8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (metrics.isCompact) 7.dp else 10.dp,
                        vertical = if (metrics.isCompact) 6.dp else 8.dp,
                    ),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        width = if (isSearchFocused || searchQuery.isNotEmpty()) 1.5.dp else 1.dp,
                        color = if (isSearchFocused || searchQuery.isNotEmpty()) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
                        },
                    ),
                    modifier = Modifier.weight(1f),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = if (metrics.isCompact) 42.dp else 46.dp)
                            .padding(start = 10.dp, end = if (searchQuery.isNotEmpty()) 2.dp else 10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Search batches",
                            tint = if (isSearchFocused || searchQuery.isNotEmpty()) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))

                        Box(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier.weight(1f),
                        ) {
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = onSearchChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = if (metrics.isCompact) 13.sp else 14.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Medium,
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = { focusManager.clearFocus() },
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onFocusChanged { isSearchFocused = it.isFocused }
                                    .testTag(searchTestTag),
                                decorationBox = { innerTextField ->
                                    if (searchQuery.isEmpty()) {
                                        Text(
                                            text = "Search SKU, Batch No, or Item…",
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontSize = if (metrics.isCompact) 12.5.sp else 13.5.sp,
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    innerTextField()
                                },
                            )
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        val isFiltering = searchQuery.isNotBlank()
                        val badgeText = if (isFiltering) "$filteredCount/$totalCount" else "$totalCount Lots"
                        Surface(
                            color = if (isFiltering && filteredCount == 0) {
                                CrimsonSoft
                            } else if (isFiltering) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                            shape = RoundedCornerShape(999.dp),
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = if (metrics.isCompact) 10.sp else 11.sp,
                                ),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = if (isFiltering && filteredCount == 0) {
                                    CrimsonAlert
                                } else if (isFiltering) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }

                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { onSearchChange("") },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(40.dp)
                                    .testTag("${searchTestTag}_clear"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear batch search",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }

                ColumnsPickerButton(
                    onClick = onOpenColumnPicker,
                    compact = metrics.isCompact,
                    testTag = "batches_columns_button",
                )
            }

            if (showColumnHeaders) {
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(horizontalScrollState)
                        .width(metrics.totalTableWidth)
                        .height(metrics.headerHeight)
                        .padding(horizontal = metrics.cellHorizontalPad),
                ) {
                    if (BatchTableColumn.SKU in metrics.visibleColumns) {
                        Text(
                            text = "SKU",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = headerTextSize),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            modifier = Modifier
                                .width(metrics.skuWidth)
                                .padding(end = metrics.cellHorizontalPad),
                        )
                    }
                    if (BatchTableColumn.ITEM_NAME in metrics.visibleColumns) {
                        Text(
                            text = "ITEM NAME",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = headerTextSize),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            modifier = Modifier
                                .width(metrics.nameWidth)
                                .padding(end = metrics.cellHorizontalPad),
                        )
                    }
                    if (BatchTableColumn.BATCH_NO in metrics.visibleColumns) {
                        Text(
                            text = "BATCH NO.",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = headerTextSize),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            modifier = Modifier
                                .width(metrics.batchNoWidth)
                                .padding(end = metrics.cellHorizontalPad),
                        )
                    }
                    if (BatchTableColumn.QTY in metrics.visibleColumns) {
                        Text(
                            text = "QTY",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = headerTextSize),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            modifier = Modifier
                                .width(metrics.qtyWidth)
                                .padding(end = metrics.cellHorizontalPad),
                        )
                    }
                    if (BatchTableColumn.RECEIVED in metrics.visibleColumns) {
                        Text(
                            text = "RECEIVED",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = headerTextSize),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier
                                .width(metrics.receivedWidth)
                                .padding(end = metrics.cellHorizontalPad),
                        )
                    }
                    if (BatchTableColumn.EXPIRY in metrics.visibleColumns) {
                        Text(
                            text = "EXPIRY",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = headerTextSize),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier
                                .width(metrics.expiryWidth)
                                .padding(end = metrics.cellHorizontalPad),
                        )
                    }
                    if (BatchTableColumn.STATUS in metrics.visibleColumns) {
                        Text(
                            text = "STATUS",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = headerTextSize),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier.width(metrics.statusWidth),
                        )
                    }
                    if (metrics.actionsWidth > 0.dp) {
                        Text(
                            text = "EDIT / DEL",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = headerTextSize),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier.width(metrics.actionsWidth),
                        )
                    }
                }
                HorizontalDivider(
                    thickness = 1.dp,
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.28f),
                )
            }
        }
    }
}

private val BatchRowBottomShape = RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp)

@Composable
fun BatchesErpTableRow(
    batch: StockBatch,
    rowIndex: Int,
    isLastRow: Boolean,
    metrics: BatchTableColumnMetrics,
    horizontalScrollState: ScrollState,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    canEdit: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val rowBg = if (rowIndex % 2 == 0) {
        MaterialTheme.colorScheme.surface
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val rowShape = if (isLastRow) BatchRowBottomShape else RectangleShape
    val outlineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)

    val (statusBg, statusFg) = when (batch.expiryStatus) {
        BatchExpiryStatus.EXPIRED -> CrimsonSoft to CrimsonAlert
        BatchExpiryStatus.EXPIRING_SOON -> AmberShortageSoft to AmberShortage
        BatchExpiryStatus.VALID -> EmeraldSoft to EmeraldSync
        BatchExpiryStatus.NO_EXPIRY -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }

    val skuFontSize = if (metrics.isCompact) 9.5.sp else 10.5.sp
    val bodyFontSize = if (metrics.isCompact) 11.5.sp else 12.sp
    val subFontSize = if (metrics.isCompact) 9.5.sp else 10.sp
    val pillFontSize = if (metrics.isCompact) 9.sp else 10.sp

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(rowBg)
            .drawWithContent {
                drawContent()
                val strokeWidth = 1.dp.toPx()
                val half = strokeWidth / 2f
                if (!isLastRow) {
                    drawLine(
                        color = outlineColor,
                        start = Offset(half, 0f),
                        end = Offset(half, size.height),
                        strokeWidth = strokeWidth,
                    )
                    drawLine(
                        color = outlineColor,
                        start = Offset(size.width - half, 0f),
                        end = Offset(size.width - half, size.height),
                        strokeWidth = strokeWidth,
                    )
                } else {
                    val radius = 14.dp.toPx().coerceAtMost(size.height / 2f)
                    val bottomPath = Path().apply {
                        moveTo(half, 0f)
                        lineTo(half, size.height - radius)
                        arcTo(
                            rect = Rect(
                                left = half,
                                top = size.height - (2f * radius),
                                right = (2f * radius) - half,
                                bottom = size.height - half,
                            ),
                            startAngleDegrees = 180f,
                            sweepAngleDegrees = -90f,
                            forceMoveTo = false,
                        )
                        lineTo(size.width - radius, size.height - half)
                        arcTo(
                            rect = Rect(
                                left = size.width - (2f * radius) + half,
                                top = size.height - (2f * radius),
                                right = size.width - half,
                                bottom = size.height - half,
                            ),
                            startAngleDegrees = 90f,
                            sweepAngleDegrees = -90f,
                            forceMoveTo = false,
                        )
                        lineTo(size.width - half, 0f)
                    }
                    drawPath(
                        path = bottomPath,
                        color = outlineColor,
                        style = Stroke(width = strokeWidth),
                    )
                }
            }
            .clickable(enabled = canEdit, onClick = onEdit)
            .testTag("batch_row_${batch.id}"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(horizontalScrollState)
                .width(metrics.totalTableWidth)
                .height(metrics.rowHeight)
                .padding(horizontal = metrics.cellHorizontalPad),
        ) {
            if (BatchTableColumn.SKU in metrics.visibleColumns) {
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .width(metrics.skuWidth)
                        .padding(end = metrics.cellHorizontalPad),
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f),
                        shape = RoundedCornerShape(5.dp),
                    ) {
                        Text(
                            text = batch.sku.ifBlank { "—" },
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = skuFontSize),
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            if (BatchTableColumn.ITEM_NAME in metrics.visibleColumns) {
                Column(
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .width(metrics.nameWidth)
                        .padding(end = metrics.cellHorizontalPad),
                ) {
                    Text(
                        text = batch.itemName.ifBlank { batch.sku },
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = bodyFontSize, lineHeight = 14.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = listOfNotNull(
                        batch.warehouseName.takeIf { it.isNotBlank() },
                        batch.packageSummary.takeIf { it.isNotBlank() },
                    ).joinToString(" · ")
                    if (meta.isNotBlank()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = subFontSize, lineHeight = 12.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (BatchTableColumn.BATCH_NO in metrics.visibleColumns) {
                Text(
                    text = batch.batchNumber,
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = bodyFontSize),
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .width(metrics.batchNoWidth)
                        .padding(end = metrics.cellHorizontalPad),
                )
            }

            if (BatchTableColumn.QTY in metrics.visibleColumns) {
                Text(
                    text = "${formatQty(batch.quantity)} ${batch.uom}",
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = bodyFontSize),
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .width(metrics.qtyWidth)
                        .padding(end = metrics.cellHorizontalPad),
                )
            }

            if (BatchTableColumn.RECEIVED in metrics.visibleColumns) {
                Text(
                    text = batch.receivedDate.ifBlank { "—" },
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = subFontSize),
                    fontFamily = JetBrainsMonoFontFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .width(metrics.receivedWidth)
                        .padding(end = metrics.cellHorizontalPad),
                )
            }

            if (BatchTableColumn.EXPIRY in metrics.visibleColumns) {
                Text(
                    text = batch.expiryDate.ifBlank { "No Exp" },
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = subFontSize),
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = if (batch.expiryDate.isNotBlank()) FontWeight.SemiBold else FontWeight.Normal,
                    color = when (batch.expiryStatus) {
                        BatchExpiryStatus.EXPIRED -> CrimsonAlert
                        BatchExpiryStatus.EXPIRING_SOON -> AmberShortage
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .width(metrics.expiryWidth)
                        .padding(end = metrics.cellHorizontalPad),
                )
            }

            if (BatchTableColumn.STATUS in metrics.visibleColumns) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.width(metrics.statusWidth),
                ) {
                    Surface(
                        color = statusBg,
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = when (batch.expiryStatus) {
                                BatchExpiryStatus.EXPIRING_SOON -> "≤30d"
                                else -> batch.expiryStatus.label
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = pillFontSize),
                            fontWeight = FontWeight.Bold,
                            color = statusFg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            if (metrics.actionsWidth > 0.dp) {
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.width(metrics.actionsWidth),
                ) {
                    IconButton(
                        onClick = onEdit,
                        enabled = canEdit,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("batch_edit_${batch.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit batch ${batch.batchNumber}",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        enabled = canEdit,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("batch_delete_${batch.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete batch ${batch.batchNumber}",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
        if (!isLastRow) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f),
            )
        }
    }
}

/**
 * Clean 4-column Batches summary table with sticky header (Batch No., Qty, Expiry / Recv., Actions)
 * and a clear Total Batch Sum footer row, used inside StockCountSheet's Batch / Lot System mode.
 */
@Composable
fun CompactItemBatchesTable(
    batches: List<StockBatch>,
    itemUom: String = "",
    isReadOnly: Boolean,
    onEditBatch: (StockBatch) -> Unit,
    onDeleteBatch: (StockBatch) -> Unit,
    modifier: Modifier = Modifier,
) {
    val totalBatchSum = remember(batches) { roundQty3(batches.sumOf { it.quantity }) }
    val resolvedUom = remember(batches, itemUom) {
        itemUom.trim().ifBlank { batches.firstOrNull()?.uom?.trim().orEmpty() }.ifBlank { "pcs" }
    }
    val horizontalScrollState = rememberScrollState()
    val bodyScrollState = rememberScrollState()

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("sheet_batches_summary_table"),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val useHorizontalScroll = maxWidth < 300.dp
            val contentModifier = if (useHorizontalScroll) {
                Modifier
                    .horizontalScroll(horizontalScrollState)
                    .width(316.dp)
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
                        .padding(horizontal = 8.dp, vertical = 9.dp)
                        .testTag("sheet_batches_table_header"),
                ) {
                    Text(
                        text = "BATCH NO.",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        modifier = Modifier
                            .weight(1.2f)
                            .padding(end = 4.dp),
                    )
                    Text(
                        text = "QTY",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        modifier = Modifier
                            .weight(0.85f)
                            .padding(end = 6.dp),
                    )
                    Text(
                        text = "EXPIRY / RECV.",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier
                            .weight(1.1f)
                            .padding(end = 4.dp),
                    )
                    Text(
                        text = "ACTIONS",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier.width(74.dp),
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                // Scrollable body when many lots exist, keeping header & footer sticky
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .verticalScroll(bodyScrollState),
                ) {
                    batches.forEachIndexed { idx, lot ->
                        val (statusBg, statusFg) = when (lot.expiryStatus) {
                            BatchExpiryStatus.EXPIRED -> CrimsonSoft to CrimsonAlert
                            BatchExpiryStatus.EXPIRING_SOON -> AmberShortageSoft to AmberShortage
                            BatchExpiryStatus.VALID -> EmeraldSoft to EmeraldSync
                            BatchExpiryStatus.NO_EXPIRY -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        val rowBg = if (idx % 2 == 0) {
                            MaterialTheme.colorScheme.surface
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .background(rowBg)
                                .clickable(enabled = !isReadOnly) { onEditBatch(lot) }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("sheet_batch_row_${lot.id}"),
                        ) {
                            // Col 1: Batch No. + Warehouse sub-tag
                            Column(
                                modifier = Modifier
                                    .weight(1.2f)
                                    .padding(end = 4.dp),
                            ) {
                                Text(
                                    text = lot.batchNumber,
                                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp),
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (lot.warehouseName.isNotBlank()) {
                                    Text(
                                        text = lot.warehouseName,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            // Col 2: Qty
                            Text(
                                text = "${formatQty(lot.quantity)} ${lot.uom}",
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                textAlign = TextAlign.End,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(0.85f)
                                    .padding(end = 6.dp),
                            )

                            // Col 3: Expiry / Recv. + status tag
                            Column(
                                modifier = Modifier
                                    .weight(1.1f)
                                    .padding(end = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(1.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = lot.expiryDate.ifBlank { "No Exp" },
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        color = when (lot.expiryStatus) {
                                            BatchExpiryStatus.EXPIRED -> CrimsonAlert
                                            BatchExpiryStatus.EXPIRING_SOON -> AmberShortage
                                            BatchExpiryStatus.VALID -> EmeraldSync
                                            BatchExpiryStatus.NO_EXPIRY -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (lot.expiryStatus == BatchExpiryStatus.EXPIRED ||
                                        lot.expiryStatus == BatchExpiryStatus.EXPIRING_SOON
                                    ) {
                                        Surface(
                                            color = statusBg,
                                            shape = RoundedCornerShape(4.dp),
                                        ) {
                                            Text(
                                                text = if (lot.expiryStatus == BatchExpiryStatus.EXPIRED) "EXP" else "≤30d",
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                                                fontWeight = FontWeight.Bold,
                                                color = statusFg,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                            )
                                        }
                                    }
                                }
                                if (lot.receivedDate.isNotBlank()) {
                                    Text(
                                        text = "R:${lot.receivedDate}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                        fontFamily = JetBrainsMonoFontFamily,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            // Col 4: Compact Edit & Delete actions
                            Row(
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.width(74.dp),
                            ) {
                                IconButton(
                                    onClick = { onEditBatch(lot) },
                                    enabled = !isReadOnly,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .testTag("sheet_batch_edit_${lot.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Edit batch ${lot.batchNumber}",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteBatch(lot) },
                                    enabled = !isReadOnly,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .testTag("sheet_batch_delete_${lot.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete batch ${lot.batchNumber}",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                        if (idx < batches.lastIndex) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f),
                            )
                        }
                    }
                }

                // Sticky Total Batch Sum footer row
                HorizontalDivider(
                    thickness = 1.dp,
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f))
                        .padding(horizontal = 10.dp, vertical = 9.dp)
                        .testTag("sheet_batch_total_sum_footer"),
                ) {
                    Text(
                        text = "TOTAL BATCH SUM (${batches.size} ${if (batches.size == 1) "lot" else "lots"})",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${formatQty(totalBatchSum)} $resolvedUom",
                        style = MaterialTheme.typography.titleSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
