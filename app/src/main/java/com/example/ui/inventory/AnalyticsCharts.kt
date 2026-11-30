package com.example.ui.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Warehouse
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.BatchExpiryStatus
import com.example.data.model.CountVarianceStatus
import com.example.data.model.InventoryItem
import com.example.data.model.StockBatch
import com.example.ui.theme.AmberShortage
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.DisplayDensity
import com.example.ui.theme.EmeraldSync
import com.example.ui.theme.LocalDisplayDensity
import com.example.ui.theme.LocalErpSemanticColors
import com.example.ui.theme.SignalOrange
import com.example.ui.theme.SlateCobalt
import com.example.ui.theme.tabularMono
import com.example.util.DailyAuditTrendPoint
import com.example.util.DashboardAnalyticsUtils
import com.example.util.DashboardCategorySummary
import com.example.util.DistributionSegment
import com.example.util.QuantityAndSortUtils.formatDisplayQty
import com.example.util.QuantityAndSortUtils.formatSignedDisplayQty
import com.example.util.QuantityAndSortUtils.isZeroQty
import com.example.util.VarianceTornadoEntry
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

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
    modifier: Modifier = Modifier,
) {
    val density = LocalDisplayDensity.current
    val isCompact = density == DisplayDensity.COMPACT
    val semantic = LocalErpSemanticColors.current
    val pctAudited = if (model.totalSkus > 0) {
        ((model.countedSkus * 100f) / model.totalSkus.toFloat()).roundToInt().coerceIn(0, 100)
    } else {
        0
    }
    val sweepProgress = 1f

    val netColor = when {
        model.countedSkus == 0 -> semantic.pendingFg
        isZeroQty(model.netCountVariance) -> semantic.matchFg
        model.netCountVariance < 0.0 -> semantic.shortFg
        else -> semantic.overageFg
    }

    val pendingColor = MaterialTheme.colorScheme.outline
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
            .fillMaxWidth()
            .testTag("dashboard_physical_count_card"),
    ) {
        BoxWithConstraints {
            val narrowPhone = maxWidth < 360.dp || isCompact
            val ringSize = if (narrowPhone) 98.dp else 120.dp
            val strokeDp = if (narrowPhone) 13.dp else 16.dp

            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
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
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontSize = if (narrowPhone) 13.5.sp else 15.sp,
                            ),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val hideNetVariance = model.blindCountMode && model.uncountedSkus > 0
                    Surface(
                        color = when {
                            hideNetVariance -> semantic.infoBg
                            model.countedSkus == 0 -> semantic.pendingBg
                            isZeroQty(model.netCountVariance) -> semantic.matchBg
                            model.netCountVariance < 0.0 -> semantic.shortBg
                            else -> semantic.overageBg
                        },
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = when {
                                hideNetVariance -> "Blind Mode"
                                model.countedSkus == 0 -> "Uncounted"
                                else -> "Net ${formatSignedDisplayQty(model.netCountVariance)}"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp).tabularMono(),
                            fontWeight = FontWeight.Bold,
                            color = if (hideNetVariance) semantic.infoFg else netColor,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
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
                                    model.matchedSkus to semantic.matchFg,
                                    model.shortageSkus to semantic.shortFg,
                                    model.overageSkus to semantic.overageFg,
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
                                style = (if (narrowPhone) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge).tabularMono(),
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
                            bg = semantic.matchBg,
                            fg = semantic.matchFg,
                            compact = narrowPhone,
                            onClick = { onOpenStockCount(QuickCountStatusFilter.MATCHED) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("donut_legend_match"),
                        )
                        DonutLegendPill(
                            label = "Short (-)",
                            count = model.shortageSkus,
                            bg = semantic.shortBg,
                            fg = semantic.shortFg,
                            compact = narrowPhone,
                            onClick = { onOpenStockCount(QuickCountStatusFilter.SHORT) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("donut_legend_short"),
                        )
                        DonutLegendPill(
                            label = "Extra (+)",
                            count = model.overageSkus,
                            bg = semantic.overageBg,
                            fg = semantic.overageFg,
                            compact = narrowPhone,
                            onClick = { onOpenStockCount(QuickCountStatusFilter.EXTRA) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("donut_legend_extra"),
                        )
                        DonutLegendPill(
                            label = "Pending",
                            count = model.uncountedSkus,
                            bg = semantic.pendingBg,
                            fg = semantic.pendingFg,
                            compact = narrowPhone,
                            onClick = { onOpenStockCount(QuickCountStatusFilter.PENDING) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("donut_legend_pending"),
                        )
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
        shape = RoundedCornerShape(8.dp),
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
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = fg,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = if (compact) 13.sp else 15.sp,
                ).tabularMono(),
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
    val semantic = LocalErpSemanticColors.current
    val textMeasurer = rememberTextMeasurer()

    val maxScale = remember(warehouses) {
        warehouses.maxOfOrNull { maxOf(it.closingUnits, it.countedUnits) }?.coerceAtLeast(1.0) ?: 1.0
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
            .fillMaxWidth()
            .testTag("dashboard_warehouses_card"),
    ) {
        BoxWithConstraints {
            val narrow = maxWidth < 360.dp || isCompact
            val trackBg = MaterialTheme.colorScheme.surfaceContainerHigh
            val axisColor = MaterialTheme.colorScheme.outline
            val labelTextColor = MaterialTheme.colorScheme.onSurfaceVariant

            Column(
                modifier = Modifier
                    .padding(10.dp)
                    .testTag("dashboard_warehouse_chart"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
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
                                text = "WAREHOUSE STOCK COMPARISON",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "Grouped ERP Closing vs Physical Count columns",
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
                    ChartLegendDot(color = semantic.infoFg, label = "ERP Closing")
                    ChartLegendDot(color = semantic.matchFg, label = "Matched")
                    ChartLegendDot(color = semantic.shortFg, label = "Short")
                    ChartLegendDot(color = semantic.overageFg, label = "Extra")
                }

                if (warehouses.isEmpty()) {
                    Text(
                        text = "Add warehouses or sync Access items to compare ERP Closing vs Physical Count across depots.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    val valueLabelStyle = remember(labelTextColor) {
                        TextStyle(
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        )
                    }
                    val groupWidth = if (narrow) 76.dp else 90.dp
                    val colBarHeight = if (narrow) 118.dp else 134.dp
                    val scrollState = rememberScrollState()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(scrollState),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        warehouses.forEach { wh ->
                            val diff = wh.countedUnits - wh.closingUnits
                            val physicalBarColor = when {
                                wh.countedUnits <= 0.0 -> MaterialTheme.colorScheme.outline
                                isZeroQty(diff) -> semantic.matchFg
                                diff < 0.0 -> semantic.shortFg
                                else -> semantic.overageFg
                            }
                            val closingFrac = (wh.closingUnits / maxScale).toFloat().coerceIn(0f, 1f)
                            val physicalFrac = (wh.countedUnits / maxScale).toFloat().coerceIn(0f, 1f)
                            val closeLabel = formatCompactChartQty(wh.closingUnits)
                            val physLabel = formatCompactChartQty(wh.countedUnits)

                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(groupWidth)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSelectWarehouse(wh.warehouseId) }
                                    .padding(vertical = 4.dp, horizontal = 3.dp),
                            ) {
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(colBarHeight),
                                ) {
                                    val topLabelReserve = 16.dp.toPx()
                                    val chartBottom = size.height - 2.dp.toPx()
                                    val usableH = (chartBottom - topLabelReserve).coerceAtLeast(24.dp.toPx())

                                    // Gridlines at 50% and 100% + baseline
                                    val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
                                    drawLine(
                                        color = axisColor.copy(alpha = 0.45f),
                                        start = Offset(0f, topLabelReserve),
                                        end = Offset(size.width, topLabelReserve),
                                        strokeWidth = 0.75.dp.toPx(),
                                        pathEffect = dash,
                                    )
                                    drawLine(
                                        color = axisColor.copy(alpha = 0.45f),
                                        start = Offset(0f, topLabelReserve + usableH * 0.5f),
                                        end = Offset(size.width, topLabelReserve + usableH * 0.5f),
                                        strokeWidth = 0.75.dp.toPx(),
                                        pathEffect = dash,
                                    )
                                    drawLine(
                                        color = axisColor,
                                        start = Offset(0f, chartBottom),
                                        end = Offset(size.width, chartBottom),
                                        strokeWidth = 1.dp.toPx(),
                                    )

                                    val barGap = 4.dp.toPx()
                                    val barW = ((size.width - barGap - 10.dp.toPx()) / 2f).coerceIn(10.dp.toPx(), 24.dp.toPx())
                                    val startX = (size.width - (barW * 2f + barGap)) / 2f
                                    val corner = CornerRadius(4.dp.toPx(), 4.dp.toPx())

                                    // Left column: ERP Closing
                                    val closeH = if (wh.closingUnits > 0.0) (usableH * closingFrac).coerceAtLeast(4.dp.toPx()) else 2.dp.toPx()
                                    val closeTop = chartBottom - closeH
                                    drawRoundRect(
                                        color = trackBg.copy(alpha = 0.5f),
                                        topLeft = Offset(startX, topLabelReserve),
                                        size = Size(barW, usableH),
                                        cornerRadius = corner,
                                    )
                                    drawRoundRect(
                                        color = semantic.infoFg,
                                        topLeft = Offset(startX, closeTop),
                                        size = Size(barW, closeH),
                                        cornerRadius = corner,
                                    )
                                    val closeLayout = textMeasurer.measure(
                                        text = closeLabel,
                                        style = valueLabelStyle.copy(color = semantic.infoFg),
                                    )
                                    drawText(
                                        textLayoutResult = closeLayout,
                                        topLeft = Offset(
                                            (startX + (barW - closeLayout.size.width) / 2f).coerceIn(0f, (size.width - closeLayout.size.width).coerceAtLeast(0f)),
                                            (closeTop - closeLayout.size.height - 2.dp.toPx()).coerceAtLeast(0f),
                                        ),
                                    )

                                    // Right column: Physical Count
                                    val physX = startX + barW + barGap
                                    val physH = if (wh.countedUnits > 0.0) (usableH * physicalFrac).coerceAtLeast(4.dp.toPx()) else 2.dp.toPx()
                                    val physTop = chartBottom - physH
                                    drawRoundRect(
                                        color = trackBg.copy(alpha = 0.5f),
                                        topLeft = Offset(physX, topLabelReserve),
                                        size = Size(barW, usableH),
                                        cornerRadius = corner,
                                    )
                                    drawRoundRect(
                                        color = physicalBarColor,
                                        topLeft = Offset(physX, physTop),
                                        size = Size(barW, physH),
                                        cornerRadius = corner,
                                    )
                                    val physLayout = textMeasurer.measure(
                                        text = physLabel,
                                        style = valueLabelStyle.copy(color = if (wh.countedUnits > 0.0) physicalBarColor else labelTextColor),
                                    )
                                    drawText(
                                        textLayoutResult = physLayout,
                                        topLeft = Offset(
                                            (physX + (barW - physLayout.size.width) / 2f).coerceIn(0f, (size.width - physLayout.size.width).coerceAtLeast(0f)),
                                            (physTop - physLayout.size.height - 2.dp.toPx()).coerceAtLeast(0f),
                                        ),
                                    )
                                }

                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = wh.warehouseName,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${wh.skuCount} SKU",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DailyAuditTrendChartCard(
    trendPoints: List<DailyAuditTrendPoint>,
    onOpenCountHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isCompact = LocalDisplayDensity.current == DisplayDensity.COMPACT
    val semantic = LocalErpSemanticColors.current
    val textMeasurer = rememberTextMeasurer()

    val totalWindowAudits = remember(trendPoints) { trendPoints.sumOf { it.auditCount } }
    val activeDaysCount = remember(trendPoints) { trendPoints.count { it.auditCount > 0 } }
    val peakPoint = remember(trendPoints) { trendPoints.maxByOrNull { it.auditCount } }
    var selectedIdx by remember(trendPoints) {
        val lastActive = trendPoints.indexOfLast { it.auditCount > 0 }
        mutableIntStateOf(if (lastActive >= 0) lastActive else (trendPoints.lastIndex.coerceAtLeast(0)))
    }
    val selectedPoint = trendPoints.getOrNull(selectedIdx)

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
            .fillMaxWidth()
            .testTag("dashboard_trend_chart_card"),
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ShowChart,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Column {
                        Text(
                            text = "14-DAY AUDIT ACTIVITY TREND",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (totalWindowAudits > 0) {
                                "$totalWindowAudits audit(s) across $activeDaysCount active day(s) · Peak ${peakPoint?.auditCount ?: 0}"
                            } else {
                                "Daily stock counts & match rate over 14 days"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                TextButton(onClick = onOpenCountHistory) {
                    Text("History")
                }
            }

            if (totalWindowAudits == 0) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "No stock count audits logged in the last 14 days yet. Save counts in Physical Stock Count to visualize daily progress & match accuracy trends.",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            } else {
                // Selected day pill strip
                if (selectedPoint != null) {
                    Surface(
                        color = semantic.infoBg,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${selectedPoint.shortLabel} · ${selectedPoint.auditCount} audit(s)",
                                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp).tabularMono(),
                                fontWeight = FontWeight.Bold,
                                color = semantic.infoFg,
                            )
                            Text(
                                text = if (selectedPoint.auditCount > 0) {
                                    "${selectedPoint.matchedCount} matched · ${selectedPoint.accuracyPercent.roundToInt()}% accuracy"
                                } else {
                                    "No counts recorded"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp).tabularMono(),
                                color = semantic.infoFg,
                            )
                        }
                    }
                }

                val lineColor = SlateCobalt
                val matchDotColor = EmeraldSync
                val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                val axisTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                val pointSurface = MaterialTheme.colorScheme.surface
                val tickStyle = remember(axisTextColor) {
                    TextStyle(
                        fontSize = 9.sp,
                        color = axisTextColor,
                        fontFeatureSettings = "tnum",
                    )
                }
                val maxY = remember(trendPoints) {
                    (trendPoints.maxOfOrNull { it.auditCount } ?: 1).coerceAtLeast(1)
                }

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (isCompact) 128.dp else 144.dp)
                        .pointerInput(trendPoints) {
                            detectTapGestures { offset ->
                                if (trendPoints.isEmpty()) return@detectTapGestures
                                val leftPad = 24.dp.toPx()
                                val rightPad = 10.dp.toPx()
                                val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                                val relX = ((offset.x - leftPad) / plotW).coerceIn(0f, 1f)
                                val idx = (relX * (trendPoints.size - 1)).roundToInt()
                                    .coerceIn(0, trendPoints.lastIndex)
                                selectedIdx = idx
                            }
                        }
                        .testTag("dashboard_trend_canvas"),
                ) {
                    val leftPad = 24.dp.toPx()
                    val rightPad = 10.dp.toPx()
                    val topPad = 10.dp.toPx()
                    val bottomPad = 20.dp.toPx()
                    val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                    val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)
                    val baseLineY = topPad + plotH

                    // Horizontal dashed gridlines & Y ticks (0, mid, max)
                    val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
                    listOf(0f, 0.5f, 1f).forEach { level ->
                        val y = baseLineY - plotH * level
                        drawLine(
                            color = gridColor,
                            start = Offset(leftPad, y),
                            end = Offset(leftPad + plotW, y),
                            strokeWidth = if (level == 0f) 1.dp.toPx() else 0.75.dp.toPx(),
                            pathEffect = if (level == 0f) null else dash,
                        )
                        val tickVal = (maxY * level).roundToInt()
                        val tickLayout = textMeasurer.measure(tickVal.toString(), style = tickStyle)
                        drawText(
                            textLayoutResult = tickLayout,
                            topLeft = Offset(
                                (leftPad - tickLayout.size.width - 4.dp.toPx()).coerceAtLeast(0f),
                                (y - tickLayout.size.height / 2f).coerceIn(0f, size.height - tickLayout.size.height),
                            ),
                        )
                    }

                    // Compute coordinate points
                    val count = trendPoints.size
                    val coords = trendPoints.mapIndexed { idx, pt ->
                        val x = if (count <= 1) leftPad + plotW / 2f
                        else leftPad + (idx.toFloat() / (count - 1).toFloat()) * plotW
                        val y = baseLineY - (pt.auditCount.toFloat() / maxY.toFloat()) * plotH
                        Offset(x, y)
                    }

                    if (coords.isNotEmpty()) {
                        val linePath = Path().apply {
                            moveTo(coords.first().x, coords.first().y)
                            for (i in 0 until coords.lastIndex) {
                                val p0 = coords[i]
                                val p1 = coords[i + 1]
                                val midX = (p0.x + p1.x) / 2f
                                cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                            }
                        }

                        val fillPath = Path().apply {
                            addPath(linePath)
                            lineTo(coords.last().x, baseLineY)
                            lineTo(coords.first().x, baseLineY)
                            close()
                        }

                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    lineColor.copy(alpha = 0.28f),
                                    lineColor.copy(alpha = 0.02f),
                                ),
                                startY = topPad,
                                endY = baseLineY,
                            ),
                        )

                        drawPath(
                            path = linePath,
                            color = lineColor,
                            style = Stroke(
                                width = 2.4.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )

                        // Data dots
                        coords.forEachIndexed { idx, ptOffset ->
                            val pt = trendPoints[idx]
                            val isSelected = idx == selectedIdx
                            if (pt.auditCount > 0 || isSelected) {
                                val dotColor = when {
                                    pt.auditCount > 0 && pt.varianceCount == 0 -> matchDotColor
                                    else -> lineColor
                                }
                                drawCircle(
                                    color = pointSurface,
                                    radius = if (isSelected) 5.5.dp.toPx() else 3.8.dp.toPx(),
                                    center = ptOffset,
                                )
                                drawCircle(
                                    color = dotColor,
                                    radius = if (isSelected) 4.dp.toPx() else 2.5.dp.toPx(),
                                    center = ptOffset,
                                )
                            }
                        }

                        // X-axis date labels (start, middle, end)
                        val labelIndices = linkedSetOf(0, count / 2, count - 1)
                        labelIndices.forEach { idx ->
                            val label = trendPoints.getOrNull(idx)?.shortLabel ?: return@forEach
                            val layout = textMeasurer.measure(label, style = tickStyle)
                            val desiredX = coords[idx].x - layout.size.width / 2f
                            drawText(
                                textLayoutResult = layout,
                                topLeft = Offset(
                                    desiredX.coerceIn(leftPad, (size.width - layout.size.width).coerceAtLeast(leftPad)),
                                    baseLineY + 4.dp.toPx(),
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DivergingVarianceTornadoCard(
    entries: List<VarianceTornadoEntry>,
    onInspectItem: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isCompact = LocalDisplayDensity.current == DisplayDensity.COMPACT
    val semantic = LocalErpSemanticColors.current
    val maxAbsVariance = remember(entries) {
        entries.maxOfOrNull { abs(it.variance) }?.coerceAtLeast(1.0) ?: 1.0
    }
    val trackBg = MaterialTheme.colorScheme.surfaceContainerHigh
    val centerAxisColor = MaterialTheme.colorScheme.outline

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
            .fillMaxWidth()
            .testTag("dashboard_variance_tornado_card"),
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.CompareArrows,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Column {
                        Text(
                            text = "TOP SKU VARIANCES (SHORT VS EXTRA)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Diverging bars from 0 baseline · Tap SKU for details",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChartLegendDot(color = semantic.shortFg, label = "Short (-) Left")
                ChartLegendDot(color = SlateCobalt, label = "Extra (+) Right")
            }

            if (entries.isEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "No SKU shortages or overages recorded right now — all counted items match ERP Closing.",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            } else {
                entries.forEachIndexed { idx, entry ->
                    if (idx > 0) {
                        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                    }
                    val isShortage = entry.variance < 0.0
                    val barColor = if (isShortage) semantic.shortFg else SlateCobalt
                    val frac = (abs(entry.variance) / maxAbsVariance).toFloat().coerceIn(0f, 1f)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onInspectItem(entry.itemId) }
                            .padding(vertical = 4.dp, horizontal = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = entry.sku,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp).tabularMono(),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                                Text(
                                    text = entry.itemName,
                                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = formatSignedDisplayQty(entry.variance),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp).tabularMono(),
                                fontWeight = FontWeight.Bold,
                                color = barColor,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }

                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(if (isCompact) 9.dp else 11.dp),
                        ) {
                            val midX = size.width / 2f
                            val hPx = size.height
                            val radius = CornerRadius(hPx / 2f, hPx / 2f)

                            // Background track
                            drawRoundRect(
                                color = trackBg,
                                size = size,
                                cornerRadius = radius,
                            )

                            val halfWidth = midX - 2.dp.toPx()
                            val barW = (halfWidth * frac).coerceAtLeast(4.dp.toPx())
                            if (isShortage) {
                                drawRoundRect(
                                    color = barColor,
                                    topLeft = Offset(midX - barW, 0f),
                                    size = Size(barW, hPx),
                                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                                )
                            } else {
                                drawRoundRect(
                                    color = barColor,
                                    topLeft = Offset(midX, 0f),
                                    size = Size(barW, hPx),
                                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                                )
                            }

                            // Center 0 baseline tick
                            drawLine(
                                color = centerAxisColor,
                                start = Offset(midX, 0f),
                                end = Offset(midX, hPx),
                                strokeWidth = 1.6.dp.toPx(),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatCompactChartQty(value: Double): String {
    val absVal = abs(value)
    return when {
        absVal >= 1_000_000.0 -> String.format(Locale.US, "%.1fM", value / 1_000_000.0)
        absVal >= 10_000.0 -> String.format(Locale.US, "%.1fk", value / 1_000.0)
        absVal >= 1_000.0 -> String.format(Locale.US, "%.0f", value)
        else -> formatDisplayQty(value)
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
    val semantic = LocalErpSemanticColors.current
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
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
            .fillMaxWidth()
            .testTag("dashboard_category_chart"),
    ) {
        BoxWithConstraints {
            val narrow = maxWidth < 360.dp || isCompact
            val barHeight = if (narrow) 8.dp else 10.dp
            val trackBg = MaterialTheme.colorScheme.surfaceContainerHigh

            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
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
                            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                        }
                        val closingFrac = ((cat.closingUnits / maxCatUnits).toFloat().coerceIn(0f, 1f)) * barProgress
                        val countedFrac = ((cat.countedUnits / maxCatUnits).toFloat().coerceIn(0f, 1f)) * barProgress
                        val hasVariance = cat.shortageSkus > 0 || cat.overageSkus > 0
                        val barColor = when {
                            cat.countedSkus == 0 -> semantic.infoFg
                            cat.netVariance < 0.0 && !isZeroQty(cat.netVariance) -> semantic.shortFg
                            cat.netVariance > 0.0 && !isZeroQty(cat.netVariance) -> semantic.overageFg
                            hasVariance -> semantic.shortFg
                            else -> semantic.matchFg
                        }
                        val badgeBg = when {
                            cat.countedSkus == 0 -> semantic.pendingBg
                            cat.netVariance < 0.0 && !isZeroQty(cat.netVariance) -> semantic.shortBg
                            cat.netVariance > 0.0 && !isZeroQty(cat.netVariance) -> semantic.overageBg
                            hasVariance -> semantic.shortBg
                            else -> semantic.matchBg
                        }
                        val badgeFg = when {
                            cat.countedSkus == 0 -> semantic.pendingFg
                            else -> barColor
                        }
                        val badgeLabel = when {
                            cat.countedSkus == 0 -> "Pending"
                            isZeroQty(cat.netVariance) && !hasVariance -> "Match (0)"
                            else -> formatSignedDisplayQty(cat.netVariance)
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
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontSize = 12.sp,
                                            lineHeight = 15.sp,
                                        ),
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val subMeta = buildString {
                                        append("${cat.skuCount} SKU · Close ${formatDisplayQty(cat.closingUnits)}")
                                        if (cat.countedSkus > 0) {
                                            append(" · Phys ${formatDisplayQty(cat.countedUnits)}")
                                        }
                                        if (cat.shortageSkus > 0) append(" · ${cat.shortageSkus} short")
                                        if (cat.overageSkus > 0) append(" · ${cat.overageSkus} extra")
                                    }
                                    Text(
                                        text = subMeta,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 10.sp,
                                            lineHeight = 12.5.sp,
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    color = badgeBg,
                                    shape = RoundedCornerShape(8.dp),
                                ) {
                                    Text(
                                        text = badgeLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp).tabularMono(),
                                        fontWeight = FontWeight.Bold,
                                        color = badgeFg,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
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
                                        color = semantic.infoFg.copy(alpha = 0.25f),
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
                                        color = semantic.infoFg,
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
    val semantic = LocalErpSemanticColors.current
    val totalLots = validCount + expiringSoonCount + expiredCount + noExpiryCount
    val segments = remember(validCount, expiringSoonCount, expiredCount, noExpiryCount, semantic) {
        listOf(
            QuadBatchSegment(BatchFilter.VALID, "Valid", validCount, semantic.matchFg, semantic.matchBg),
            QuadBatchSegment(BatchFilter.EXPIRING_SOON, "≤30d", expiringSoonCount, semantic.shortFg, semantic.shortBg),
            QuadBatchSegment(BatchFilter.EXPIRED, "Expired", expiredCount, semantic.overageFg, semantic.overageBg),
            QuadBatchSegment(BatchFilter.NO_EXPIRY, "No Expiry", noExpiryCount, semantic.infoFg, semantic.infoBg),
        )
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier.fillMaxWidth(),
    ) {
        BoxWithConstraints {
            val narrow = maxWidth < 360.dp || isCompact
            val barH = if (narrow) 11.dp else 14.dp
            val emptyTrack = MaterialTheme.colorScheme.surfaceContainerHigh

            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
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
                            shape = RoundedCornerShape(8.dp),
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
                                    style = MaterialTheme.typography.labelMedium.tabularMono(),
                                    fontWeight = FontWeight.Bold,
                                    color = seg.color,
                                )
                            }
                        }
                    }
                }

                if (urgentBatches.isNotEmpty()) {
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                    urgentBatches.forEach { batch ->
                        val isExpired = batch.expiryStatus == BatchExpiryStatus.EXPIRED
                        val urgentFilter = if (isExpired) BatchFilter.EXPIRED else BatchFilter.EXPIRING_SOON
                        Surface(
                            onClick = { onOpenBatchesWithFilter(urgentFilter) },
                            color = if (isExpired) semantic.overageBg else semantic.shortBg,
                            shape = RoundedCornerShape(10.dp),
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
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontSize = 11.sp,
                                            lineHeight = 13.5.sp,
                                        ),
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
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
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${formatDisplayQty(batch.quantity)} ${batch.uom}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.5.sp).tabularMono(),
                                    fontWeight = FontWeight.Bold,
                                    color = if (isExpired) semantic.overageFg else semantic.shortFg,
                                    maxLines = 1,
                                    softWrap = false,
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
 * Compact per-item Canvas bar comparing ERP Closing Balance and Physical Count.
 */
@Composable
fun MiniReconciliationBar(
    item: InventoryItem,
    modifier: Modifier = Modifier,
) {
    val density = LocalDisplayDensity.current
    val isCompact = density == DisplayDensity.COMPACT
    val semantic = LocalErpSemanticColors.current
    val fractions = remember(item.inStockQty, item.physicalCountQty) {
        DashboardAnalyticsUtils.computeMiniReconciliationFractions(
            closingQty = item.inStockQty,
            physicalQty = item.physicalCountQty,
        )
    }

    val barColor = when (item.varianceStatus) {
        CountVarianceStatus.MATCH -> semantic.matchFg
        CountVarianceStatus.SHORTAGE -> semantic.shortFg
        CountVarianceStatus.OVERAGE -> semantic.overageFg
        CountVarianceStatus.UNCOUNTED -> semantic.infoFg.copy(alpha = 0.65f)
    }
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val closingGhostColor = semantic.infoFg.copy(alpha = 0.24f)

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

            // ERP Closing vertical tick marker when counted
            if (item.isCounted && item.inStockQty > 0.0) {
                val closeX = (size.width * fractions.closingFraction).coerceIn(2.dp.toPx(), size.width - 2.dp.toPx())
                drawLine(
                    color = semantic.infoFg,
                    start = Offset(closeX, 0f),
                    end = Offset(closeX, hPx),
                    strokeWidth = 2.dp.toPx(),
                )
            }
        }

        val statusSummary = if (item.isCounted) {
            val pct = if (item.inStockQty > 0.0) {
                (((item.physicalCountQty ?: 0.0) * 100.0) / item.inStockQty).roundToInt()
            } else {
                100
            }
            "Physical ${pct}% of Closing"
        } else {
            "Closing ${formatDisplayQty(item.inStockQty)} ${item.uom} · Awaiting count"
        }
        Text(
            text = statusSummary,
            style = MaterialTheme.typography.labelSmall,
            color = if (item.isCounted) barColor else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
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
                text = "Total ${formatDisplayQty(total)} $uom",
                style = MaterialTheme.typography.labelSmall.tabularMono(),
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
                            text = "${seg.label}: ${formatDisplayQty(seg.quantity)} (${seg.percentage}%)",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                lineHeight = 12.5.sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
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
