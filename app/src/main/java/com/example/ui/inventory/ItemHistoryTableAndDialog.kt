package com.example.ui.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Warehouse
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.BatchExpiryStatus
import com.example.data.model.CountHistory
import com.example.data.model.CountVarianceStatus
import com.example.ui.theme.DisplayDensity
import com.example.ui.theme.ErpSecondaryButton
import com.example.ui.theme.ErpTokens
import com.example.ui.theme.LocalDisplayDensity
import com.example.ui.theme.LocalErpSemanticColors
import com.example.ui.theme.erpSoftCardShadow
import com.example.ui.theme.tabularMono
import com.example.util.QuantityAndSortUtils.formatDisplayQty
import com.example.util.QuantityAndSortUtils.formatSignedDisplayQty
import com.example.util.QuantityAndSortUtils.isZeroQty
import java.text.SimpleDateFormat
import java.util.Locale

private data class ItemHistoryTableMetrics(
    val isCompact: Boolean,
    val cellPad: Dp,
    val rowHeight: Dp,
    val dateTimeWidth: Dp,
    val erpBalWidth: Dp,
    val countedWidth: Dp,
    val varianceWidth: Dp,
    val countedByWidth: Dp,
    val totalWidth: Dp,
)

private fun computeItemHistoryTableMetrics(
    availableWidth: Dp,
    density: DisplayDensity,
): ItemHistoryTableMetrics {
    val isCompact = density == DisplayDensity.COMPACT
    val cellPad = if (isCompact) 5.dp else 7.dp
    val rowHeight = if (isCompact) 38.dp else 42.dp
    val minDateW = if (isCompact) 92.dp else 104.dp
    val minErpW = if (isCompact) 66.dp else 74.dp
    val minCountW = if (isCompact) 66.dp else 74.dp
    val minVarW = if (isCompact) 68.dp else 76.dp
    val minByW = if (isCompact) 78.dp else 90.dp

    val minTotal = (cellPad * 2) + minDateW + minErpW + minCountW + minVarW + minByW
    val extra = (availableWidth - minTotal).coerceAtLeast(0.dp)
    val dateW = minDateW + (extra * 0.40f)
    val byW = minByW + (extra * 0.60f)
    val total = (cellPad * 2) + dateW + minErpW + minCountW + minVarW + byW

    return ItemHistoryTableMetrics(
        isCompact = isCompact,
        cellPad = cellPad,
        rowHeight = rowHeight,
        dateTimeWidth = dateW,
        erpBalWidth = minErpW,
        countedWidth = minCountW,
        varianceWidth = minVarW,
        countedByWidth = byW,
        totalWidth = total,
    )
}

/**
 * Clean, aligned ERP Data Table for Recent Count History inside ItemDetailScreen.
 * Supports horizontal scrolling on narrow phones so numeric columns never truncate,
 * and clicking any row opens the Count Audit Detail popup.
 */
