package com.example.ui.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AmberShortage
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.DisplayDensity
import com.example.ui.theme.EmeraldSync
import com.example.ui.theme.ErpSemanticColors
import com.example.ui.theme.LocalDisplayDensity
import com.example.ui.theme.LocalErpSemanticColors
import com.example.ui.theme.tabularMono
import com.example.util.InventoryAccuracySummary
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Lightweight Jetpack Compose Canvas chart card showing Overall Stock Accuracy %,
 * Exact vs. Minor (<= 2%) vs. Major (> 2%) Breakdown Bar, and Per-Warehouse Accuracy bars.
 */
@Composable
fun InventoryAccuracyCard(
    accuracy: InventoryAccuracySummary,
    onSelectWarehouse: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isCompact = LocalDisplayDensity.current == DisplayDensity.COMPACT
    val semantic = LocalErpSemanticColors.current
    val hasCounts = accuracy.totalCountedSkus > 0

    val (accBg, accFg, accLabel) = when {
        !hasCounts -> Triple(
            semantic.pendingBg,
            semantic.pendingFg,
            "NO COUNTS",
        )
        accuracy.overallAccuracyPercent >= 95.0 -> Triple(semantic.matchBg, semantic.matchFg, "TARGET >=95%")
        accuracy.overallAccuracyPercent >= 85.0 -> Triple(semantic.shortBg, semantic.shortFg, "WATCH 85–95%")
        else -> Triple(semantic.overageBg, semantic.overageFg, "BELOW 85%")
    }
    val pctText = if (hasCounts) formatAccuracyPercent(accuracy.overallAccuracyPercent) else "—"
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
            .fillMaxWidth()
            .testTag("dashboard_inventory_accuracy_card"),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Header + Overall Accuracy % Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Verified,
                        contentDescription = null,
                        tint = accFg,
                        modifier = Modifier.size(if (isCompact) 18.dp else 20.dp),
                    )
                    Column {
                        Text(
                            text = "INVENTORY ACCURACY",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                        Text(
                            text = if (hasCounts) {
                                "${accuracy.matchedSkus}/${accuracy.totalCountedSkus} matched SKUs"
                            } else {
                                "Count SKUs to measure stock accuracy"
                            },
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Surface(
                    color = accBg,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(0.75.dp, accFg.copy(alpha = 0.35f)),
                    modifier = Modifier.testTag("dashboard_accuracy_badge"),
                ) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = pctText,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = if (isCompact) 14.sp else 16.sp,
                                lineHeight = 18.sp,
                            ).tabularMono(),
                            fontWeight = FontWeight.Bold,
                            color = accFg,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Text(
                            text = accLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                            fontWeight = FontWeight.Bold,
                            color = accFg,
                            maxLines = 1,
                        )
                    }
                }
            }

            if (!hasCounts) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Once staff submit physical counts, this chart tracks Overall Stock Accuracy %, Exact vs. Minor (<= 2%) vs. Major (> 2%) variances, and Warehouse-level accuracy.",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            } else {
                // Gauge Arc + Breakdown Bar Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(if (isCompact) 10.dp else 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Semi-Circular Speedometer Gauge (180° Gradient Arc + Needle Pointer)
                    val gaugeWidth = if (isCompact) 114.dp else 130.dp
                    val gaugeHeight = if (isCompact) 78.dp else 88.dp
                    val needleColor = MaterialTheme.colorScheme.onSurface
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(gaugeWidth)
                            .testTag("dashboard_accuracy_speedometer"),
                    ) {
                        Box(
                            contentAlignment = Alignment.BottomCenter,
                            modifier = Modifier
                                .width(gaugeWidth)
                                .height(gaugeHeight),
                        ) {
                            val fraction = (accuracy.overallAccuracyPercent / 100.0).toFloat().coerceIn(0f, 1f)
                            val sweep = fraction * 180f
                            Canvas(
                                modifier = Modifier
                                    .width(gaugeWidth)
                                    .height(gaugeHeight),
                            ) {
                                val strokePx = if (isCompact) 9.dp.toPx() else 11.dp.toPx()
                                val sidePad = strokePx / 2f + 4.dp.toPx()
                                val maxRadiusByW = (size.width - sidePad * 2f) / 2f
                                val pivotBottomSpace = 18.dp.toPx()
                                val maxRadiusByH = (size.height - pivotBottomSpace - sidePad).coerceAtLeast(16.dp.toPx())
                                val radius = minOf(maxRadiusByW, maxRadiusByH)
                                val cx = size.width / 2f
                                val cy = size.height - pivotBottomSpace
                                val arcSize = Size(radius * 2f, radius * 2f)
                                val topLeft = Offset(cx - radius, cy - radius)

                                val gaugeGradient = Brush.horizontalGradient(
                                    colorStops = arrayOf(
                                        0.0f to CrimsonAlert,
                                        0.52f to AmberShortage,
                                        0.85f to EmeraldSync,
                                        1.0f to EmeraldSync,
                                    ),
                                    startX = cx - radius,
                                    endX = cx + radius,
                                )

                                // Base track + subtle gradient guide
                                drawArc(
                                    color = trackColor,
                                    startAngle = 180f,
                                    sweepAngle = 180f,
                                    useCenter = false,
                                    topLeft = topLeft,
                                    size = arcSize,
                                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                                )
                                drawArc(
                                    brush = gaugeGradient,
                                    startAngle = 180f,
                                    sweepAngle = 180f,
                                    useCenter = false,
                                    topLeft = topLeft,
                                    size = arcSize,
                                    alpha = 0.22f,
                                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                                )

                                // Tick markers at 0%, 50%, 85%, 95%, 100%
                                listOf(0f, 0.5f, 0.85f, 0.95f, 1.0f).forEach { tickFrac ->
                                    val rad = (180.0 + tickFrac * 180.0) * (PI / 180.0)
                                    val innerR = radius - strokePx * 0.72f
                                    val outerR = radius + strokePx * 0.72f
                                    drawLine(
                                        color = needleColor.copy(alpha = 0.28f),
                                        start = Offset(
                                            cx + (innerR * cos(rad)).toFloat(),
                                            cy + (innerR * sin(rad)).toFloat(),
                                        ),
                                        end = Offset(
                                            cx + (outerR * cos(rad)).toFloat(),
                                            cy + (outerR * sin(rad)).toFloat(),
                                        ),
                                        strokeWidth = 1.25.dp.toPx(),
                                    )
                                }

                                // Active gradient sweep
                                if (sweep > 0.5f) {
                                    drawArc(
                                        brush = gaugeGradient,
                                        startAngle = 180f,
                                        sweepAngle = sweep,
                                        useCenter = false,
                                        topLeft = topLeft,
                                        size = arcSize,
                                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                                    )
                                }

                                // Speedometer needle pointer
                                val needleRad = (180.0 + sweep) * (PI / 180.0)
                                val needleLen = (radius - strokePx * 0.45f).coerceAtLeast(10.dp.toPx())
                                val tipX = cx + (needleLen * cos(needleRad)).toFloat()
                                val tipY = cy + (needleLen * sin(needleRad)).toFloat()
                                drawLine(
                                    color = needleColor,
                                    start = Offset(cx, cy),
                                    end = Offset(tipX, tipY),
                                    strokeWidth = 2.4.dp.toPx(),
                                    cap = StrokeCap.Round,
                                )
                                drawCircle(
                                    color = needleColor,
                                    radius = 4.2.dp.toPx(),
                                    center = Offset(cx, cy),
                                )
                                drawCircle(
                                    color = accFg,
                                    radius = 2.2.dp.toPx(),
                                    center = Offset(cx, cy),
                                )
                            }

                            Text(
                                text = pctText,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontSize = if (isCompact) 12.5.sp else 14.sp,
                                    lineHeight = 14.sp,
                                ).tabularMono(),
                                fontWeight = FontWeight.ExtraBold,
                                color = accFg,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(bottom = 1.dp),
                            )
                        }
                        Text(
                            text = "MATCH ACCURACY",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }

                    // Breakdown Segmented Bar + Tolerance Buckets
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "VARIANCE TOLERANCE BREAKDOWN",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(if (isCompact) 10.dp else 12.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .testTag("dashboard_accuracy_breakdown_bar"),
                        ) {
                            val totalPx = size.width
                            val hPx = size.height
                            drawRect(color = trackColor, size = size)

                            val exactW = totalPx * accuracy.exactFraction
                            val minorW = totalPx * accuracy.minorFraction
                            val majorW = (totalPx - exactW - minorW).coerceAtLeast(0f)

                            var curX = 0f
                            if (accuracy.matchedSkus > 0 && exactW > 0f) {
                                drawRect(
                                    color = semantic.matchFg,
                                    topLeft = Offset(curX, 0f),
                                    size = Size(exactW, hPx),
                                )
                                curX += exactW
                            }
                            if (accuracy.minorVarianceSkus > 0 && minorW > 0f) {
                                drawRect(
                                    color = semantic.shortFg,
                                    topLeft = Offset(curX, 0f),
                                    size = Size(minorW, hPx),
                                )
                                curX += minorW
                            }
                            if (accuracy.majorVarianceSkus > 0 && majorW > 0f) {
                                drawRect(
                                    color = semantic.overageFg,
                                    topLeft = Offset(curX, 0f),
                                    size = Size(majorW, hPx),
                                )
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            AccuracyBucketRow(
                                label = "Exact Match (0)",
                                count = accuracy.matchedSkus,
                                fraction = accuracy.exactFraction,
                                color = semantic.matchFg,
                            )
                            AccuracyBucketRow(
                                label = "Minor Var. (<= 2%)",
                                count = accuracy.minorVarianceSkus,
                                fraction = accuracy.minorFraction,
                                color = semantic.shortFg,
                            )
                            AccuracyBucketRow(
                                label = "Major Var. (> 2%)",
                                count = accuracy.majorVarianceSkus,
                                fraction = accuracy.majorFraction,
                                color = semantic.overageFg,
                            )
                        }
                    }
                }

                // Accuracy by Warehouse / Depot
                if (accuracy.warehouseAccuracies.isNotEmpty()) {
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                    Text(
                        text = "ACCURACY BY WAREHOUSE / DEPOT",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        accuracy.warehouseAccuracies.forEach { wh ->
                            val whColor = accuracyTierColor(wh.accuracyPercent, semantic)
                            val rowModifier = if (wh.warehouseId.isNotBlank()) {
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onSelectWarehouse(wh.warehouseId) }
                                    .padding(vertical = 2.dp)
                            } else {
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp)
                            }
                            Column(
                                modifier = rowModifier,
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = wh.warehouseName,
                                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "${wh.matchedSkus}/${wh.countedSkus}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp).tabularMono(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = formatAccuracyPercent(wh.accuracyPercent),
                                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp).tabularMono(),
                                        fontWeight = FontWeight.Bold,
                                        color = whColor,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(if (isCompact) 6.dp else 7.dp),
                                ) {
                                    val radius = CornerRadius(size.height / 2f, size.height / 2f)
                                    drawRoundRect(
                                        color = trackColor,
                                        size = size,
                                        cornerRadius = radius,
                                    )
                                    val fillFrac = (wh.accuracyPercent / 100.0).toFloat().coerceIn(0f, 1f)
                                    if (fillFrac > 0f) {
                                        drawRoundRect(
                                            color = whColor,
                                            size = Size((size.width * fillFrac).coerceAtLeast(4.dp.toPx()), size.height),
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
}

@Composable
private fun AccuracyBucketRow(
    label: String,
    count: Int,
    fraction: Float,
    color: Color,
) {
    val pct = (fraction * 100f).roundToInt().coerceIn(0, 100)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.weight(1f),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(color),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = "$count ($pct%)",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp).tabularMono(),
            fontWeight = FontWeight.Bold,
            color = color,
            maxLines = 1,
            softWrap = false,
        )
    }
}

private fun accuracyTierColor(percent: Double, semantic: ErpSemanticColors): Color = when {
    percent >= 95.0 -> semantic.matchFg
    percent >= 85.0 -> semantic.shortFg
    else -> semantic.overageFg
}

private fun formatAccuracyPercent(percent: Double): String {
    val rounded = (percent * 10.0).roundToInt() / 10.0
    return if (rounded % 1.0 == 0.0) {
        "${rounded.toInt()}%"
    } else {
        String.format(Locale.US, "%.1f%%", rounded)
    }
}
