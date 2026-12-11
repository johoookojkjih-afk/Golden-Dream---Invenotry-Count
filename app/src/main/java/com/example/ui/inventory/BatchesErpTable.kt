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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.BatchExpiryStatus
import com.example.data.model.StockBatch
import com.example.ui.theme.DisplayDensity
import com.example.ui.theme.ErpTokens
import com.example.ui.theme.LocalErpSemanticColors
import com.example.ui.theme.erpSoftCardShadow
import com.example.ui.theme.tabularMono
import com.example.util.AuditAndMergeUtils
import com.example.util.BatchTableColumn
import com.example.util.QuantityAndSortUtils.computeAggregateAverageSummary
import com.example.util.QuantityAndSortUtils.formatDisplayQty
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
    val rowHeight = if (showActions) 48.dp else if (isCompact) 44.dp else 48.dp
    val headerHeight = if (isCompact) 32.dp else 36.dp
    val cellPad = if (isCompact) 3.dp else 5.dp

    val baseSkuWidth = if (BatchTableColumn.SKU in safeColumns) (if (isCompact) 70.dp else 86.dp) else 0.dp
    val baseNameWidth = if (BatchTableColumn.ITEM_NAME in safeColumns) (if (isCompact) 114.dp else 152.dp) else 0.dp
    val baseBatchNoWidth = if (BatchTableColumn.BATCH_NO in safeColumns) (if (isCompact) 90.dp else 110.dp) else 0.dp
    val baseQtyWidth = if (BatchTableColumn.QTY in safeColumns) (if (isCompact) 78.dp else 92.dp) else 0.dp
    val baseReceivedWidth = if (BatchTableColumn.RECEIVED in safeColumns) (if (isCompact) 72.dp else 84.dp) else 0.dp
    val baseExpiryWidth = if (BatchTableColumn.EXPIRY in safeColumns) (if (isCompact) 72.dp else 84.dp) else 0.dp
    val baseStatusWidth = if (BatchTableColumn.STATUS in safeColumns) (if (isCompact) 66.dp else 78.dp) else 0.dp
    val actionsWidth = if (showActions) 98.dp else 0.dp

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
fun rememberFittedBatchTableMetrics(
    batches: List<StockBatch>,
    availableWidth: Dp,
    density: DisplayDensity,
    showActions: Boolean = true,
    visibleColumns: Set<BatchTableColumn> = TableColumnPreferences.defaultBatchColumns,
): BatchTableColumnMetrics {
    val base = remember(availableWidth, density, showActions, visibleColumns) {
        computeBatchTableMetrics(
            availableWidth = availableWidth,
            density = density,
            showActions = showActions,
            visibleColumns = visibleColumns,
        )
    }
    if (batches.isEmpty()) return base

    val textMeasurer = rememberTextMeasurer()
    val composeDensity = LocalDensity.current
    val typography = MaterialTheme.typography

    return remember(batches, base, composeDensity) {
        val safeCols = base.visibleColumns
        val headerStyle = typography.labelSmall.copy(
            fontSize = if (base.isCompact) 9.sp else 10.sp,
            fontWeight = FontWeight.Bold,
        )
        val skuStyle = typography.labelSmall.tabularMono().copy(
            fontSize = if (base.isCompact) 9.sp else 10.sp,
            fontWeight = FontWeight.Bold,
        )
        val bodyStyle = typography.labelMedium.tabularMono().copy(
            fontSize = if (base.isCompact) 10.sp else 11.sp,
            fontWeight = FontWeight.Bold,
        )
        val subStyle = typography.labelSmall.tabularMono().copy(
            fontSize = if (base.isCompact) 8.5.sp else 9.5.sp,
        )
        val pillStyle = typography.labelSmall.copy(
            fontSize = if (base.isCompact) 8.5.sp else 9.sp,
            fontWeight = FontWeight.Bold,
        )

        val skuWidth = if (BatchTableColumn.SKU in safeCols) {
            val cand = longestVisualCandidate(batches.asSequence().map { it.sku.ifBlank { "—" } }, "SKU000")
            measureFittedColumnDp(textMeasurer, composeDensity, "SKU", headerStyle, cand, skuStyle, 14.dp, 54.dp, 128.dp)
        } else 0.dp

        val batchNoWidth = if (BatchTableColumn.BATCH_NO in safeCols) {
            val cand = longestVisualCandidate(batches.asSequence().map { it.batchNumber }, "LOT-001")
            measureFittedColumnDp(textMeasurer, composeDensity, "BATCH NO.", headerStyle, cand, bodyStyle, base.cellHorizontalPad + 8.dp, 64.dp, 148.dp)
        } else 0.dp

        val qtyWidth = if (BatchTableColumn.QTY in safeCols) {
            val cand = longestVisualCandidate(batches.asSequence().map { "${formatDisplayQty(it.quantity)} ${it.uom}" }, "0 pcs")
            measureFittedColumnDp(textMeasurer, composeDensity, "QTY", headerStyle, cand, bodyStyle, base.cellHorizontalPad + 8.dp, 54.dp, 136.dp)
        } else 0.dp

        val receivedWidth = if (BatchTableColumn.RECEIVED in safeCols) {
            val cand = longestVisualCandidate(batches.asSequence().map { it.receivedDate.ifBlank { "—" } }, "2026-01-01")
            measureFittedColumnDp(textMeasurer, composeDensity, "RECV.", headerStyle, cand, subStyle, base.cellHorizontalPad + 8.dp, 54.dp, 96.dp)
        } else 0.dp

        val expiryWidth = if (BatchTableColumn.EXPIRY in safeCols) {
            val cand = longestVisualCandidate(batches.asSequence().map { it.expiryDate.ifBlank { "No Exp" } }, "2026-01-01")
            measureFittedColumnDp(textMeasurer, composeDensity, "EXPIRY", headerStyle, cand, subStyle, base.cellHorizontalPad + 8.dp, 54.dp, 96.dp)
        } else 0.dp

        val statusWidth = if (BatchTableColumn.STATUS in safeCols) {
            val cand = longestVisualCandidate(
                batches.asSequence().map { if (it.expiryStatus == BatchExpiryStatus.EXPIRING_SOON) "≤30d" else it.expiryStatus.label },
                "Valid",
            )
            measureFittedColumnDp(textMeasurer, composeDensity, "STATUS", headerStyle, cand, pillStyle, 16.dp, 52.dp, 96.dp)
        } else 0.dp

        val fixedWithoutName = (base.cellHorizontalPad * 2) +
            skuWidth + batchNoWidth + qtyWidth + receivedWidth + expiryWidth + statusWidth + base.actionsWidth

        var resolvedSku = skuWidth
        var resolvedBatchNo = batchNoWidth
        var resolvedQty = qtyWidth
        var resolvedRecv = receivedWidth
        var resolvedExp = expiryWidth
        var resolvedStatus = statusWidth

        val nameWidth = if (BatchTableColumn.ITEM_NAME in safeCols) {
            val minName = if (base.isCompact) 132.dp else 164.dp
            (availableWidth - fixedWithoutName).coerceAtLeast(minName)
        } else {
            val extra = (availableWidth - fixedWithoutName).coerceAtLeast(0.dp)
            when {
                BatchTableColumn.BATCH_NO in safeCols -> resolvedBatchNo += extra
                BatchTableColumn.SKU in safeCols -> resolvedSku += extra
                BatchTableColumn.QTY in safeCols -> resolvedQty += extra
                BatchTableColumn.EXPIRY in safeCols -> resolvedExp += extra
                BatchTableColumn.RECEIVED in safeCols -> resolvedRecv += extra
                BatchTableColumn.STATUS in safeCols -> resolvedStatus += extra
            }
            0.dp
        }

        val resolvedTotal = maxOf(
            availableWidth,
            (base.cellHorizontalPad * 2) + resolvedSku + nameWidth + resolvedBatchNo + resolvedQty + resolvedRecv + resolvedExp + resolvedStatus + base.actionsWidth,
        )

        base.copy(
            skuWidth = resolvedSku,
            nameWidth = nameWidth,
            batchNoWidth = resolvedBatchNo,
            qtyWidth = resolvedQty,
            receivedWidth = resolvedRecv,
            expiryWidth = resolvedExp,
            statusWidth = resolvedStatus,
            totalTableWidth = resolvedTotal,
        )
    }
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
        RoundedCornerShape(topStart = ErpTokens.CardRadius, topEnd = ErpTokens.CardRadius)
    } else {
        ErpTokens.CardShape
    }
    val headerBg = MaterialTheme.colorScheme.surfaceContainerHigh
    val headerTextSize = if (metrics.isCompact) 9.sp else 10.sp
    val isHighContrast = com.example.ui.theme.LocalHighContrastMode.current
    val semantic = LocalErpSemanticColors.current
    val focusManager = LocalFocusManager.current
    var isSearchFocused by remember { mutableStateOf(false) }

    Surface(
        color = headerBg,
        shape = headerShape,
        modifier = modifier
            .fillMaxWidth()
            .erpSoftCardShadow(shape = headerShape)
            .border(
                width = if (isHighContrast) 1.5.dp else 1.dp,
                color = MaterialTheme.colorScheme.outline,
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
                    shape = ErpTokens.ButtonShape,
                    border = BorderStroke(
                        width = if (isSearchFocused || searchQuery.isNotEmpty() || isHighContrast) 1.5.dp else 1.dp,
                        color = if (isSearchFocused || searchQuery.isNotEmpty()) {
                            MaterialTheme.colorScheme.primary
                        } else if (isHighContrast) {
                            MaterialTheme.colorScheme.outline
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
                                semantic.overageBg
                            } else if (isFiltering) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = if (metrics.isCompact) 10.sp else 11.sp,
                                ).tabularMono(),
                                fontWeight = FontWeight.Bold,
                                color = if (isFiltering && filteredCount == 0) {
                                    semantic.overageFg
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
                    color = MaterialTheme.colorScheme.outline,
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
                    thickness = if (isHighContrast) 1.dp else 0.5.dp,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
        }
    }
}

