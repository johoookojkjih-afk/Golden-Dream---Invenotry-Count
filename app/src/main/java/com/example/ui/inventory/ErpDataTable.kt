package com.example.ui.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Schedule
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
import com.example.data.model.CountVarianceStatus
import com.example.data.model.InventoryItem
import com.example.ui.theme.DisplayDensity
import com.example.ui.theme.LocalErpSemanticColors
import com.example.ui.theme.tabularMono
import com.example.util.ErpItemColumn
import com.example.util.QuantityAndSortUtils.formatDisplayQty
import com.example.util.QuantityAndSortUtils.formatSignedDisplayQty
import com.example.util.TableColumnPreferences

@Immutable
data class ErpTableColumnMetrics(
    val isCompact: Boolean,
    val rowHeight: Dp,
    val headerHeight: Dp,
    val cellHorizontalPad: Dp,
    val checkboxWidth: Dp,
    val skuWidth: Dp,
    val nameWidth: Dp,
    val erpBalWidth: Dp,
    val countWidth: Dp,
    val diffWidth: Dp,
    val actionWidth: Dp,
    val totalTableWidth: Dp,
    val visibleColumns: Set<ErpItemColumn> = TableColumnPreferences.defaultErpColumns,
)

fun computeErpTableMetrics(
    availableWidth: Dp,
    density: DisplayDensity,
    selectionMode: Boolean,
    showQuickCountAction: Boolean,
    visibleColumns: Set<ErpItemColumn> = TableColumnPreferences.defaultErpColumns,
): ErpTableColumnMetrics {
    val safeColumns = visibleColumns.ifEmpty { TableColumnPreferences.defaultErpColumns }
    val isCompact = density == DisplayDensity.COMPACT || availableWidth < 370.dp
    val rowHeight = if (isCompact) 44.dp else 48.dp
    val headerHeight = if (isCompact) 32.dp else 36.dp
    val cellPad = if (isCompact) 3.dp else 5.dp
    val checkboxWidth = if (selectionMode) 34.dp else 0.dp
    val baseSkuWidth = if (ErpItemColumn.SKU in safeColumns) (if (isCompact) 78.dp else 94.dp) else 0.dp
    val baseNameWidth = if (ErpItemColumn.ITEM_NAME in safeColumns) (if (isCompact) 118.dp else 156.dp) else 0.dp
    val baseErpBalWidth = if (ErpItemColumn.ERP_BAL in safeColumns) (if (isCompact) 68.dp else 82.dp) else 0.dp
    val baseCountWidth = if (ErpItemColumn.COUNT in safeColumns) (if (isCompact) 68.dp else 82.dp) else 0.dp
    val baseDiffWidth = if (ErpItemColumn.DIFF_STATUS in safeColumns) (if (isCompact) 76.dp else 90.dp) else 0.dp
    val actionWidth = if (showQuickCountAction) (if (isCompact) 40.dp else 46.dp) else 0.dp

    val baseMinWidth = (cellPad * 2) +
        checkboxWidth +
        baseSkuWidth +
        baseNameWidth +
        baseErpBalWidth +
        baseCountWidth +
        baseDiffWidth +
        actionWidth
    val resolvedTotal = maxOf(availableWidth, baseMinWidth)
    val extraWidth = (resolvedTotal - baseMinWidth).coerceAtLeast(0.dp)

    var skuWidth = baseSkuWidth
    var nameWidth = baseNameWidth
    var erpBalWidth = baseErpBalWidth
    var countWidth = baseCountWidth
    var diffWidth = baseDiffWidth

    when {
        ErpItemColumn.ITEM_NAME in safeColumns -> nameWidth += extraWidth
        ErpItemColumn.SKU in safeColumns -> skuWidth += extraWidth
        ErpItemColumn.DIFF_STATUS in safeColumns -> diffWidth += extraWidth
        ErpItemColumn.COUNT in safeColumns -> countWidth += extraWidth
        ErpItemColumn.ERP_BAL in safeColumns -> erpBalWidth += extraWidth
    }

    return ErpTableColumnMetrics(
        isCompact = isCompact,
        rowHeight = rowHeight,
        headerHeight = headerHeight,
        cellHorizontalPad = cellPad,
        checkboxWidth = checkboxWidth,
        skuWidth = skuWidth,
        nameWidth = nameWidth,
        erpBalWidth = erpBalWidth,
        countWidth = countWidth,
        diffWidth = diffWidth,
        actionWidth = actionWidth,
        totalTableWidth = resolvedTotal,
        visibleColumns = safeColumns,
    )
}

