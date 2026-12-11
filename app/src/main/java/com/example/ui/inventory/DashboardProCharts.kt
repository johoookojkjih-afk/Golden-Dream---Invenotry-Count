package com.example.ui.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PinDrop
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AbcPriorityClass
import com.example.ui.theme.BrandAccent
import com.example.ui.theme.BrandDanger
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.BrandPrimaryLight
import com.example.ui.theme.BrandSuccess
import com.example.ui.theme.BrandWarning
import com.example.ui.theme.DisplayDensity
import com.example.ui.theme.ErpCard
import com.example.ui.theme.ErpTokens
import com.example.ui.theme.LocalDisplayDensity
import com.example.ui.theme.LocalErpSemanticColors
import com.example.ui.theme.tabularMono
import com.example.util.AbcClassAnalytics
import com.example.util.LocationStockSummary
import com.example.util.OperatorAuditSummary
import com.example.util.QuantityAndSortUtils.formatDisplayQty
import com.example.util.QuantityAndSortUtils.formatSignedDisplayQty
import com.example.util.QuantityAndSortUtils.isZeroQty
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Executive Pure-White Audit Overview Banner showing active count session metadata,
 * coverage progress bar, net variance delta, and Good vs. Damaged stock condition split.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardExecutiveHeroCard(
    model: DashboardUiModel,
    onOpenInventory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isCompact = LocalDisplayDensity.current == DisplayDensity.COMPACT
    val semantic = LocalErpSemanticColors.current
    val totalSkus = model.sessionTotalSkus.coerceAtLeast(model.totalSkus)
    val countedSkus = if (model.sessionTotalSkus > 0) model.sessionCountedSkus else model.countedSkus
    val completionPct = if (totalSkus > 0) {
        ((countedSkus * 100.0) / totalSkus.toDouble()).roundToInt().coerceIn(0, 100)
    } else {
        0
    }
    val progressFrac = if (totalSkus > 0) (countedSkus.toFloat() / totalSkus.toFloat()).coerceIn(0f, 1f) else 0f
    val maskVariance = model.blindCountMode && model.uncountedSkus > 0
    val netColor = when {
        maskVariance || model.countedSkus == 0 -> semantic.pendingFg
        isZeroQty(model.netCountVariance) -> semantic.matchFg
        model.netCountVariance < 0.0 -> semantic.shortFg
        else -> semantic.overageFg
    }
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val condition = model.conditionSplit

    ErpCard(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("dashboard_executive_hero_card"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Subtle crisp top primary accent bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                BrandPrimary,
                                BrandAccent,
                                BrandSuccess,
                            )
                        )
                    ),
            )

            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Surface(
                            color = BrandPrimaryLight,
                            shape = ErpTokens.ButtonShape,
                            border = BorderStroke(1.dp, BrandPrimary.copy(alpha = 0.2f)),
                            modifier = Modifier.size(38.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoGraph,
                                    contentDescription = null,
                                    tint = BrandPrimary,
                                    modifier = Modifier.size(ErpTokens.IconInline),
                                )
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "AUDIT COMMAND CENTER",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    letterSpacing = 0.6.sp,
                                ),
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = model.activeSessionTitle.ifBlank { "Continuous Stocktake" },
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontSize = if (isCompact) 13.5.sp else 15.sp,
                                ),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    // Session Status + Blind Mode Pills
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        val statusBg = if (model.isSessionLocked) semantic.kpiDangerBg else semantic.kpiSuccessBg
                        val statusFg = if (model.isSessionLocked) semantic.danger else semantic.success
                        Surface(
                            color = statusBg,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(0.75.dp, statusFg.copy(alpha = 0.35f)),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            ) {
                                Icon(
                                    imageVector = if (model.isSessionLocked) Icons.Rounded.Lock else Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = statusFg,
                                    modifier = Modifier.size(12.dp),
                                )
                                Text(
                                    text = if (model.isSessionLocked) "LOCKED" else "LIVE",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = statusFg,
                                )
                            }
                        }
                        if (model.blindCountMode) {
                            Surface(
                                color = semantic.kpiInfoBg,
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(0.75.dp, semantic.chartSkyDeep.copy(alpha = 0.35f)),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.VisibilityOff,
                                        contentDescription = null,
                                        tint = semantic.chartSkyDeep,
                                        modifier = Modifier.size(11.dp),
                                    )
                                    Text(
                                        text = "BLIND",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                        fontWeight = FontWeight.Bold,
                                        color = semantic.chartSkyDeep,
                                    )
                                }
                            }
                        }
                    }
                }

                // Scope strip (if scoped) + Session Coverage Bar
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (model.activeSessionScopeLabel.isNotBlank()) {
                                "Scope: ${model.activeSessionScopeLabel}"
                            } else {
                                "Full Warehouse Coverage ($countedSkus of $totalSkus SKUs)"
                            },
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "$completionPct%",
                            style = MaterialTheme.typography.labelLarge.tabularMono(),
                            fontWeight = FontWeight.ExtraBold,
                            color = BrandPrimary,
                        )
                    }

                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(9.dp)
                            .clip(RoundedCornerShape(999.dp)),
                    ) {
                        drawRoundRect(
                            color = trackColor,
                            size = size,
                            cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                        )
                        if (progressFrac > 0f) {
                            drawRoundRect(
                                brush = Brush.horizontalGradient(
                                    listOf(BrandPrimary, BrandAccent, BrandSuccess),
                                ),
                                size = Size((size.width * progressFrac).coerceAtLeast(6.dp.toPx()), size.height),
                                cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                            )
                        }
                    }
                }

                // Bottom 3-column mini executive stat strip inside white recessed surface
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    shape = ErpTokens.ButtonShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        HeroMiniStat(
                            label = "NET VARIANCE",
                            value = when {
                                maskVariance -> "Blind"
                                model.countedSkus == 0 -> "—"
                                isZeroQty(model.netCountVariance) -> "0 (Balanced)"
                                else -> formatSignedDisplayQty(model.netCountVariance)
                            },
                            valueColor = netColor,
                            modifier = Modifier.weight(1f),
                        )
                        HeroVerticalDivider()
                        HeroMiniStat(
                            label = "GOOD / USABLE",
                            value = if (condition.countedUnits > 0.0) {
                                "${formatDisplayQty(condition.goodUnits)} (${condition.usablePercent.roundToInt()}%)"
                            } else {
                                "—"
                            },
                            valueColor = BrandSuccess,
                            modifier = Modifier.weight(1f),
                        )
                        HeroVerticalDivider()
                        HeroMiniStat(
                            label = "DAMAGED / HOLD",
                            value = if (condition.countedUnits > 0.0) {
                                formatDisplayQty(condition.damagedUnits)
                            } else {
                                "—"
                            },
                            valueColor = if (condition.damagedUnits > 0.0) BrandDanger else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .weight(0.9f)
                                .clickable(onClick = onOpenInventory),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroMiniStat(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 11.5.sp).tabularMono(),
            color = valueColor,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun HeroVerticalDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(26.dp)
            .background(MaterialTheme.colorScheme.outline),
    )
}