private val BatchRowBottomShape = RoundedCornerShape(
    bottomStart = ErpTokens.CardRadius,
    bottomEnd = ErpTokens.CardRadius,
)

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
    canDelete: Boolean = canEdit,
    isPrimaryFefo: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val rowBg = if (rowIndex % 2 == 0) {
        MaterialTheme.colorScheme.surface
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val rowShape = if (isLastRow) BatchRowBottomShape else RectangleShape
    val outlineColor = MaterialTheme.colorScheme.outline
    val semantic = LocalErpSemanticColors.current
    val isHighContrast = com.example.ui.theme.LocalHighContrastMode.current

    val (statusBg, statusFg) = when (batch.expiryStatus) {
        BatchExpiryStatus.EXPIRED -> semantic.overageBg to semantic.overageFg
        BatchExpiryStatus.EXPIRING_SOON -> semantic.shortBg to semantic.shortFg
        BatchExpiryStatus.VALID -> semantic.matchBg to semantic.matchFg
        BatchExpiryStatus.NO_EXPIRY -> semantic.pendingBg to semantic.pendingFg
    }

    val skuFontSize = if (metrics.isCompact) 9.sp else 10.sp
    val bodyFontSize = if (metrics.isCompact) 10.sp else 11.sp
    val subFontSize = if (metrics.isCompact) 8.5.sp else 9.5.sp
    val pillFontSize = if (metrics.isCompact) 8.5.sp else 9.sp

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(rowBg)
            .drawWithContent {
                drawContent()
                val strokeWidth = (if (isHighContrast) 1.5.dp else 1.dp).toPx()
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
                    val radius = ErpTokens.CardRadius.toPx().coerceAtMost(size.height / 2f)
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
                .heightIn(min = metrics.rowHeight)
                .padding(horizontal = metrics.cellHorizontalPad, vertical = 5.dp),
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
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = batch.sku.ifBlank { "—" },
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = skuFontSize).tabularMono(),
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
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = bodyFontSize,
                            lineHeight = if (metrics.isCompact) 13.sp else 14.5.sp,
                        ),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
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
                        )
                    }
                    if (isPrimaryFefo) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Surface(
                            color = semantic.fefoBg,
                            shape = RoundedCornerShape(5.dp),
                            modifier = Modifier.testTag("batch_table_fefo_${batch.id}"),
                        ) {
                            Text(
                                text = "USE FIRST (FEFO)",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 8.sp,
                                    lineHeight = 10.sp,
                                ),
                                fontWeight = FontWeight.Bold,
                                color = semantic.fefoFg,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp),
                            )
                        }
                    }
                }
            }

            if (BatchTableColumn.BATCH_NO in metrics.visibleColumns) {
                Text(
                    text = batch.batchNumber,
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = bodyFontSize).tabularMono(),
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
                    text = "${formatDisplayQty(batch.quantity)} ${batch.uom}",
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = bodyFontSize).tabularMono(),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.End,
                    softWrap = false,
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
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = subFontSize).tabularMono(),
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
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = subFontSize).tabularMono(),
                    fontWeight = if (batch.expiryDate.isNotBlank()) FontWeight.SemiBold else FontWeight.Normal,
                    color = when (batch.expiryStatus) {
                        BatchExpiryStatus.EXPIRED -> semantic.overageFg
                        BatchExpiryStatus.EXPIRING_SOON -> semantic.shortFg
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
                        shape = RoundedCornerShape(8.dp),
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
                            .size(48.dp)
                            .testTag("batch_edit_${batch.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit batch ${batch.batchNumber}",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    if (canDelete) {
                        IconButton(
                            onClick = onDelete,
                            enabled = canEdit,
                            modifier = Modifier
                                .size(48.dp)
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
        }
        if (!isLastRow) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

/**
 * Clean 4-column Batches summary table with sticky header (Batch No., Qty, Expiry / Recv., Actions)
 * and a clear Total Batch Sum footer row, used inside StockCountSheet's Batch / Lot System mode.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompactItemBatchesTable(
    batches: List<StockBatch>,
    itemUom: String = "",
    isReadOnly: Boolean,
    canDelete: Boolean = !isReadOnly,
    onEditBatch: (StockBatch) -> Unit,
    onDeleteBatch: (StockBatch) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sortedBatches = remember(batches) { AuditAndMergeUtils.sortBatchesFefo(batches) }
    val primaryFefoBatchId = remember(sortedBatches) { AuditAndMergeUtils.findPrimaryFefoBatchId(sortedBatches) }
    val batchAggregate = remember(sortedBatches) {
        computeAggregateAverageSummary(sortedBatches.map { it.quantity to it.packageSummary })
    }
    val resolvedUom = remember(sortedBatches, itemUom) {
        itemUom.trim().ifBlank { sortedBatches.firstOrNull()?.uom?.trim().orEmpty() }.ifBlank { "pcs" }
    }
    val horizontalScrollState = rememberScrollState()
    val bodyScrollState = rememberScrollState()
    val semantic = LocalErpSemanticColors.current
    val textMeasurer = rememberTextMeasurer()
    val composeDensity = LocalDensity.current
    val typography = MaterialTheme.typography

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = ErpTokens.CardShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
            .fillMaxWidth()
            .erpSoftCardShadow(shape = ErpTokens.CardShape)
            .testTag("sheet_batches_summary_table"),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val availableWidth = maxWidth.coerceAtLeast(240.dp)
            val colMetrics = remember(sortedBatches, availableWidth, composeDensity) {
                val hPad = 16.dp
                val colGap = 6.dp
                val actWidth = 58.dp
                val headerStyle = typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                val qtyStyle = typography.labelMedium.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Bold).tabularMono()
                val dateStyle = typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold).tabularMono()

                val qtyCand = longestVisualCandidate(
                    sortedBatches.asSequence().map { "${formatDisplayQty(it.quantity)} ${it.uom}" },
                    fallback = "0 $resolvedUom",
                )
                val qtyW = measureFittedColumnDp(textMeasurer, composeDensity, "QTY", headerStyle, qtyCand, qtyStyle, 6.dp, 52.dp, 132.dp)

                val expCand = longestVisualCandidate(
                    sortedBatches.asSequence().map { lot ->
                        val e = lot.expiryDate.ifBlank { "No Exp" }
                        val tag = if (lot.expiryStatus == BatchExpiryStatus.EXPIRED || lot.expiryStatus == BatchExpiryStatus.EXPIRING_SOON) " EXP" else ""
                        val r = if (lot.receivedDate.isNotBlank()) "R:${lot.receivedDate}" else ""
                        if (r.length > (e + tag).length) r else "$e$tag"
                    },
                    fallback = "2026-12-31",
                )
                val expW = measureFittedColumnDp(textMeasurer, composeDensity, "EXP / RECV", headerStyle, expCand, dateStyle, 10.dp, 76.dp, 114.dp)

                val fixedW = hPad + colGap + qtyW + colGap + expW + colGap + actWidth
                val batchW = (availableWidth - fixedW).coerceAtLeast(96.dp)
                val totalW = maxOf(availableWidth, fixedW + batchW)
                Triple(batchW, qtyW, Pair(expW, totalW))
            }
            val batchColWidth = colMetrics.first
            val qtyColWidth = colMetrics.second
            val expColWidth = colMetrics.third.first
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
                        .testTag("sheet_batches_table_header"),
                ) {
                    Text(
                        text = "BATCH NO.",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        modifier = Modifier.width(batchColWidth),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "QTY",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        modifier = Modifier.width(qtyColWidth),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "EXP / RECV",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.width(expColWidth),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "ACT",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier.width(actColWidth),
                    )
                }
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)

                // Scrollable body when many lots exist, keeping header & footer sticky
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .verticalScroll(bodyScrollState),
                ) {
                    sortedBatches.forEachIndexed { idx, lot ->
                        val isPrimaryFefo = lot.id == primaryFefoBatchId
                        val (statusBg, statusFg) = when (lot.expiryStatus) {
                            BatchExpiryStatus.EXPIRED -> semantic.overageBg to semantic.overageFg
                            BatchExpiryStatus.EXPIRING_SOON -> semantic.shortBg to semantic.shortFg
                            BatchExpiryStatus.VALID -> semantic.matchBg to semantic.matchFg
                            BatchExpiryStatus.NO_EXPIRY -> semantic.pendingBg to semantic.pendingFg
                        }
                        val rowBg = when {
                            isPrimaryFefo -> semantic.fefoBg.copy(alpha = 0.45f)
                            idx % 2 == 0 -> MaterialTheme.colorScheme.surface
                            else -> MaterialTheme.colorScheme.surfaceContainerLow
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .background(rowBg)
                                .clickable(enabled = !isReadOnly) { onEditBatch(lot) }
                                .padding(horizontal = 8.dp)
                                .testTag("sheet_batch_row_${lot.id}"),
                        ) {
                            // Col 1: Batch No. + Warehouse sub-tag + FEFO pill
                            Column(
                                modifier = Modifier
                                    .width(batchColWidth)
                                    .padding(vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = lot.batchNumber,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontSize = 11.5.sp,
                                        lineHeight = 14.5.sp,
                                    ).tabularMono(),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                if (isPrimaryFefo) {
                                    Surface(
                                        color = semantic.fefoBg,
                                        shape = RoundedCornerShape(4.dp),
                                        modifier = Modifier.testTag("fefo_use_first_${lot.id}"),
                                    ) {
                                        Text(
                                            text = "USE FIRST (FEFO)",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 8.5.sp,
                                                lineHeight = 11.sp,
                                            ),
                                            fontWeight = FontWeight.Bold,
                                            color = semantic.fefoFg,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                        )
                                    }
                                }
                                if (lot.warehouseName.isNotBlank()) {
                                    Text(
                                        text = lot.warehouseName,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 10.sp,
                                            lineHeight = 13.sp,
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (lot.packageSummary.isNotBlank()) {
                                    Text(
                                        text = lot.packageSummary,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 10.sp,
                                            lineHeight = 13.sp,
                                        ).tabularMono(),
                                        color = semantic.matchFg,
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(6.dp))

                            // Col 2: Qty
                            Text(
                                text = "${formatDisplayQty(lot.quantity)} ${lot.uom}",
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp).tabularMono(),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                textAlign = TextAlign.End,
                                softWrap = false,
                                maxLines = 1,
                                modifier = Modifier.width(qtyColWidth),
                            )
                            Spacer(modifier = Modifier.width(6.dp))

                            // Col 3: Expiry / Recv. + status tag
                            Column(
                                modifier = Modifier
                                    .width(expColWidth)
                                    .padding(vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text(
                                        text = lot.expiryDate.ifBlank { "No Exp" },
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp).tabularMono(),
                                        fontWeight = FontWeight.SemiBold,
                                        color = when (lot.expiryStatus) {
                                            BatchExpiryStatus.EXPIRED -> semantic.overageFg
                                            BatchExpiryStatus.EXPIRING_SOON -> semantic.shortFg
                                            BatchExpiryStatus.VALID -> semantic.matchFg
                                            BatchExpiryStatus.NO_EXPIRY -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 1,
                                        softWrap = false,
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
                                                modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp),
                                            )
                                        }
                                    }
                                }
                                if (lot.receivedDate.isNotBlank()) {
                                    Text(
                                        text = "R:${lot.receivedDate}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp).tabularMono(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(6.dp))

                            // Col 4: Compact Edit & Delete actions
                            Row(
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.width(actColWidth),
                            ) {
                                val singleActionWidth = if (canDelete) 29.dp else 48.dp
                                IconButton(
                                    onClick = { onEditBatch(lot) },
                                    enabled = !isReadOnly,
                                    modifier = Modifier
                                        .size(width = singleActionWidth, height = 48.dp)
                                        .testTag("sheet_batch_edit_${lot.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Edit batch ${lot.batchNumber}",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                                if (canDelete) {
                                    IconButton(
                                        onClick = { onDeleteBatch(lot) },
                                        enabled = !isReadOnly,
                                        modifier = Modifier
                                            .size(width = 29.dp, height = 48.dp)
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
                        }
                        if (idx < sortedBatches.lastIndex) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outline,
                            )
                        }
                    }
                }

                // Sticky Total Batch Sum + Average Qty / Weight footer
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outline,
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f))
                        .padding(horizontal = 8.dp, vertical = 7.dp)
                        .testTag("sheet_batch_total_sum_footer"),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "TOTAL BATCH SUM (${batchAggregate.entryCount} ${if (batchAggregate.entryCount == 1) "lot" else "lots"})",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "${formatDisplayQty(batchAggregate.totalQty)} $resolvedUom",
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp).tabularMono(),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                        )
                    }
                    if (batchAggregate.entryCount > 0) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            batchAggregate.avgPerEntry?.let { avgLot ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                                    modifier = Modifier.testTag("sheet_batch_avg_per_lot_badge"),
                                ) {
                                    Text(
                                        text = "Avg / Lot: ${formatDisplayQty(avgLot)} $resolvedUom",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp).tabularMono(),
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            batchAggregate.avgWeightPerPkg?.let { avgPkg ->
                                Surface(
                                    color = semantic.matchBg,
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(0.5.dp, semantic.matchFg.copy(alpha = 0.35f)),
                                    modifier = Modifier.testTag("sheet_batch_avg_pkg_weight_badge"),
                                ) {
                                    Text(
                                        text = "Avg Wt: ${formatDisplayQty(avgPkg)} $resolvedUom / ${batchAggregate.pkgTypeLabel} (${formatQty(batchAggregate.totalPkgCount)} ${batchAggregate.pkgTypeLabel})",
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