@Composable
fun rememberFittedErpTableMetrics(
    items: List<InventoryItem>,
    availableWidth: Dp,
    density: DisplayDensity,
    selectionMode: Boolean,
    showQuickCountAction: Boolean,
    visibleColumns: Set<ErpItemColumn> = TableColumnPreferences.defaultErpColumns,
    blindCountMode: Boolean = false,
): ErpTableColumnMetrics {
    val base = remember(availableWidth, density, selectionMode, showQuickCountAction, visibleColumns) {
        computeErpTableMetrics(
            availableWidth = availableWidth,
            density = density,
            selectionMode = selectionMode,
            showQuickCountAction = showQuickCountAction,
            visibleColumns = visibleColumns,
        )
    }
    if (items.isEmpty()) return base

    val textMeasurer = rememberTextMeasurer()
    val composeDensity = LocalDensity.current
    val typography = MaterialTheme.typography

    return remember(items, base, blindCountMode, composeDensity) {
        val safeCols = base.visibleColumns
        val headerStyle = typography.labelSmall.copy(
            fontSize = if (base.isCompact) 9.5.sp else 11.sp,
            fontWeight = FontWeight.Bold,
        )
        val skuStyle = typography.labelSmall.tabularMono().copy(
            fontSize = if (base.isCompact) 9.sp else 10.sp,
            fontWeight = FontWeight.Bold,
        )
        val qtyStyle = typography.bodySmall.tabularMono().copy(
            fontSize = if (base.isCompact) 9.5.sp else 10.5.sp,
            fontWeight = FontWeight.Bold,
        )
        val pillStyle = typography.labelSmall.tabularMono().copy(
            fontSize = if (base.isCompact) 8.5.sp else 9.5.sp,
            fontWeight = FontWeight.Bold,
        )

        val skuWidth = if (ErpItemColumn.SKU in safeCols) {
            val skuCandidate = longestVisualCandidate(
                items.asSequence().map { it.sku.ifBlank { "—" } },
                fallback = "SKU000",
            )
            // Includes ABC badge (~18dp) + spacing + SKU pill padding
            measureFittedColumnDp(
                textMeasurer = textMeasurer,
                density = composeDensity,
                headerText = "SKU / CODE",
                headerStyle = headerStyle,
                contentCandidate = skuCandidate,
                contentStyle = skuStyle,
                extraPadding = 34.dp,
                minWidth = if (base.isCompact) 66.dp else 76.dp,
                maxWidth = 148.dp,
            )
        } else {
            0.dp
        }

        val erpBalWidth = if (ErpItemColumn.ERP_BAL in safeCols) {
            val erpCandidate = longestVisualCandidate(
                items.asSequence().map { item ->
                    if (blindCountMode && !item.isCounted) "Blind" else formatDisplayQty(item.inStockQty)
                },
                fallback = "0",
            )
            measureFittedColumnDp(
                textMeasurer = textMeasurer,
                density = composeDensity,
                headerText = if (blindCountMode) "ERP (BLIND)" else "ERP BAL.",
                headerStyle = headerStyle,
                contentCandidate = erpCandidate,
                contentStyle = qtyStyle,
                extraPadding = base.cellHorizontalPad + 8.dp,
                minWidth = if (base.isCompact) 48.dp else 56.dp,
                maxWidth = 128.dp,
            )
        } else {
            0.dp
        }

        val countWidth = if (ErpItemColumn.COUNT in safeCols) {
            val countCandidate = longestVisualCandidate(
                items.asSequence().map { item ->
                    item.physicalCountQty?.let { formatDisplayQty(it) } ?: "—"
                },
                fallback = "—",
            )
            measureFittedColumnDp(
                textMeasurer = textMeasurer,
                density = composeDensity,
                headerText = "COUNT",
                headerStyle = headerStyle,
                contentCandidate = countCandidate,
                contentStyle = qtyStyle,
                extraPadding = base.cellHorizontalPad + 8.dp,
                minWidth = if (base.isCompact) 46.dp else 54.dp,
                maxWidth = 128.dp,
            )
        } else {
            0.dp
        }

        val diffWidth = if (ErpItemColumn.DIFF_STATUS in safeCols) {
            val diffCandidate = longestVisualCandidate(
                items.asSequence().map { item ->
                    val mask = blindCountMode && !item.isCounted
                    when {
                        mask -> "Pending"
                        item.varianceStatus == CountVarianceStatus.MATCH -> "0"
                        item.varianceStatus == CountVarianceStatus.SHORTAGE ->
                            "${formatSignedDisplayQty(item.countVariance)} Short"
                        item.varianceStatus == CountVarianceStatus.OVERAGE ->
                            "${formatSignedDisplayQty(item.countVariance)} Extra"
                        else -> "Pending"
                    }
                },
                fallback = "0",
            )
            measureFittedColumnDp(
                textMeasurer = textMeasurer,
                density = composeDensity,
                headerText = "STATUS",
                headerStyle = headerStyle,
                contentCandidate = diffCandidate,
                contentStyle = pillStyle,
                extraPadding = 16.dp,
                minWidth = if (base.isCompact) 48.dp else 56.dp,
                maxWidth = 140.dp,
            )
        } else {
            0.dp
        }

        val fixedWithoutName = (base.cellHorizontalPad * 2) +
            base.checkboxWidth +
            skuWidth +
            erpBalWidth +
            countWidth +
            diffWidth +
            base.actionWidth

        var resolvedSkuWidth = skuWidth
        var resolvedErpBalWidth = erpBalWidth
        var resolvedCountWidth = countWidth
        var resolvedDiffWidth = diffWidth

        val nameWidth = if (ErpItemColumn.ITEM_NAME in safeCols) {
            val minNameWidth = if (base.isCompact) 136.dp else 168.dp
            (availableWidth - fixedWithoutName).coerceAtLeast(minNameWidth)
        } else {
            val extra = (availableWidth - fixedWithoutName).coerceAtLeast(0.dp)
            when {
                ErpItemColumn.SKU in safeCols -> resolvedSkuWidth += extra
                ErpItemColumn.DIFF_STATUS in safeCols -> resolvedDiffWidth += extra
                ErpItemColumn.COUNT in safeCols -> resolvedCountWidth += extra
                ErpItemColumn.ERP_BAL in safeCols -> resolvedErpBalWidth += extra
            }
            0.dp
        }

        val resolvedTotal = maxOf(
            availableWidth,
            (base.cellHorizontalPad * 2) +
                base.checkboxWidth +
                resolvedSkuWidth +
                nameWidth +
                resolvedErpBalWidth +
                resolvedCountWidth +
                resolvedDiffWidth +
                base.actionWidth,
        )

        base.copy(
            skuWidth = resolvedSkuWidth,
            nameWidth = nameWidth,
            erpBalWidth = resolvedErpBalWidth,
            countWidth = resolvedCountWidth,
            diffWidth = resolvedDiffWidth,
            totalTableWidth = resolvedTotal,
        )
    }
}