@Composable
fun ItemRecentHistoryErpTable(
    records: List<CountHistory>,
    onSelectRecord: (CountHistory) -> Unit,
    modifier: Modifier = Modifier,
) {
    val displayDensity = LocalDisplayDensity.current
    val horizontalScroll = rememberScrollState()
    val rowDateFormatter = remember { SimpleDateFormat("MM/dd HH:mm", Locale.getDefault()) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .testTag("item_detail_history_table"),
    ) {
        val availableWidth = maxWidth.coerceAtLeast(240.dp)
        val baseMetrics = remember(availableWidth, displayDensity) {
            computeItemHistoryTableMetrics(availableWidth, displayDensity)
        }
        val textMeasurer = rememberTextMeasurer()
        val composeDensity = LocalDensity.current
        val typography = MaterialTheme.typography
        val metrics = remember(records, baseMetrics, composeDensity) {
            if (records.isEmpty()) {
                baseMetrics
            } else {
                val headerStyle = typography.labelSmall.copy(
                    fontSize = if (baseMetrics.isCompact) 9.sp else 9.5.sp,
                    fontWeight = FontWeight.Bold,
                )
                val numStyle = typography.bodySmall.copy(
                    fontSize = if (baseMetrics.isCompact) 10.sp else 11.sp,
                ).tabularMono()
                val metaStyle = typography.labelSmall.copy(
                    fontSize = if (baseMetrics.isCompact) 9.5.sp else 10.5.sp,
                )

                val erpCand = longestVisualCandidate(records.asSequence().map { formatDisplayQty(it.erpClosingBalance) }, "0")
                val erpW = measureFittedColumnDp(textMeasurer, composeDensity, "ERP BAL.", headerStyle, erpCand, numStyle, baseMetrics.cellPad + 6.dp, 50.dp, 118.dp)

                val countCand = longestVisualCandidate(records.asSequence().map { formatDisplayQty(it.physicalCountQty) }, "0")
                val countW = measureFittedColumnDp(textMeasurer, composeDensity, "COUNTED", headerStyle, countCand, numStyle, baseMetrics.cellPad + 6.dp, 52.dp, 118.dp)

                val diffCand = longestVisualCandidate(
                    records.asSequence().map { rec ->
                        when (rec.varianceStatus) {
                            CountVarianceStatus.MATCH -> "0"
                            CountVarianceStatus.SHORTAGE, CountVarianceStatus.OVERAGE -> formatSignedDisplayQty(rec.variance)
                            CountVarianceStatus.UNCOUNTED -> "—"
                        }
                    },
                    "0",
                )
                val varW = measureFittedColumnDp(textMeasurer, composeDensity, "DIFF", headerStyle, diffCand, numStyle, baseMetrics.cellPad + 14.dp, 46.dp, 116.dp)

                val byCand = longestVisualCandidate(records.asSequence().map { it.countedByName.ifBlank { "Member" } }, "Member")
                val byW = measureFittedColumnDp(textMeasurer, composeDensity, "BY", headerStyle, byCand, metaStyle, 8.dp, 64.dp, 128.dp)

                val fixed = (baseMetrics.cellPad * 2) + erpW + countW + varW + byW
                val dateW = (availableWidth - fixed).coerceAtLeast(if (baseMetrics.isCompact) 86.dp else 98.dp)
                val total = maxOf(availableWidth, fixed + dateW)

                baseMetrics.copy(
                    dateTimeWidth = dateW,
                    erpBalWidth = erpW,
                    countedWidth = countW,
                    varianceWidth = varW,
                    countedByWidth = byW,
                    totalWidth = total,
                )
            }
        }
        val headerFont = if (metrics.isCompact) 9.sp else 9.5.sp
        val numFont = if (metrics.isCompact) 10.sp else 11.sp
        val metaFont = if (metrics.isCompact) 9.5.sp else 10.5.sp

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .erpSoftCardShadow(shape = ErpTokens.CardShape)
                .clip(ErpTokens.CardShape)
                .border(1.dp, MaterialTheme.colorScheme.outline, ErpTokens.CardShape)
                .background(MaterialTheme.colorScheme.surface),
        ) {
            // Sticky Header Strip
            ItemHistoryTableHeader(
                metrics = metrics,
                horizontalScroll = horizontalScroll,
                fontSize = headerFont,
            )
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)

            records.forEachIndexed { idx, record ->
                val zebraBg = if (idx % 2 == 0) {
                    MaterialTheme.colorScheme.surface
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f)
                }
                val (varBg, varFg) = varianceColors(record.varianceStatus)
                val diffText = when (record.varianceStatus) {
                    CountVarianceStatus.MATCH -> "0"
                    CountVarianceStatus.SHORTAGE, CountVarianceStatus.OVERAGE ->
                        formatSignedDisplayQty(record.variance)
                    CountVarianceStatus.UNCOUNTED -> "—"
                }
                val dateLabel = record.countedAt?.toDate()?.let { rowDateFormatter.format(it) } ?: "Just now"
                val detailTags = buildList {
                    if (record.batchBreakdown.isNotEmpty()) add("${record.batchBreakdown.size} lot")
                    if (record.locationBreakdown.isNotEmpty()) add("${record.locationBreakdown.size} loc")
                }.joinToString("·")

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(zebraBg)
                        .clickable { onSelectRecord(record) }
                        .horizontalScroll(horizontalScroll)
                        .width(metrics.totalWidth)
                        .heightIn(min = metrics.rowHeight)
                        .padding(horizontal = metrics.cellPad, vertical = 4.dp)
                        .testTag("item_history_row_${record.id}"),
                ) {
                    // 1. Date / Time
                    Column(
                        modifier = Modifier
                            .width(metrics.dateTimeWidth)
                            .padding(end = metrics.cellPad),
                    ) {
                        Text(
                            text = dateLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = metaFont).tabularMono(),
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false,
                        )
                        if (record.sessionTitle.isNotBlank()) {
                            Text(
                                text = record.sessionTitle,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    // 2. ERP Bal.
                    Text(
                        text = formatDisplayQty(record.erpClosingBalance),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = numFont).tabularMono(),
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .width(metrics.erpBalWidth)
                            .padding(end = metrics.cellPad),
                    )

                    // 3. Physical Count
                    Text(
                        text = formatDisplayQty(record.physicalCountQty),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = numFont).tabularMono(),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .width(metrics.countedWidth)
                            .padding(end = metrics.cellPad),
                    )

                    // 4. Variance
                    Surface(
                        color = varBg,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .width(metrics.varianceWidth)
                            .padding(end = metrics.cellPad),
                    ) {
                        Text(
                            text = diffText,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = numFont).tabularMono(),
                            fontWeight = FontWeight.Bold,
                            color = varFg,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                        )
                    }

                    // 5. Counted By (+ lot/loc indicator)
                    Column(
                        modifier = Modifier.width(metrics.countedByWidth),
                    ) {
                        Text(
                            text = record.countedByName.ifBlank { "Member" },
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = metaFont),
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (detailTags.isNotBlank() || record.notes.isNotBlank()) {
                            Text(
                                text = detailTags.ifBlank { "Note" },
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }

                if (idx < records.lastIndex) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }
        }
    }
}

