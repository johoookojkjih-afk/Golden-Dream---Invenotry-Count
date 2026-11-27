package com.example.ui.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Warehouse
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.BatchExpiryStatus
import com.example.data.model.CountVarianceStatus
import com.example.data.model.InventoryItem
import com.example.data.model.StockBatch
import com.example.ui.theme.AmberShortage
import com.example.ui.theme.AmberShortageSoft
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CrimsonSoft
import com.example.ui.theme.DisplayDensity
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.EmeraldSync
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalDisplayDensity
import com.example.ui.theme.SignalOrange
import com.example.ui.theme.SlateCobalt
import com.example.ui.theme.SlateMist
import com.example.util.DashboardAnalyticsUtils
import com.example.util.DashboardCategorySummary
import com.example.util.DistributionSegment
import com.example.util.QuantityAndSortUtils.formatQty
import com.example.util.QuantityAndSortUtils.formatSignedQty
import com.example.util.QuantityAndSortUtils.isZeroQty
import kotlin.math.abs
import kotlin.math.roundToInt

private val NoExpiryBlue = SlateCobalt
private val NoExpiryBlueSoft = SlateMist
private val ChartPalette = listOf(
    SlateCobalt,
    EmeraldSync,
    SignalOrange,
    AmberShortage,
    Color(0xFF7C3AED),
    Color(0xFF0891B2),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AuditCompletionDonutCard(
    model: DashboardUiModel,
    onOpenStockCount: (QuickCountStatusFilter) -> Unit,
    onExportCsv: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDisplayDensity.current
    val isCompact = density == DisplayDensity.COMPACT
    val pctAudited = if (model.totalSkus > 0) {
        ((model.countedSkus * 100f) / model.totalSkus.toFloat()).roundToInt().coerceIn(0, 100)
    } else {
        0
    }
    val sweepProgress = 1f

    val netColor = when {
        model.countedSkus == 0 -> MaterialTheme.colorScheme.onSurfaceVariant
        isZeroQty(model.netCountVariance) -> EmeraldSync
        model.netCountVariance < 0.0 -> AmberShortage
        else -> CrimsonAlert
    }

    val pendingColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    val trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.24f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("dashboard_physical_count_card"),
    ) {
        BoxWithConstraints {
            val narrowPhone = maxWidth < 360.dp || isCompact
            val cardPad = if (narrowPhone) 12.dp else 16.dp
            val ringSize = if (narrowPhone) 98.dp else 120.dp
            val strokeDp = if (narrowPhone) 13.dp else 16.dp

            Column(
                modifier = Modifier.padding(cardPad),
                verticalArrangement = Arrangement.spacedBy(if (narrowPhone) 10.dp else 12.dp),
            ) {
                // Header row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "PHYSICAL AUDIT PROGRESS",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${model.countedSkus} / ${model.totalSkus} SKUs counted",
                            style = if (narrowPhone) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val hideNetVariance = model.blindCountMode && model.uncountedSkus > 0
                    Surface(
                        color = when {
                            hideNetVariance -> SlateMist
                            model.countedSkus == 0 -> MaterialTheme.colorScheme.surfaceVariant
                            isZeroQty(model.netCountVariance) -> EmeraldSoft
                            model.netCountVariance < 0.0 -> AmberShortageSoft
                            else -> CrimsonSoft
                        },
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Text(
                            text = when {
                                hideNetVariance -> "Blind Mode"
                                model.countedSkus == 0 -> "Uncounted"
                                else -> "Net ${formatSignedQty(model.netCountVariance)}"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = if (hideNetVariance) SlateCobalt else netColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }

                // Donut Ring + Interactive Status Pills
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(if (narrowPhone) 10.dp else 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(ringSize)
                            .testTag("dashboard_donut_canvas"),
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val strokePx = strokeDp.toPx()
                            val diameter = size.minDimension - strokePx
                            val topLeft = Offset(
                                (size.width - diameter) / 2f,
                                (size.height - diameter) / 2f,
                            )
                            val arcSize = Size(diameter, diameter)

                            drawArc(
                                color = trackColor,
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokePx),
                            )

                            val total = model.totalSkus.coerceAtLeast(0)
                            if (total > 0) {
                                val segments = listOf(
                                    model.matchedSkus to EmeraldSync,
                                    model.shortageSkus to AmberShortage,
                                    model.overageSkus to CrimsonAlert,
                                    model.uncountedSkus to pendingColor,
                                ).filter { it.first > 0 }

                                val gapDeg = if (segments.size > 1) 3f else 0f
                                val usableDeg = (360f - gapDeg * segments.size).coerceAtLeast(180f)
                                var currentAngle = -90f
                                segments.forEach { (count, segColor) ->
                                    val sweep = ((count.toFloat() / total.toFloat()) * usableDeg) * sweepProgress
                                    if (sweep > 0.5f) {
                                        drawArc(
                                            color = segColor,
                                            startAngle = currentAngle,
                                            sweepAngle = sweep,
                                            useCenter = false,
                                            topLeft = topLeft,
                                            size = arcSize,
                                            style = Stroke(width = strokePx, cap = StrokeCap.Butt),
                                        )
                                    }
                                    currentAngle += sweep + gapDeg
                                }
                            }
                        }

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "$pctAudited%",
                                style = if (narrowPhone) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "audited",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    // Interactive 2x2 Legend Pills
                    FlowRow(
                        modifier = Modifier.weight(1f),
                        maxItemsInEachRow = 2,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        DonutLegendPill(
                            label = "Matched",
                            count = model.matchedSkus,
                            bg = EmeraldSoft,
                            fg = EmeraldSync,
                            compact = narrowPhone,
                            onClick = { onOpenStockCount(QuickCountStatusFilter.MATCHED) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("donut_legend_match"),
                        )
                        DonutLegendPill(
                            label = "Short (-)",
                            count = model.shortageSkus,
                            bg = AmberShortageSoft,
                            fg = AmberShortage,
                            compact = narrowPhone,
                            onClick = { onOpenStockCount(QuickCountStatusFilter.SHORT) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("donut_legend_short"),
                        )
                        DonutLegendPill(
                            label = "Extra (+)",
                            count = model.overageSkus,
                            bg = CrimsonSoft,
                            fg = CrimsonAlert,
                            compact = narrowPhone,
                            onClick = { onOpenStockCount(QuickCountStatusFilter.EXTRA) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("donut_legend_extra"),
                        )
                        DonutLegendPill(
                            label = "Pending",
                            count = model.uncountedSkus,
                            bg = MaterialTheme.colorScheme.surfaceVariant,
                            fg = MaterialTheme.colorScheme.onSurfaceVariant,
                            compact = narrowPhone,
                            onClick = { onOpenStockCount(QuickCountStatusFilter.PENDING) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("donut_legend_pending"),
                        )
                    }
                }

                // Action buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(if (narrowPhone) 8.dp else 10.dp),
                ) {
                    Button(
                        onClick = { onOpenStockCount(QuickCountStatusFilter.ALL) },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1.25f)
                            .testTag("dash_open_stock_count_btn"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.FactCheck,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (narrowPhone) "Stock Count" else "Open Stock Count",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    FilledTonalButton(
                        onClick = onExportCsv,
                        enabled = model.totalSkus > 0,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("dash_export_count_csv_btn"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Export CSV", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun DonutLegendPill(
    label: String,
    count: Int,
    bg: Color,
    fg: Color,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        color = bg,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = if (compact) 8.dp else 10.dp,
                vertical = if (compact) 6.dp else 8.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(fg),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = fg,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = count.toString(),
                style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = fg,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun WarehouseDistributionBarCard(
    warehouses: List<DashboardWarehouseSummary>,
    onOpenWarehouses: () -> Unit,
    onSelectWarehouse: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDisplayDensity.current
    val isCompact = density == DisplayDensity.COMPACT
    val barProgress = 1f

    val maxScale = remember(warehouses) {
        warehouses.maxOfOrNull { maxOf(it.closingUnits, it.countedUnits) }?.coerceAtLeast(1.0) ?: 1.0
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.24f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("dashboard_warehouses_card"),
    ) {
        BoxWithConstraints {
            val narrow = maxWidth < 360.dp || isCompact
            val pad = if (narrow) 12.dp else 16.dp
            val barHeight = if (narrow) 6.dp else 8.dp
            val trackBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)

            Column(
                modifier = Modifier
                    .padding(pad)
                    .testTag("dashboard_warehouse_chart"),
                verticalArrangement = Arrangement.spacedBy(if (narrow) 8.dp else 10.dp),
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
                        Icon(
                            imageVector = Icons.Rounded.Warehouse,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Column {
                            Text(
                                text = "WAREHOUSE STOCK DISTRIBUTION",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "ERP Closing vs Physical Count per depot",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    TextButton(onClick = onOpenWarehouses) {
                        Text("Depots")
                    }
                }

                // Legend strip
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChartLegendDot(color = SlateCobalt, label = "ERP Closing")
                    ChartLegendDot(color = EmeraldSync, label = "Matched")
                    ChartLegendDot(color = AmberShortage, label = "Short")
                    ChartLegendDot(color = CrimsonAlert, label = "Extra")
                }

                if (warehouses.isEmpty()) {
                    Text(
                        text = "Add warehouses or sync Access items to compare ERP Closing vs Physical Count across depots.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    warehouses.forEachIndexed { idx, wh ->
                        if (idx > 0) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
                        }
                        val closingFrac = ((wh.closingUnits / maxScale).toFloat().coerceIn(0f, 1f)) * barProgress
                        val countedFrac = ((wh.countedUnits / maxScale).toFloat().coerceIn(0f, 1f)) * barProgress
                        val diff = wh.countedUnits - wh.closingUnits
                        val physicalBarColor = when {
                            wh.countedUnits <= 0.0 -> MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                            isZeroQty(diff) -> EmeraldSync
                            diff < 0.0 -> AmberShortage
                            else -> CrimsonAlert
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelectWarehouse(wh.warehouseId) }
                                .padding(vertical = if (narrow) 4.dp else 6.dp, horizontal = 2.dp),
                            verticalArrangement = Arrangement.spacedBy(if (narrow) 4.dp else 6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = wh.warehouseName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${wh.skuCount} SKU(s) · ${wh.lotCount} lot(s)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "Close ${formatQty(wh.closingUnits)}u",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        color = SlateCobalt,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = "Phys ${formatQty(wh.countedUnits)}u",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        color = if (wh.countedUnits > 0.0) physicalBarColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }

                            // Grouped dual horizontal Canvas bars
                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(barHeight * 2 + 4.dp),
                            ) {
                                val hPx = barHeight.toPx()
                                val gapPx = 4.dp.toPx()
                                val radius = CornerRadius(hPx / 2f, hPx / 2f)

                                // Row 1: ERP Closing Balance
                                drawRoundRect(
                                    color = trackBg,
                                    topLeft = Offset.Zero,
                                    size = Size(size.width, hPx),
                                    cornerRadius = radius,
                                )
                                if (wh.closingUnits > 0.0) {
                                    drawRoundRect(
                                        color = SlateCobalt,
                                        topLeft = Offset.Zero,
                                        size = Size((size.width * closingFrac).coerceAtLeast(4.dp.toPx()), hPx),
                                        cornerRadius = radius,
                                    )
                                }

                                // Row 2: Physical Count
                                val row2Top = hPx + gapPx
                                drawRoundRect(
                                    color = trackBg,
                                    topLeft = Offset(0f, row2Top),
                                    size = Size(size.width, hPx),
                                    cornerRadius = radius,
                                )
                                if (wh.countedUnits > 0.0) {
                                    drawRoundRect(
                                        color = physicalBarColor,
                                        topLeft = Offset(0f, row2Top),
                                        size = Size((size.width * countedFrac).coerceAtLeast(4.dp.toPx()), hPx),
                                        cornerRadius = radius,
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

@Composable
fun CategoryBreakdownCard(
    categories: List<DashboardCategorySummary>,
    onOpenInventory: () -> Unit,
    onSelectCategory: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDisplayDensity.current
    val isCompact = density == DisplayDensity.COMPACT
    var showAllCategories by remember { mutableStateOf(false) }

    val visibleCategories = remember(categories, showAllCategories) {
        if (showAllCategories || categories.size <= 5) categories else categories.take(5)
    }
    val maxCatUnits = remember(categories) {
        categories.maxOfOrNull { maxOf(it.closingUnits, it.countedUnits) }?.coerceAtLeast(1.0) ?: 1.0
    }

    val barProgress = 1f

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.24f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("dashboard_category_chart"),
    ) {
        BoxWithConstraints {
            val narrow = maxWidth < 360.dp || isCompact
            val pad = if (narrow) 12.dp else 16.dp
            val barHeight = if (narrow) 8.dp else 10.dp
            val trackBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)

            Column(
                modifier = Modifier.padding(pad),
                verticalArrangement = Arrangement.spacedBy(if (narrow) 8.dp else 10.dp),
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
                        Icon(
                            imageVector = Icons.Rounded.Category,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Column {
                            Text(
                                text = "CATEGORY STOCK & VARIANCE",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "Top categories by volume & shortages",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    TextButton(onClick = onOpenInventory) {
                        Text("Master")
                    }
                }

                if (categories.isEmpty()) {
                    Text(
                        text = "Sync Access categories to view category volume & audit variances.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    visibleCategories.forEachIndexed { idx, cat ->
                        if (idx > 0) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
                        }
                        val closingFrac = ((cat.closingUnits / maxCatUnits).toFloat().coerceIn(0f, 1f)) * barProgress
                        val countedFrac = ((cat.countedUnits / maxCatUnits).toFloat().coerceIn(0f, 1f)) * barProgress
                        val hasVariance = cat.shortageSkus > 0 || cat.overageSkus > 0
                        val barColor = when {
                            cat.countedSkus == 0 -> SlateCobalt
                            cat.netVariance < 0.0 && !isZeroQty(cat.netVariance) -> AmberShortage
                            cat.netVariance > 0.0 && !isZeroQty(cat.netVariance) -> CrimsonAlert
                            hasVariance -> AmberShortage
                            else -> EmeraldSync
                        }
                        val badgeBg = when {
                            cat.countedSkus == 0 -> MaterialTheme.colorScheme.surfaceVariant
                            cat.netVariance < 0.0 && !isZeroQty(cat.netVariance) -> AmberShortageSoft
                            cat.netVariance > 0.0 && !isZeroQty(cat.netVariance) -> CrimsonSoft
                            hasVariance -> AmberShortageSoft
                            else -> EmeraldSoft
                        }
                        val badgeFg = when {
                            cat.countedSkus == 0 -> MaterialTheme.colorScheme.onSurfaceVariant
                            else -> barColor
                        }
                        val badgeLabel = when {
                            cat.countedSkus == 0 -> "Pending"
                            isZeroQty(cat.netVariance) && !hasVariance -> "Match (0)"
                            else -> formatSignedQty(cat.netVariance)
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelectCategory(cat.category) }
                                .padding(vertical = if (narrow) 4.dp else 5.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = cat.category,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val subMeta = buildString {
                                        append("${cat.skuCount} SKU · Close ${formatQty(cat.closingUnits)}")
                                        if (cat.countedSkus > 0) {
                                            append(" · Phys ${formatQty(cat.countedUnits)}")
                                        }
                                        if (cat.shortageSkus > 0) append(" · ${cat.shortageSkus} short")
                                        if (cat.overageSkus > 0) append(" · ${cat.overageSkus} extra")
                                    }
                                    Text(
                                        text = subMeta,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    color = badgeBg,
                                    shape = RoundedCornerShape(999.dp),
                                ) {
                                    Text(
                                        text = badgeLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        color = badgeFg,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                            }

                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(barHeight),
                            ) {
                                val hPx = size.height
                                val radius = CornerRadius(hPx / 2f, hPx / 2f)
                                drawRoundRect(
                                    color = trackBg,
                                    size = size,
                                    cornerRadius = radius,
                                )
                                // Closing volume background marker
                                if (cat.closingUnits > 0.0) {
                                    drawRoundRect(
                                        color = SlateCobalt.copy(alpha = 0.25f),
                                        size = Size((size.width * closingFrac).coerceAtLeast(4.dp.toPx()), hPx),
                                        cornerRadius = radius,
                                    )
                                }
                                // Physical count or closing fill
                                val mainFrac = if (cat.countedSkus > 0) countedFrac else closingFrac
                                val showMain = (if (cat.countedSkus > 0) cat.countedUnits else cat.closingUnits) > 0.0
                                if (showMain) {
                                    drawRoundRect(
                                        color = barColor,
                                        size = Size((size.width * mainFrac).coerceAtLeast(4.dp.toPx()), hPx),
                                        cornerRadius = radius,
                                    )
                                }
                                // Closing reference tick if counted
                                if (cat.countedSkus > 0 && cat.closingUnits > 0.0) {
                                    val tickX = (size.width * closingFrac).coerceIn(2.dp.toPx(), size.width - 2.dp.toPx())
                                    drawLine(
                                        color = SlateCobalt,
                                        start = Offset(tickX, 0f),
                                        end = Offset(tickX, hPx),
                                        strokeWidth = 2.dp.toPx(),
                                    )
                                }
                            }
                        }
                    }

                    if (categories.size > 5) {
                        TextButton(
                            onClick = { showAllCategories = !showAllCategories },
                            modifier = Modifier.align(Alignment.End),
                        ) {
                            Text(
                                if (showAllCategories) "Show Top 5" else "Show All ${categories.size} Categories",
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BatchExpiryHealthCard(
    validCount: Int,
    expiringSoonCount: Int,
    expiredCount: Int,
    noExpiryCount: Int,
    urgentBatches: List<StockBatch>,
    onOpenBatchesWithFilter: (BatchFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDisplayDensity.current
    val isCompact = density == DisplayDensity.COMPACT
    val totalLots = validCount + expiringSoonCount + expiredCount + noExpiryCount
    val segments = remember(validCount, expiringSoonCount, expiredCount, noExpiryCount) {
        listOf(
            QuadBatchSegment(BatchFilter.VALID, "Valid", validCount, EmeraldSync, EmeraldSoft),
            QuadBatchSegment(BatchFilter.EXPIRING_SOON, "≤30d", expiringSoonCount, AmberShortage, AmberShortageSoft),
            QuadBatchSegment(BatchFilter.EXPIRED, "Expired", expiredCount, CrimsonAlert, CrimsonSoft),
            QuadBatchSegment(BatchFilter.NO_EXPIRY, "No Expiry", noExpiryCount, NoExpiryBlue, NoExpiryBlueSoft),
        )
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.24f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        BoxWithConstraints {
            val narrow = maxWidth < 360.dp || isCompact
            val pad = if (narrow) 12.dp else 16.dp
            val barH = if (narrow) 11.dp else 14.dp
            val emptyTrack = MaterialTheme.colorScheme.surfaceVariant

            Column(
                modifier = Modifier.padding(pad),
                verticalArrangement = Arrangement.spacedBy(if (narrow) 8.dp else 10.dp),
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
                        Icon(
                            imageVector = Icons.Rounded.Science,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp),
                        )
                        Column {
                            Text(
                                text = "BATCH EXPIRY HEALTH TIMELINE",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (totalLots == 0) {
                                    "No lots recorded yet"
                                } else {
                                    "$totalLots total lot(s) · Tap any status to filter"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    TextButton(onClick = { onOpenBatchesWithFilter(BatchFilter.ALL) }) {
                        Text("Ledger")
                    }
                }

                // Tappable Segmented Timeline Bar
                val activeSegments = remember(segments) { segments.filter { it.count > 0 } }
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(barH)
                        .clip(RoundedCornerShape(999.dp))
                        .pointerInput(activeSegments, totalLots) {
                            detectTapGestures { offset ->
                                if (totalLots <= 0 || size.width <= 0) {
                                    onOpenBatchesWithFilter(BatchFilter.ALL)
                                    return@detectTapGestures
                                }
                                val tapFraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                var cumulative = 0f
                                var matchedFilter = BatchFilter.ALL
                                for (seg in activeSegments) {
                                    cumulative += seg.count.toFloat() / totalLots.toFloat()
                                    if (tapFraction <= cumulative) {
                                        matchedFilter = seg.filter
                                        break
                                    }
                                }
                                onOpenBatchesWithFilter(matchedFilter)
                            }
                        }
                        .testTag("dashboard_batch_timeline_bar"),
                ) {
                    val hPx = size.height
                    val radius = CornerRadius(hPx / 2f, hPx / 2f)
                    drawRoundRect(
                        color = emptyTrack,
                        size = size,
                        cornerRadius = radius,
                    )
                    if (totalLots > 0 && activeSegments.isNotEmpty()) {
                        val gapPx = if (activeSegments.size > 1) 3.dp.toPx() else 0f
                        val usableWidth = (size.width - gapPx * (activeSegments.size - 1)).coerceAtLeast(1f)
                        var currentX = 0f
                        activeSegments.forEachIndexed { i, seg ->
                            val segWidth = (seg.count.toFloat() / totalLots.toFloat()) * usableWidth
                            if (segWidth > 0f) {
                                val r = if (i == 0 || i == activeSegments.lastIndex) {
                                    CornerRadius(hPx / 3f, hPx / 3f)
                                } else {
                                    CornerRadius(2.dp.toPx(), 2.dp.toPx())
                                }
                                drawRoundRect(
                                    color = seg.color,
                                    topLeft = Offset(currentX, 0f),
                                    size = Size(segWidth, hPx),
                                    cornerRadius = r,
                                )
                                currentX += segWidth + gapPx
                            }
                        }
                    }
                }

                // Tappable Legend Pills (2x2 on narrow phones, single row on wider screens)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    maxItemsInEachRow = if (narrow) 2 else 4,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    segments.forEach { seg ->
                        Surface(
                            onClick = { onOpenBatchesWithFilter(seg.filter) },
                            color = seg.softBg,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("batch_timeline_pill_${seg.filter.name.lowercase()}"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(
                                    horizontal = if (narrow) 8.dp else 9.dp,
                                    vertical = if (narrow) 6.dp else 7.dp,
                                ),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.weight(1f, fill = false),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(seg.color),
                                    )
                                    Text(
                                        text = seg.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = seg.color,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = seg.count.toString(),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    color = seg.color,
                                )
                            }
                        }
                    }
                }

                if (urgentBatches.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
                    urgentBatches.forEach { batch ->
                        val isExpired = batch.expiryStatus == BatchExpiryStatus.EXPIRED
                        val urgentFilter = if (isExpired) BatchFilter.EXPIRED else BatchFilter.EXPIRING_SOON
                        Surface(
                            onClick = { onOpenBatchesWithFilter(urgentFilter) },
                            color = if (isExpired) CrimsonSoft.copy(alpha = 0.65f) else AmberShortageSoft.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${batch.itemName} · Lot ${batch.batchNumber}",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val dateHint = buildString {
                                        append("Exp: ${batch.expiryDate}")
                                        if (batch.warehouseName.isNotBlank()) append(" · ${batch.warehouseName}")
                                        batch.daysUntilExpiry?.let { d ->
                                            append(if (d < 0) " · ${-d}d overdue" else " · in ${d}d")
                                        }
                                    }
                                    Text(
                                        text = dateHint,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${formatQty(batch.quantity)} ${batch.uom}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isExpired) CrimsonAlert else AmberShortage,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class QuadBatchSegment(
    val filter: BatchFilter,
    val label: String,
    val count: Int,
    val color: Color,
    val softBg: Color,
)

/**
 * Compact per-item Canvas bar comparing ERP Closing Balance, Physical Count, and Safety Stock threshold.
 */
@Composable
fun MiniReconciliationBar(
    item: InventoryItem,
    modifier: Modifier = Modifier,
) {
    val density = LocalDisplayDensity.current
    val isCompact = density == DisplayDensity.COMPACT
    val fractions = remember(item.inStockQty, item.physicalCountQty, item.safetyStockQty) {
        DashboardAnalyticsUtils.computeMiniReconciliationFractions(
            closingQty = item.inStockQty,
            physicalQty = item.physicalCountQty,
            safetyQty = item.safetyStockQty,
        )
    }

    val barColor = when (item.varianceStatus) {
        CountVarianceStatus.MATCH -> EmeraldSync
        CountVarianceStatus.SHORTAGE -> AmberShortage
        CountVarianceStatus.OVERAGE -> CrimsonAlert
        CountVarianceStatus.UNCOUNTED -> SlateCobalt.copy(alpha = 0.55f)
    }
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val closingGhostColor = SlateCobalt.copy(alpha = 0.24f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("mini_reconciliation_bar_${item.id}"),
        verticalArrangement = Arrangement.spacedBy(if (isCompact) 3.dp else 4.dp),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isCompact) 6.dp else 8.dp),
        ) {
            val hPx = size.height
            val radius = CornerRadius(hPx / 2f, hPx / 2f)

            // Base track
            drawRoundRect(
                color = trackColor,
                size = size,
                cornerRadius = radius,
            )

            // ERP Closing ghost bar
            if (item.inStockQty > 0.0) {
                drawRoundRect(
                    color = closingGhostColor,
                    size = Size((size.width * fractions.closingFraction).coerceAtLeast(4.dp.toPx()), hPx),
                    cornerRadius = radius,
                )
            }

            // Physical count (or Closing if uncounted) foreground bar
            val fillFrac = fractions.physicalFraction ?: fractions.closingFraction
            val hasFill = if (item.isCounted) (item.physicalCountQty ?: 0.0) > 0.0 else item.inStockQty > 0.0
            if (hasFill) {
                drawRoundRect(
                    color = barColor,
                    size = Size((size.width * fillFrac).coerceAtLeast(4.dp.toPx()), hPx),
                    cornerRadius = radius,
                )
            }

            // Safety threshold tick mark
            if (item.safetyStockQty > 0.0) {
                val safetyX = (size.width * fractions.safetyFraction).coerceIn(2.dp.toPx(), size.width - 2.dp.toPx())
                drawLine(
                    color = SignalOrange,
                    start = Offset(safetyX, 0f),
                    end = Offset(safetyX, hPx),
                    strokeWidth = 2.dp.toPx(),
                )
            }

            // ERP Closing vertical tick marker when counted
            if (item.isCounted && item.inStockQty > 0.0) {
                val closeX = (size.width * fractions.closingFraction).coerceIn(2.dp.toPx(), size.width - 2.dp.toPx())
                drawLine(
                    color = SlateCobalt,
                    start = Offset(closeX, 0f),
                    end = Offset(closeX, hPx),
                    strokeWidth = 2.dp.toPx(),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val statusSummary = if (item.isCounted) {
                val pct = if (item.inStockQty > 0.0) {
                    (((item.physicalCountQty ?: 0.0) * 100.0) / item.inStockQty).roundToInt()
                } else {
                    100
                }
                "Physical ${pct}% of Closing"
            } else {
                "Closing ${formatQty(item.inStockQty)} ${item.uom} · Awaiting count"
            }
            Text(
                text = statusSummary,
                style = MaterialTheme.typography.labelSmall,
                color = if (item.isCounted) barColor else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (item.safetyStockQty > 0.0) {
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Safety ${formatQty(item.safetyStockQty)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (item.isLowStock || item.isOutOfStock) SignalOrange else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (item.isLowStock || item.isOutOfStock) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Proportional multi-segment Canvas distribution bar used inside ItemDetailScreen
 * to visualize how stock is split across Warehouses or Locations.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ItemDistributionVisualBar(
    title: String,
    entries: List<Pair<String, Double>>,
    uom: String,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    val density = LocalDisplayDensity.current
    val isCompact = density == DisplayDensity.COMPACT
    val segments: List<DistributionSegment> = remember(entries) {
        DashboardAnalyticsUtils.computeDistributionSegments(entries)
    }
    if (segments.isEmpty()) return

    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val total = remember(segments) { segments.sumOf { it.quantity }.coerceAtLeast(1.0) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(if (isCompact) 6.dp else 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Total ${formatQty(total)} $uom",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isCompact) 10.dp else 13.dp)
                .clip(RoundedCornerShape(999.dp)),
        ) {
            val hPx = size.height
            drawRoundRect(
                color = trackColor,
                size = size,
                cornerRadius = CornerRadius(hPx / 2f, hPx / 2f),
            )
            val gapPx = if (segments.size > 1) 2.5.dp.toPx() else 0f
            val usableWidth = (size.width - gapPx * (segments.size - 1)).coerceAtLeast(1f)
            var currentX = 0f
            segments.forEachIndexed { idx, seg ->
                val segColor = ChartPalette[idx % ChartPalette.size]
                val segW = (seg.quantity / total).toFloat() * usableWidth
                if (segW > 0f) {
                    drawRoundRect(
                        color = segColor,
                        topLeft = Offset(currentX, 0f),
                        size = Size(segW, hPx),
                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                    )
                    currentX += segW + gapPx
                }
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            segments.forEachIndexed { idx, seg ->
                val segColor = ChartPalette[idx % ChartPalette.size]
                Surface(
                    color = segColor.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(segColor),
                        )
                        Text(
                            text = "${seg.label}: ${formatQty(seg.quantity)} (${seg.percentage}%)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChartLegendDot(
    color: Color,
    label: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}