@Composable
fun ErpDataTableHeader(
    metrics: ErpTableColumnMetrics,
    horizontalScrollState: ScrollState,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    searchPlaceholder: String = "Search SKU or Item Name…",
    searchTestTag: String = "erp_table_global_search_input",
    filteredCount: Int,
    totalCount: Int,
    selectionMode: Boolean,
    allSelected: Boolean,
    onToggleSelectAll: () -> Unit,
    showQuickCountAction: Boolean,
    showColumnHeaders: Boolean = true,
    blindCountMode: Boolean = false,
    onOpenColumnPicker: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val headerShape = if (showColumnHeaders) {
        RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
    } else {
        RoundedCornerShape(12.dp)
    }
    val headerBg = MaterialTheme.colorScheme.surfaceVariant
    val headerTextSize = if (metrics.isCompact) 9.5.sp else 11.sp
    val focusManager = LocalFocusManager.current
    var isSearchFocused by remember { mutableStateOf(false) }

    Surface(
        color = headerBg,
        shape = headerShape,
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline,
                shape = headerShape,
            )
            .testTag("erp_table_sticky_header"),
    ) {
        Column {
            // Pinned Global Table Search Bar + Columns Button (stays fixed during horizontal column scroll)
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
                            contentDescription = "Search SKU or Item Name",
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
                                            text = searchPlaceholder,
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

                        val semantic = LocalErpSemanticColors.current
                        val isFiltering = searchQuery.isNotBlank()
                        val badgeText = if (isFiltering) "$filteredCount/$totalCount" else "$totalCount SKUs"
                        val badgeBg = when {
                            isFiltering && filteredCount == 0 -> semantic.overageBg
                            isFiltering -> MaterialTheme.colorScheme.primaryContainer
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        }
                        val badgeFg = when {
                            isFiltering && filteredCount == 0 -> semantic.overageFg
                            isFiltering -> MaterialTheme.colorScheme.onPrimaryContainer
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Surface(
                            color = badgeBg,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.testTag("${searchTestTag}_count_badge"),
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall.tabularMono().copy(
                                    fontSize = if (metrics.isCompact) 10.sp else 11.sp,
                                ),
                                fontWeight = FontWeight.Bold,
                                color = badgeFg,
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
                                    contentDescription = "Clear search",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
                if (onOpenColumnPicker != null) {
                    ColumnsPickerButton(
                        onClick = onOpenColumnPicker,
                        compact = metrics.isCompact,
                        testTag = "${searchTestTag}_columns_button",
                    )
                }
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
                    if (selectionMode) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .width(metrics.checkboxWidth)
                                .fillMaxHeight()
                                .clickable(onClick = onToggleSelectAll)
                                .testTag("table_header_select_all"),
                        ) {
                            Icon(
                                imageVector = if (allSelected) {
                                    Icons.Rounded.CheckBox
                                } else {
                                    Icons.Rounded.CheckBoxOutlineBlank
                                },
                                contentDescription = if (allSelected) "Deselect all" else "Select all",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    if (ErpItemColumn.SKU in metrics.visibleColumns) {
                        Text(
                            text = "SKU / CODE",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = headerTextSize),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            modifier = Modifier
                                .width(metrics.skuWidth)
                                .padding(end = metrics.cellHorizontalPad),
                        )
                    }

                    if (ErpItemColumn.ITEM_NAME in metrics.visibleColumns) {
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

                    if (ErpItemColumn.ERP_BAL in metrics.visibleColumns) {
                        Text(
                            text = if (blindCountMode) "ERP (BLIND)" else "ERP BAL.",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = headerTextSize),
                            fontWeight = FontWeight.Bold,
                            color = if (blindCountMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            modifier = Modifier
                                .width(metrics.erpBalWidth)
                                .padding(end = metrics.cellHorizontalPad),
                        )
                    }

                    if (ErpItemColumn.COUNT in metrics.visibleColumns) {
                        Text(
                            text = "COUNT",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = headerTextSize),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            modifier = Modifier
                                .width(metrics.countWidth)
                                .padding(end = metrics.cellHorizontalPad),
                        )
                    }

                    if (ErpItemColumn.DIFF_STATUS in metrics.visibleColumns) {
                        Text(
                            text = "STATUS",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = headerTextSize),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier.width(metrics.diffWidth),
                        )
                    }

                    if (showQuickCountAction) {
                        Text(
                            text = "ACT",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = headerTextSize),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier.width(metrics.actionWidth),
                        )
                    }
                }
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
        }
    }
}