@Composable
private fun ItemHistoryTableHeader(
    metrics: ItemHistoryTableMetrics,
    horizontalScroll: ScrollState,
    fontSize: androidx.compose.ui.unit.TextUnit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .horizontalScroll(horizontalScroll)
            .width(metrics.totalWidth)
            .padding(horizontal = metrics.cellPad, vertical = if (metrics.isCompact) 6.dp else 8.dp),
    ) {
        Text(
            text = "DATE / TIME",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = fontSize),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier
                .width(metrics.dateTimeWidth)
                .padding(end = metrics.cellPad),
        )
        Text(
            text = "ERP BAL.",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = fontSize),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier
                .width(metrics.erpBalWidth)
                .padding(end = metrics.cellPad),
        )
        Text(
            text = "COUNTED",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = fontSize),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier
                .width(metrics.countedWidth)
                .padding(end = metrics.cellPad),
        )
        Text(
            text = "VARIANCE",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = fontSize),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier
                .width(metrics.varianceWidth)
                .padding(end = metrics.cellPad),
        )
        Text(
            text = "COUNTED BY",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = fontSize),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.width(metrics.countedByWidth),
        )
    }
}

/**
 * Clean Count Audit Detail popup shown when tapping any history row in Full Item Details.
 * Displays exact Batch/Lot breakdown table and Location breakdown table recorded for that snapshot.
 */