/**
 * Concentric Multi-Ring Radial Activity Gauge for ABC Cycle Count Classes (A / B / C).
 * Distinct visual chart type on a pure white card showing cycle count coverage & match accuracy per priority tier.
 */
@Composable
fun AbcCycleRingsCard(
    abcSummaries: List<AbcClassAnalytics>,
    onSelectAbcClass: (AbcPriorityClass) -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalErpSemanticColors.current
    val isCompact = LocalDisplayDensity.current == DisplayDensity.COMPACT
    val totalSkus = abcSummaries.sumOf { it.skuCount }
    val countedSkus = abcSummaries.sumOf { it.countedSkus }
    val overallPct = if (totalSkus > 0) ((countedSkus * 100.0) / totalSkus.toDouble()).roundToInt() else 0
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val abcRingColors = remember(semantic) {
        mapOf(
            AbcPriorityClass.A to semantic.primary,
            AbcPriorityClass.B to semantic.accent,
            AbcPriorityClass.C to semantic.success,
        )
    }

    ErpCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("dashboard_abc_rings_card"),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Surface(
                        color = BrandPrimaryLight,
                        shape = ErpTokens.ChipShape,
                        border = BorderStroke(1.dp, BrandPrimary.copy(alpha = 0.22f)),
                        modifier = Modifier.size(32.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.VerifiedUser,
                                contentDescription = null,
                                tint = BrandPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "ABC CYCLE COUNT RINGS",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                        Text(
                            text = "Priority tier coverage & exact match rate",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Surface(
                    color = BrandPrimaryLight,
                    shape = ErpTokens.ChipShape,
                    border = BorderStroke(0.75.dp, BrandPrimary.copy(alpha = 0.25f)),
                ) {
                    Text(
                        text = "$overallPct% TOTAL",
                        style = MaterialTheme.typography.labelSmall.tabularMono(),
                        fontWeight = FontWeight.Bold,
                        color = BrandPrimary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            if (totalSkus == 0) {
                EmptyAnalyticsNote(
                    text = "Add inventory SKUs to track Class A (Weekly), Class B (Monthly), and Class C (Quarterly) cycle count rings.",
                )
            } else {
                BoxWithConstraints {
                    val ringSize = if (maxWidth < 340.dp || isCompact) 104.dp else 122.dp
                    val ringStroke = if (maxWidth < 340.dp || isCompact) 9.dp else 11.dp
                    val ringGap = 5.dp

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Concentric 3-Ring Radial Chart
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(ringSize)
                                .testTag("dashboard_abc_concentric_canvas"),
                        ) {
                            Canvas(modifier = Modifier.size(ringSize)) {
                                val strokePx = ringStroke.toPx()
                                val gapPx = ringGap.toPx()
                                val orderedClasses = listOf(
                                    AbcPriorityClass.A,
                                    AbcPriorityClass.B,
                                    AbcPriorityClass.C,
                                )
                                orderedClasses.forEachIndexed { idx, abc ->
                                    val stat = abcSummaries.firstOrNull { it.abcClass == abc }
                                    val fraction = ((stat?.completionPercent ?: 0.0) / 100.0).toFloat().coerceIn(0f, 1f)
                                    val inset = strokePx / 2f + idx * (strokePx + gapPx)
                                    val arcDiameter = (size.minDimension - inset * 2f).coerceAtLeast(12.dp.toPx())
                                    val topLeft = Offset(
                                        x = (size.width - arcDiameter) / 2f,
                                        y = (size.height - arcDiameter) / 2f,
                                    )
                                    val arcSize = Size(arcDiameter, arcDiameter)
                                    val ringColor = abcRingColors[abc] ?: semantic.chartCobaltDeep

                                    drawArc(
                                        color = trackColor,
                                        startAngle = -90f,
                                        sweepAngle = 360f,
                                        useCenter = false,
                                        topLeft = topLeft,
                                        size = arcSize,
                                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                                    )
                                    if (fraction > 0f) {
                                        drawArc(
                                            color = ringColor,
                                            startAngle = -90f,
                                            sweepAngle = (fraction * 360f).coerceAtLeast(8f),
                                            useCenter = false,
                                            topLeft = topLeft,
                                            size = arcSize,
                                            style = Stroke(width = strokePx, cap = StrokeCap.Round),
                                        )
                                    }
                                }
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "$overallPct%",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontSize = if (isCompact) 13.sp else 15.sp,
                                    ).tabularMono(),
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "ABC",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        // Clickable Tier Breakdown Rows
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            abcSummaries.forEach { stat ->
                                val ringColor = abcRingColors[stat.abcClass] ?: semantic.chartCobaltDeep
                                Surface(
                                    onClick = { onSelectAbcClass(stat.abcClass) },
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(22.dp)
                                                    .clip(CircleShape)
                                                    .background(ringColor),
                                            ) {
                                                Text(
                                                    text = stat.abcClass.code,
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = Color.White,
                                                )
                                            }
                                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                                Text(
                                                    text = "${stat.abcClass.cadenceLabel} · ${stat.countedSkus}/${stat.skuCount}",
                                                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp).tabularMono(),
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    text = "Bal ${formatDisplayQty(stat.closingUnits)} · Acc ${if (stat.countedSkus > 0) "${stat.accuracyPercent.roundToInt()}%" else "—"}",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp).tabularMono(),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "${stat.completionPercent.roundToInt()}%",
                                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp).tabularMono(),
                                            fontWeight = FontWeight.ExtraBold,
                                            color = ringColor,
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

/**
 * Horizontal Lollipop Chart displaying top storage bins / racks by stock quantity.
 * Uses stems + glowing circular pins instead of standard flat bars for visual variety.
 */
@Composable
fun LocationLollipopChartCard(
    locations: List<LocationStockSummary>,
    onSelectLocation: (String) -> Unit,
    onOpenInventory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalErpSemanticColors.current
    val isCompact = LocalDisplayDensity.current == DisplayDensity.COMPACT
    val maxStock = locations.maxOfOrNull { it.stockUnits }?.coerceAtLeast(1.0) ?: 1.0
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val locationPinColors = remember(semantic) {
        listOf(
            semantic.accent,
            semantic.success,
            semantic.primary,
            semantic.warning,
            semantic.chartSkyDeep,
            semantic.chartCobaltDeep,
        )
    }
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)

    ErpCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("dashboard_location_lollipop_card"),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Surface(
                        color = semantic.kpiInfoBg,
                        shape = ErpTokens.ChipShape,
                        border = BorderStroke(1.dp, BrandAccent.copy(alpha = 0.25f)),
                        modifier = Modifier.size(32.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.PinDrop,
                                contentDescription = null,
                                tint = BrandAccent,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "TOP STORAGE BINS / RACKS",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                        Text(
                            text = "Lollipop concentration by bin quantity",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                TextButton(
                    onClick = onOpenInventory,
                    shape = ErpTokens.ButtonShape,
                ) {
                    Text("Browse")
                }
            }

            if (locations.isEmpty()) {
                EmptyAnalyticsNote(
                    text = "Assign rack or bin locations on items (or during split location counts) to plot storage bin concentration.",
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    locations.forEachIndexed { idx, loc ->
                        val pinColor = when {
                            loc.shortageSkus > 0 -> BrandWarning
                            loc.overageSkus > 0 -> BrandDanger
                            else -> locationPinColors[idx % locationPinColors.size]
                        }
                        val fraction = (loc.stockUnits / maxStock).toFloat().coerceIn(0f, 1f)

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onSelectLocation(loc.locationName) }
                                .padding(vertical = 2.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(
                                        text = loc.locationName,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontSize = if (isCompact) 11.sp else 12.sp,
                                        ),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (loc.warehouseName.isNotBlank()) {
                                        Text(
                                            text = "· ${loc.warehouseName}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${formatDisplayQty(loc.stockUnits)} (${loc.skuCount} SKUs)",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp).tabularMono(),
                                    fontWeight = FontWeight.Bold,
                                    color = pinColor,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }

                            // Canvas Lollipop Track + Stem + Glowing Data Node
                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(16.dp),
                            ) {
                                val cy = size.height / 2f
                                val pinRadius = 5.5.dp.toPx()
                                val leftX = pinRadius
                                val rightX = (size.width - pinRadius).coerceAtLeast(leftX + 1f)
                                val usableW = rightX - leftX

                                // Dashed baseline track
                                drawLine(
                                    color = trackColor,
                                    start = Offset(leftX, cy),
                                    end = Offset(rightX, cy),
                                    strokeWidth = 3.dp.toPx(),
                                    cap = StrokeCap.Round,
                                )
                                listOf(0.25f, 0.5f, 0.75f).forEach { tick ->
                                    val tx = leftX + usableW * tick
                                    drawLine(
                                        color = gridColor,
                                        start = Offset(tx, cy - 4.dp.toPx()),
                                        end = Offset(tx, cy + 4.dp.toPx()),
                                        strokeWidth = 1.dp.toPx(),
                                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 3f)),
                                    )
                                }

                                val headX = leftX + usableW * fraction
                                // Colored lollipop stem
                                drawLine(
                                    color = pinColor.copy(alpha = 0.78f),
                                    start = Offset(leftX, cy),
                                    end = Offset(headX, cy),
                                    strokeWidth = 3.5.dp.toPx(),
                                    cap = StrokeCap.Round,
                                )
                                // Soft halo + crisp outer dot + white core
                                drawCircle(
                                    color = pinColor.copy(alpha = 0.18f),
                                    radius = pinRadius * 1.45f,
                                    center = Offset(headX, cy),
                                )
                                drawCircle(
                                    color = pinColor,
                                    radius = pinRadius,
                                    center = Offset(headX, cy),
                                )
                                drawCircle(
                                    color = Color.White,
                                    radius = pinRadius * 0.42f,
                                    center = Offset(headX, cy),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Operator Audit Velocity & Accuracy Leaderboard Card.
 * Displays who submitted stock counts, audit volume progress, and exact match accuracy %.
 */
@Composable
fun OperatorLeaderboardCard(
    operators: List<OperatorAuditSummary>,
    onOpenCountHistory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalErpSemanticColors.current
    val maxAudits = operators.maxOfOrNull { it.auditCount }?.coerceAtLeast(1) ?: 1
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val locationPinColors = remember(semantic) {
        listOf(
            semantic.accent,
            semantic.success,
            semantic.primary,
            semantic.warning,
            semantic.chartSkyDeep,
            semantic.chartCobaltDeep,
        )
    }

    ErpCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("dashboard_operator_leaderboard_card"),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Surface(
                        color = semantic.kpiSuccessBg,
                        shape = ErpTokens.ChipShape,
                        border = BorderStroke(1.dp, BrandSuccess.copy(alpha = 0.25f)),
                        modifier = Modifier.size(32.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Groups,
                                contentDescription = null,
                                tint = BrandSuccess,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "TEAM AUDIT VELOCITY",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                        Text(
                            text = "Operator count throughput & match precision",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                TextButton(
                    onClick = onOpenCountHistory,
                    shape = ErpTokens.ButtonShape,
                ) {
                    Text("History")
                }
            }

            if (operators.isEmpty()) {
                EmptyAnalyticsNote(
                    text = "Once team members save counts in Stock Count, their audit velocity and accuracy leaderboard appears here.",
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    operators.forEachIndexed { idx, op ->
                        val accColor = when {
                            op.accuracyPercent >= 95.0 -> semantic.success
                            op.accuracyPercent >= 85.0 -> semantic.warning
                            else -> semantic.danger
                        }
                        val accBg = when {
                            op.accuracyPercent >= 95.0 -> semantic.kpiSuccessBg
                            op.accuracyPercent >= 85.0 -> semantic.kpiWarningBg
                            else -> semantic.kpiDangerBg
                        }
                        val initials = op.operatorName
                            .split(" ")
                            .filter { it.isNotBlank() }
                            .take(2)
                            .joinToString("") { it.first().uppercaseChar().toString() }
                            .ifBlank { "OP" }
                        val barColor = locationPinColors[idx % locationPinColors.size]
                        val volFrac = (op.auditCount.toFloat() / maxAudits.toFloat()).coerceIn(0f, 1f)
                        val matchFrac = if (op.auditCount > 0) {
                            (op.matchedCount.toFloat() / op.auditCount.toFloat()).coerceIn(0f, 1f)
                        } else {
                            0f
                        }

                        if (idx > 0) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenCountHistory)
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                        ) {
                            Surface(
                                color = barColor.copy(alpha = 0.12f),
                                shape = CircleShape,
                                border = BorderStroke(0.75.dp, barColor.copy(alpha = 0.35f)),
                                modifier = Modifier.size(32.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = initials,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                        fontWeight = FontWeight.ExtraBold,
                                        color = barColor,
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = op.operatorName,
                                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "${op.auditCount} audits · ${formatDisplayQty(op.totalUnitsCounted)}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp).tabularMono(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }

                                // Dual bar: light volume bar + dark matched core bar
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(7.dp),
                                ) {
                                    val radius = CornerRadius(size.height / 2f, size.height / 2f)
                                    drawRoundRect(
                                        color = trackColor,
                                        size = size,
                                        cornerRadius = radius,
                                    )
                                    val volW = (size.width * volFrac).coerceAtLeast(8.dp.toPx())
                                    drawRoundRect(
                                        color = barColor.copy(alpha = 0.32f),
                                        size = Size(volW, size.height),
                                        cornerRadius = radius,
                                    )
                                    val matchW = (volW * matchFrac)
                                    if (matchW > 0f) {
                                        drawRoundRect(
                                            color = barColor,
                                            size = Size(matchW.coerceAtLeast(5.dp.toPx()), size.height),
                                            cornerRadius = radius,
                                        )
                                    }
                                }
                            }

                            Surface(
                                color = accBg,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(0.75.dp, accColor.copy(alpha = 0.35f)),
                            ) {
                                Text(
                                    text = String.format(Locale.US, "%.0f%%", op.accuracyPercent),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp).tabularMono(),
                                    fontWeight = FontWeight.ExtraBold,
                                    color = accColor,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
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
private fun EmptyAnalyticsNote(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        shape = ErpTokens.ButtonShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Inventory2,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(ErpTokens.IconInline),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