private val ErpRowBottomShape = RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ErpDataTableRow(
    item: InventoryItem,
    rowIndex: Int,
    isLastRow: Boolean,
    metrics: ErpTableColumnMetrics,
    horizontalScrollState: ScrollState,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    showQuickCountAction: Boolean = false,
    blindCountMode: Boolean = false,
    rowTestTag: String,
    quickCountTestTag: String = "",
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    onQuickCountClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val maskSystemBalance = blindCountMode && !item.isCounted
    val rowBg = when {
        isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
        rowIndex % 2 == 0 -> MaterialTheme.colorScheme.surface
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val rowShape = if (isLastRow) ErpRowBottomShape else RectangleShape

    val (diffBg, diffFg) = varianceColors(item.varianceStatus)
    val diffText = remember(item.varianceStatus, item.countVariance, maskSystemBalance) {
        when {
            maskSystemBalance -> "Pending"
            item.varianceStatus == CountVarianceStatus.MATCH -> "0"
            item.varianceStatus == CountVarianceStatus.SHORTAGE -> "${formatSignedDisplayQty(item.countVariance)} Short"
            item.varianceStatus == CountVarianceStatus.OVERAGE -> "${formatSignedDisplayQty(item.countVariance)} Extra"
            else -> "Pending"
        }
    }

    val skuFontSize = if (metrics.isCompact) 9.sp else 10.sp
    val nameFontSize = if (metrics.isCompact) 10.5.sp else 11.5.sp
    val subFontSize = if (metrics.isCompact) 8.5.sp else 9.5.sp
    val qtyFontSize = if (metrics.isCompact) 9.5.sp else 10.5.sp
    val pillFontSize = if (metrics.isCompact) 8.5.sp else 9.5.sp

    val outlineColor = MaterialTheme.colorScheme.outline
    val semantic = LocalErpSemanticColors.current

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
                    val radius = 12.dp.toPx().coerceAtMost(size.height / 2f)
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
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .testTag(rowTestTag),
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
            if (selectionMode) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .width(metrics.checkboxWidth)
                        .fillMaxHeight()
                        .testTag("select_item_checkbox_${item.id}"),
                ) {
                    Icon(
                        imageVector = if (isSelected) {
                            Icons.Rounded.CheckBox
                        } else {
                            Icons.Rounded.CheckBoxOutlineBlank
                        },
                        contentDescription = if (isSelected) "Deselect ${item.sku}" else "Select ${item.sku}",
                        tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            // 1. ABC Priority + SKU / Code Column
            if (ErpItemColumn.SKU in metrics.visibleColumns) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (metrics.isCompact) 2.dp else 4.dp),
                    modifier = Modifier
                        .width(metrics.skuWidth)
                        .padding(end = metrics.cellHorizontalPad),
                ) {
                    AbcPriorityBadge(
                        abcClass = item.resolvedAbcClass,
                        compact = true,
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(5.dp),
                        modifier = Modifier.weight(1f, fill = false),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = item.sku.ifBlank { "—" },
                                style = MaterialTheme.typography.labelSmall.tabularMono().copy(
                                    fontSize = skuFontSize,
                                    lineHeight = 12.sp,
                                ),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (item.hasPendingWrites) {
                                Spacer(modifier = Modifier.width(2.dp))
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = "Queued sync",
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(9.dp),
                                )
                            }
                        }
                    }
                }
            }

            // 2. Item Name Column (auto-wraps cleanly with full UOM / Category / Warehouse info)
            if (ErpItemColumn.ITEM_NAME in metrics.visibleColumns) {
                Column(
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .width(metrics.nameWidth)
                        .padding(end = metrics.cellHorizontalPad),
                ) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = nameFontSize,
                            lineHeight = if (metrics.isCompact) 13.sp else 14.5.sp,
                        ),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    val subTag = remember(item.id, item.uom, item.category, item.warehouseName) {
                        buildString {
                            append(item.uom.ifBlank { "pcs" })
                            if (item.category.isNotBlank()) {
                                append(" · ")
                                append(item.category)
                            }
                            if (item.warehouseName.isNotBlank()) {
                                append(" · ")
                                append(item.warehouseName)
                            }
                        }
                    }
                    Text(
                        text = subTag,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = subFontSize,
                            lineHeight = 12.sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // 3. ERP Bal. (right-aligned inStockQty, masked while uncounted in Blind Count Mode)
            if (ErpItemColumn.ERP_BAL in metrics.visibleColumns) {
                Text(
                    text = if (maskSystemBalance) "Blind" else formatDisplayQty(item.inStockQty),
                    style = MaterialTheme.typography.bodySmall.tabularMono().copy(
                        fontSize = qtyFontSize,
                        lineHeight = 13.sp,
                    ),
                    fontWeight = if (maskSystemBalance) FontWeight.Normal else FontWeight.SemiBold,
                    color = when {
                        maskSystemBalance -> MaterialTheme.colorScheme.onSurfaceVariant
                        item.isOutOfStock -> semantic.overageFg
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                    textAlign = TextAlign.End,
                    softWrap = false,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .width(metrics.erpBalWidth)
                        .padding(end = metrics.cellHorizontalPad),
                )
            }

            // 4. Count (right-aligned physicalCountQty, "—" when pending)
            if (ErpItemColumn.COUNT in metrics.visibleColumns) {
                Text(
                    text = item.physicalCountQty?.let { formatDisplayQty(it) } ?: "—",
                    style = MaterialTheme.typography.bodySmall.tabularMono().copy(
                        fontSize = qtyFontSize,
                        lineHeight = 13.sp,
                    ),
                    fontWeight = if (item.isCounted) FontWeight.Bold else FontWeight.Normal,
                    color = if (item.isCounted) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    textAlign = TextAlign.End,
                    softWrap = false,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .width(metrics.countWidth)
                        .padding(end = metrics.cellHorizontalPad),
                )
            }

            // 5. Diff / Status Pill
            if (ErpItemColumn.DIFF_STATUS in metrics.visibleColumns) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.width(metrics.diffWidth),
                ) {
                    Surface(
                        color = diffBg,
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = diffText,
                            style = MaterialTheme.typography.labelSmall.tabularMono().copy(
                                fontSize = pillFontSize,
                                lineHeight = 11.5.sp,
                            ),
                            fontWeight = FontWeight.Bold,
                            color = diffFg,
                            softWrap = false,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.5.dp),
                        )
                    }
                }
            }

            // 6. Optional Quick-Count Icon Button (Stock Count tab)
            if (showQuickCountAction) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .width(metrics.actionWidth)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onQuickCountClick)
                        .then(
                            if (quickCountTestTag.isNotBlank()) {
                                Modifier.testTag(quickCountTestTag)
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.FactCheck,
                        contentDescription = "Count stock for ${item.sku}",
                        tint = if (item.isCounted) semantic.matchFg else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }
        if (!isLastRow) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
            )
        }
    }
}