@Composable
fun CountAuditDetailPopup(
    record: CountHistory,
    timestampText: String,
    onDismiss: () -> Unit,
) {
    val isCompact = LocalDisplayDensity.current == DisplayDensity.COMPACT
    val semantic = LocalErpSemanticColors.current
    val (varBg, varFg) = varianceColors(record.varianceStatus)
    val resolvedUom = record.uom.ifBlank { "pcs" }
    val varianceDisplay = if (isZeroQty(record.variance)) "0" else formatSignedDisplayQty(record.variance)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = ErpTokens.DialogShape,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isCompact) 12.dp else 20.dp)
                .widthIn(max = 560.dp)
                .heightIn(max = 640.dp)
                .erpSoftCardShadow(shape = ErpTokens.DialogShape, elevation = 4.dp)
                .testTag("item_history_audit_popup"),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Header Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            if (record.sku.isNotBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(8.dp),
                                ) {
                                    Text(
                                        text = record.sku,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp).tabularMono(),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text(
                                    text = resolvedUom,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                            Text(
                                text = timestampText,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = record.itemName.ifBlank { "Count Audit Detail" },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close audit detail",
                        )
                    }
                }

                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)

                // Scrollable Details Body
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // 3-Metric Strip
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = ErpTokens.ButtonShape,
                            modifier = Modifier.weight(1f),
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                                Text(
                                    text = "ERP CLOSING",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "${formatDisplayQty(record.erpClosingBalance)} $resolvedUom",
                                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp).tabularMono(),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                        Surface(
                            color = semantic.primaryLight,
                            shape = ErpTokens.ButtonShape,
                            modifier = Modifier.weight(1f),
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                                Text(
                                    text = "COUNTED",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = "${formatDisplayQty(record.physicalCountQty)} $resolvedUom",
                                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp).tabularMono(),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                        Surface(
                            color = varBg,
                            shape = ErpTokens.ButtonShape,
                            modifier = Modifier.weight(0.9f),
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                                Text(
                                    text = when (record.varianceStatus) {
                                        CountVarianceStatus.MATCH -> "MATCH"
                                        CountVarianceStatus.SHORTAGE -> "SHORT (-)"
                                        CountVarianceStatus.OVERAGE -> "EXTRA (+)"
                                        CountVarianceStatus.UNCOUNTED -> "VARIANCE"
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                                    color = varFg,
                                )
                                Text(
                                    text = varianceDisplay,
                                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.sp).tabularMono(),
                                    fontWeight = FontWeight.Bold,
                                    color = varFg,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }

                    if (record.hasGoodDamagedSplit) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Surface(
                                color = semantic.matchBg,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = "Good: ${formatDisplayQty(record.effectiveGoodCountQty)} $resolvedUom",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp).tabularMono(),
                                    fontWeight = FontWeight.Bold,
                                    color = semantic.matchFg,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                )
                            }
                            Surface(
                                color = semantic.shortBg,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = "Damaged: ${formatDisplayQty(record.effectiveDamagedCountQty)} $resolvedUom",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp).tabularMono(),
                                    fontWeight = FontWeight.Bold,
                                    color = semantic.shortFg,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }

                    // Metadata Card
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = ErpTokens.CardShape,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "COUNTED BY",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = record.countedByName.ifBlank { "Member" },
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "SESSION",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = record.sessionTitle.ifBlank { "Continuous Stocktake" },
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (record.recountRequired) {
                                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                                Surface(
                                    color = semantic.recountBg,
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(0.75.dp, semantic.recountBorder),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "RECOUNT FLAGGED · Exceeded workspace tolerance",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        fontWeight = FontWeight.Bold,
                                        color = semantic.recountFg,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                            }
                            if (record.varianceReason.isNotBlank()) {
                                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                                Text(
                                    text = "Reason: ${record.varianceReason}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                    fontWeight = FontWeight.SemiBold,
                                    color = varFg,
                                )
                            }
                            if (record.packageSummary.isNotBlank()) {
                                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                                Text(
                                    text = "Pkg: ${record.packageSummary}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp).tabularMono(),
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            if (record.notes.isNotBlank()) {
                                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                                Text(
                                    text = "Note: ${record.notes}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }

                    // Batch / Lot Breakdown Table
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ErpTokens.CardShape)
                            .border(1.dp, MaterialTheme.colorScheme.outline, ErpTokens.CardShape),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Science,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = "BATCH / LOT BREAKDOWN (${record.batchBreakdown.size})",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (record.batchBreakdown.isEmpty()) {
                            Text(
                                text = "No batch lots recorded in this count snapshot.",
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(9.dp),
                            )
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = "LOT / WH",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1.2f),
                                )
                                Text(
                                    text = "QTY",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.weight(0.85f),
                                )
                                Text(
                                    text = "EXP / RECV.",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                            record.batchBreakdown.forEachIndexed { idx, bb ->
                                val (_, expFg) = when (bb.expiryStatusEnum) {
                                    BatchExpiryStatus.EXPIRED -> semantic.overageBg to semantic.overageFg
                                    BatchExpiryStatus.EXPIRING_SOON -> semantic.shortBg to semantic.shortFg
                                    BatchExpiryStatus.VALID -> semantic.matchBg to semantic.matchFg
                                    BatchExpiryStatus.NO_EXPIRY -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            if (idx % 2 == 0) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerLow,
                                        )
                                        .padding(horizontal = 8.dp, vertical = 5.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1.2f)) {
                                        Text(
                                            text = bb.batchNumber,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp).tabularMono(),
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (bb.warehouseName.isNotBlank()) {
                                            Text(
                                                text = bb.warehouseName,
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    Text(
                                        text = "${formatDisplayQty(bb.quantity)} ${bb.uom.ifBlank { resolvedUom }}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp).tabularMono(),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        textAlign = TextAlign.End,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.weight(0.85f),
                                    )
                                    Column(
                                        horizontalAlignment = Alignment.End,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text(
                                            text = bb.expiryDate.ifBlank { "No Exp" },
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp).tabularMono(),
                                            fontWeight = FontWeight.SemiBold,
                                            color = expFg,
                                            maxLines = 1,
                                        )
                                        if (bb.receivedDate.isNotBlank()) {
                                            Text(
                                                text = "R:${bb.receivedDate}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp).tabularMono(),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                                if (idx < record.batchBreakdown.lastIndex) {
                                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                                }
                            }
                        }
                    }

                    // Location Breakdown Table
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ErpTokens.CardShape)
                            .border(1.dp, MaterialTheme.colorScheme.outline, ErpTokens.CardShape),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LocationOn,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = "LOCATION BREAKDOWN (${record.locationBreakdown.size})",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (record.locationBreakdown.isEmpty()) {
                            Text(
                                text = "No rack/location breakdown recorded in this count snapshot.",
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(9.dp),
                            )
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = "LOCATION / DEPOT",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1.4f),
                                )
                                Text(
                                    text = "QTY",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.weight(0.9f),
                                )
                            }
                            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                            record.locationBreakdown.forEachIndexed { idx, loc ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            if (idx % 2 == 0) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerLow,
                                        )
                                        .padding(horizontal = 8.dp, vertical = 5.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1.4f)) {
                                        Text(
                                            text = buildString {
                                                append(loc.locationName)
                                                if (loc.warehouseName.isNotBlank()) append(" (${loc.warehouseName})")
                                            },
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (loc.packageSummary.isNotBlank()) {
                                            Text(
                                                text = loc.packageSummary,
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp).tabularMono(),
                                                color = semantic.matchFg,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    Text(
                                        text = "${formatDisplayQty(loc.quantity)} ${loc.uom.ifBlank { resolvedUom }}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp).tabularMono(),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        textAlign = TextAlign.End,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.weight(0.9f),
                                    )
                                }
                                if (idx < record.locationBreakdown.lastIndex) {
                                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                                }
                            }
                        }
                    }

                    // Warehouse Split Table (if multi-depot or recorded)
                    if (record.warehouseBreakdown.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(ErpTokens.CardShape)
                                .border(1.dp, MaterialTheme.colorScheme.outline, ErpTokens.CardShape),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Warehouse,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "WAREHOUSE SPLIT (${record.warehouseBreakdown.size})",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            record.warehouseBreakdown.forEachIndexed { idx, wb ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            if (idx % 2 == 0) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerLow,
                                        )
                                        .padding(horizontal = 8.dp, vertical = 5.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = wb.warehouseName.ifBlank { "Unassigned" },
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = "${formatDisplayQty(wb.quantity)} ${wb.uom.ifBlank { resolvedUom }}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp).tabularMono(),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                                if (idx < record.warehouseBreakdown.lastIndex) {
                                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))
                ErpSecondaryButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("item_history_audit_popup_close"),
                ) {
                    Text("Close")
                }
            }
        }
    }
}
