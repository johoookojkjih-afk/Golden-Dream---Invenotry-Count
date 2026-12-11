package com.example.ui.inventory

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Warehouse
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.BatchExpiryStatus
import com.example.data.model.CountHistory
import com.example.data.model.CountVarianceStatus
import com.example.data.model.InventoryItem
import com.example.data.model.LocationCountBreakdown
import com.example.data.model.MessageTagPriority
import com.example.data.model.StockBatch
import com.example.ui.theme.DisplayDensity
import com.example.ui.theme.ErpCard
import com.example.ui.theme.ErpPrimaryButton
import com.example.ui.theme.ErpTokens
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalDisplayDensity
import com.example.ui.theme.LocalErpSemanticColors
import com.example.ui.theme.rememberErpLayoutMetrics
import com.example.ui.theme.tabularMono
import com.example.util.AuditAndMergeUtils
import com.example.util.ItemShareFormatter
import com.example.util.QuantityAndSortUtils.formatDisplayQty
import com.example.util.QuantityAndSortUtils.formatSignedDisplayQty
import com.example.util.QuantityAndSortUtils.roundQty3
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemDetailScreen(
    item: InventoryItem,
    batches: List<StockBatch>,
    itemHistory: List<CountHistory>,
    isMutating: Boolean = false,
    blindCountMode: Boolean = false,
    isSessionLocked: Boolean = false,
    workspaceName: String = "",
    onBack: () -> Unit,
    onCountItem: (InventoryItem) -> Unit,
    onShareToTeamChat: (InventoryItem, String, MessageTagPriority, () -> Unit) -> Unit = { _, _, _, done -> done() },
    onViewHistory: (InventoryItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var showShareSheet by remember { mutableStateOf(false) }
    var selectedHistoryRecord by remember { mutableStateOf<CountHistory?>(null) }
    val timestampFormatter = remember { SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.getDefault()) }
    val maskSystemBalance = blindCountMode && !item.isCounted
    val (varBg, varFg) = varianceColors(item.varianceStatus)
    val semantic = LocalErpSemanticColors.current
    val layout = rememberErpLayoutMetrics()
    val isCompact = LocalDisplayDensity.current == DisplayDensity.COMPACT
    val horizontalPad = layout.screenHorizontalPad
    val cardPad = layout.cardPad
    val sectionGap = layout.sectionGap
    val resolvedUom = item.uom.ifBlank { "pcs" }

    val warehouseTotals = remember(batches, item.warehouseName) {
        if (batches.isNotEmpty()) {
            batches.groupBy { it.warehouseName.ifBlank { item.warehouseName.ifBlank { "Unassigned WH" } } }
                .entries
                .map { (wh, lots) -> wh to roundQty3(lots.sumOf { it.quantity }) }
                .sortedByDescending { it.second }
        } else {
            emptyList()
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            Column {
                TopAppBar(
                    expandedHeight = 60.dp,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("item_detail_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back to Inventory Master",
                            )
                        }
                    },
                    title = {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                                    shape = RoundedCornerShape(5.dp),
                                ) {
                                    Text(
                                        text = item.sku.ifBlank { "—" },
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp).tabularMono(),
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp),
                                    )
                                }
                            AbcPriorityBadge(
                                abcClass = item.resolvedAbcClass,
                                compact = true,
                            )
                        }
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontSize = if (isCompact) 14.sp else 15.sp,
                                lineHeight = 18.sp,
                            ),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "Read-only Access Sync record",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(10.dp),
                            )
                            Text(
                                text = "READ-ONLY",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    IconButton(
                        onClick = { showShareSheet = true },
                        modifier = Modifier.testTag("item_detail_share_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "Share item detail",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(ErpTokens.IconStandard),
                        )
                    }
                },
            )
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
            }
        },
        modifier = modifier,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 840.dp)
                    .fillMaxSize()
                    .testTag("item_detail_screen"),
                contentPadding = PaddingValues(start = horizontalPad, end = horizontalPad, top = layout.screenTopPad, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(sectionGap),
            ) {
                // 1. Compact Reconciliation Summary Card (Single-row 3-metric strip + Good/Damaged + Count CTA)
                item(key = "reconciliation_summary", contentType = "summary_card") {
                    ErpCard(
                        contentPadding = PaddingValues(cardPad),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(if (isCompact) 8.dp else 12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "STOCK & RECONCILIATION · CLASS ${item.resolvedAbcClass.code} (${item.resolvedAbcClass.cadenceLabel})",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                if (maskSystemBalance) {
                                    Surface(
                                        color = semantic.infoBg,
                                        shape = RoundedCornerShape(8.dp),
                                    ) {
                                        Text(
                                            text = "Blind · Pending",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = semantic.infoFg,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                } else {
                                    VarianceStatusPill(
                                        status = item.varianceStatus,
                                        variance = item.countVariance,
                                        uom = item.uom,
                                    )
                                }
                            }

                            // Single-Row 3-Metric Strip
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                CompactMetricBox(
                                    label = "ERP Closing",
                                    value = if (maskSystemBalance) "Hidden" else "${formatDisplayQty(item.inStockQty)} $resolvedUom",
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                CompactMetricBox(
                                    label = "Physical Count",
                                    value = item.physicalCountQty?.let { "${formatDisplayQty(it)} $resolvedUom" } ?: "Uncounted",
                                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.weight(1f),
                                )
                                val varianceLabel = when {
                                    maskSystemBalance -> "Blind"
                                    item.varianceStatus == CountVarianceStatus.MATCH -> "Match (0)"
                                    item.varianceStatus == CountVarianceStatus.SHORTAGE -> "Short ${formatSignedDisplayQty(item.countVariance)}"
                                    item.varianceStatus == CountVarianceStatus.OVERAGE -> "Extra ${formatSignedDisplayQty(item.countVariance)}"
                                    else -> "Pending"
                                }
                                CompactMetricBox(
                                    label = "Variance",
                                    value = varianceLabel,
                                    containerColor = varBg.copy(alpha = 0.8f),
                                    contentColor = varFg,
                                    modifier = Modifier.weight(1f),
                                )
                            }

                            if (item.isCounted && item.hasGoodDamagedSplit) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Surface(
                                        color = semantic.matchBg,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text(
                                            text = "Good: ${formatDisplayQty(item.effectiveGoodCountQty ?: 0.0)} $resolvedUom",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp).tabularMono(),
                                            fontWeight = FontWeight.Bold,
                                            color = semantic.matchFg,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }
                                    Surface(
                                        color = semantic.shortBg,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text(
                                            text = "Damaged: ${formatDisplayQty(item.effectiveDamagedCountQty ?: 0.0)} $resolvedUom",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp).tabularMono(),
                                            fontWeight = FontWeight.Bold,
                                            color = semantic.shortFg,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }

                            if (!maskSystemBalance && item.isLowStockForReorder) {
                                Surface(
                                    color = semantic.shortBg,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, semantic.shortFg.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("detail_low_stock_banner"),
                                ) {
                                    Text(
                                        text = "LOW STOCK REORDER ALERT · ${formatDisplayQty(item.effectiveStockForReorder)} $resolvedUom below Min Order ${formatDisplayQty(item.minOrderQty)} $resolvedUom",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp).tabularMono(),
                                        fontWeight = FontWeight.Bold,
                                        color = semantic.shortFg,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    )
                                }
                            }

                            if (!maskSystemBalance && item.recountRequired) {
                                Surface(
                                    color = semantic.recountBg,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, semantic.recountBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("detail_recount_required_banner"),
                                ) {
                                    Text(
                                        text = "RECOUNT REQUIRED · Variance exceeds workspace tolerance (${formatDisplayQty(item.variancePct ?: 0.0)}%)",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp).tabularMono(),
                                        fontWeight = FontWeight.Bold,
                                        color = semantic.recountFg,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    )
                                }
                            } else if (!maskSystemBalance && item.recountVerifiedByName.isNotBlank()) {
                                Surface(
                                    color = semantic.matchBg,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "Recount Verified & Approved by ${item.recountVerifiedByName}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                        fontWeight = FontWeight.SemiBold,
                                        color = semantic.matchFg,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    )
                                }
                            }

                            if (!maskSystemBalance && item.hasVariance && item.varianceReason.isNotBlank()) {
                                Surface(
                                    color = varBg.copy(alpha = 0.7f),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("detail_variance_reason_card"),
                                ) {
                                    Text(
                                        text = "Variance Reason: ${item.varianceReason}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                        fontWeight = FontWeight.SemiBold,
                                        color = varFg,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    )
                                }
                            }

                            if (item.packageSummary.isNotBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "Pkg: ${item.packageSummary}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp).tabularMono(),
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                            }

                            // Last Counted By / Time compact row + Count Stock CTA
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val countedByLabel = item.countedByName.ifBlank { "Not yet counted" }
                                val countedAtLabel = item.lastCountedAt?.toDate()?.let {
                                    timestampFormatter.format(it)
                                } ?: "—"
                                Text(
                                    text = "Last: $countedByLabel · $countedAtLabel",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }

                            ErpPrimaryButton(
                                onClick = { onCountItem(item) },
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("detail_count_this_item_button"),
                            ) {
                                Icon(
                                    imageVector = if (isSessionLocked) Icons.Rounded.Lock else Icons.AutoMirrored.Rounded.FactCheck,
                                    contentDescription = null,
                                    modifier = Modifier.size(ErpTokens.IconInline),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isSessionLocked) "View Count (Locked)" else "Count Stock",
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                // 2. Compact 2-Column Specification & Planning Quantities Grid
                item(key = "master_identification", contentType = "specs_grid") {
                    ErpCard(
                        contentPadding = PaddingValues(cardPad),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Inventory2,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = "MASTER SPECIFICATIONS (READ-ONLY)",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                            }

                            val primaryWarehouseLabel = listOf(
                                item.warehouseName.ifBlank { "Unassigned" },
                                item.location,
                            ).filter { it.isNotBlank() }.joinToString(" · ")

                            val specPairs = listOf(
                                "Category" to item.category.ifBlank { "General" },
                                "Sub-Category" to item.subCategory.ifBlank { "—" },
                                "UOM" to resolvedUom,
                                "Qty per Pkg" to "${formatDisplayQty(item.qtyOfPkg)} $resolvedUom (${formatDisplayQty(item.packageCount)} pkg)",
                                "Warehouse" to primaryWarehouseLabel,
                                "ABC Priority" to "Class ${item.resolvedAbcClass.code} · ${item.resolvedAbcClass.cadenceLabel}",
                                "Min Order Qty" to if (item.minOrderQty > 0.0) "${formatDisplayQty(item.minOrderQty)} $resolvedUom" else "Not set",
                            )

                            specPairs.chunked(2).forEach { pairRow ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    pairRow.forEach { (label, value) ->
                                        CompactKeyValueCell(
                                            label = label,
                                            value = value,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    if (pairRow.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }

                            if (item.specifications.isNotBlank() || item.notes.isNotBlank() || item.countNotes.isNotBlank()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (item.specifications.isNotBlank() || item.notes.isNotBlank()) {
                                        CompactKeyValueCell(
                                            label = "Specifications",
                                            value = item.specifications.ifBlank { "—" },
                                            maxLines = 2,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    if (item.notes.isNotBlank()) {
                                        CompactKeyValueCell(
                                            label = "Sync Notes",
                                            value = item.notes,
                                            maxLines = 2,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                                if (item.countNotes.isNotBlank()) {
                                    CompactKeyValueCell(
                                        label = "Latest Count Notes",
                                        value = item.countNotes,
                                        maxLines = 2,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }

                            val erpSyncText = buildString {
                                append(item.updatedByName.ifBlank { "Access Sync" })
                                item.updatedAt?.toDate()?.let { date ->
                                    append(" · ")
                                    append(timestampFormatter.format(date))
                                }
                            }
                            Text(
                                text = "Last ERP Sync: $erpSyncText",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                // 3. Compact Sub-Tables for Locations & Batches / Lots
                item(key = "warehouse_and_batch_breakdown", contentType = "sub_tables") {
                    ErpCard(
                        contentPadding = PaddingValues(cardPad),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Warehouse,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = "WAREHOUSE, LOCATION & BATCH TABLES",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                            }

                            if (warehouseTotals.isNotEmpty()) {
                                ItemDistributionVisualBar(
                                    title = "WAREHOUSE SPLIT (${warehouseTotals.size})",
                                    entries = warehouseTotals,
                                    uom = resolvedUom,
                                    testTag = "item_detail_warehouse_split_bar",
                                )
                            } else {
                                Text(
                                    text = if (maskSystemBalance) {
                                        "Primary WH: ${item.warehouseName.ifBlank { "Unassigned" }} (Stock hidden in Blind Mode)."
                                    } else {
                                        "Primary WH: ${item.warehouseName.ifBlank { "Unassigned" }} · Closing: ${formatDisplayQty(item.inStockQty)} $resolvedUom"
                                    },
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            if (item.locationCounts.isNotEmpty()) {
                                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.LocationOn,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = "LOCATION BREAKDOWN (${item.locationCounts.size})",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                ItemDistributionVisualBar(
                                    title = "LOCATION SPLIT",
                                    entries = item.locationCounts.map { loc ->
                                        val label = if (loc.warehouseName.isNotBlank()) {
                                            "${loc.locationName} (${loc.warehouseName})"
                                        } else {
                                            loc.locationName
                                        }
                                        label to loc.quantity
                                    },
                                    uom = resolvedUom,
                                    testTag = "item_detail_location_split_bar",
                                )
                                CompactDetailLocationsTable(
                                    locations = item.locationCounts,
                                    defaultUom = resolvedUom,
                                )
                            }

                            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Science,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "BATCHES & LOTS (${batches.size})",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Bold,
                                )
                            }

                            if (batches.isEmpty()) {
                                Text(
                                    text = "No active batch/expiry lots recorded for this SKU. Tap \"Count Stock\" above to record batches.",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                CompactDetailBatchesTable(
                                    batches = batches,
                                    defaultUom = resolvedUom,
                                )
                            }
                        }
                    }
                }

                // 4. Compact Recent Count History
                item(key = "recent_history_header", contentType = "section_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "RECENT COUNT HISTORY (${itemHistory.size})",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        if (itemHistory.isNotEmpty()) {
                            FilledTonalButton(
                                onClick = { onViewHistory(item) },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                modifier = Modifier.testTag("detail_view_history_button"),
                            ) {
                                Text(
                                    text = "View All History",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }

                if (itemHistory.isEmpty()) {
                    item(key = "recent_history_empty", contentType = "empty_state") {
                        ErpCard(
                            contentPadding = PaddingValues(cardPad),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "No physical count audits recorded yet for this SKU.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    item(key = "recent_history_erp_table", contentType = "history_table") {
                        val recentRows = remember(itemHistory) { itemHistory.take(10) }
                        ItemRecentHistoryErpTable(
                            records = recentRows,
                            onSelectRecord = { selectedHistoryRecord = it },
                        )
                    }
                }
            }
        }
    }

    selectedHistoryRecord?.let { auditRecord ->
        val tsText = auditRecord.countedAt?.toDate()?.let { timestampFormatter.format(it) } ?: "Just now"
        CountAuditDetailPopup(
            record = auditRecord,
            timestampText = tsText,
            onDismiss = { selectedHistoryRecord = null },
        )
    }

    if (showShareSheet) {
        val externalShareText = remember(item, batches, workspaceName, blindCountMode) {
            ItemShareFormatter.buildExternalShareText(
                item = item,
                batches = batches,
                workspaceName = workspaceName,
                blindCountMode = blindCountMode,
            )
        }
        val teamChatText = remember(item, batches, workspaceName, blindCountMode) {
            ItemShareFormatter.buildTeamChatShareText(
                item = item,
                batches = batches,
                workspaceName = workspaceName,
                blindCountMode = blindCountMode,
            )
        }
        val suggestedTag = remember(item, batches, blindCountMode) {
            ItemShareFormatter.suggestShareTagPriority(
                item = item,
                batches = batches,
                blindCountMode = blindCountMode,
            )
        }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showShareSheet = false },
            sheetState = sheetState,
            shape = ErpTokens.BottomSheetShape,
            containerColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier.testTag("item_share_sheet"),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (isCompact) 14.dp else 18.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "SHARE ITEM DETAIL",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "${item.sku} · ${item.name}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp),
                ) {
                    Text(
                        text = externalShareText,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(10.dp),
                    )
                }

                FilledTonalButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        showShareSheet = false
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "${item.sku} · ${item.name} Stock Detail")
                            putExtra(Intent.EXTRA_TEXT, externalShareText)
                        }
                        val chooser = Intent.createChooser(sendIntent, "Share ${item.sku} Details")
                        runCatching {
                            context.startActivity(chooser)
                        }.onFailure {
                            scope.launch {
                                snackbarHostState.showSnackbar("No app found to share text externally")
                            }
                        }
                    },
                    shape = ErpTokens.ButtonShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(ErpTokens.ButtonHeight)
                        .testTag("share_item_external_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = null,
                        modifier = Modifier.size(ErpTokens.IconInline),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Share Externally (WhatsApp / Email)",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }

                ErpPrimaryButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onShareToTeamChat(item, teamChatText, suggestedTag) {
                            showShareSheet = false
                            scope.launch {
                                snackbarHostState.showSnackbar("Posted ${item.sku} detail to Team Chat")
                            }
                        }
                    },
                    enabled = !isMutating,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("share_item_team_chat_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Forum,
                        contentDescription = null,
                        modifier = Modifier.size(ErpTokens.IconInline),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isMutating) "Posting…" else "Post to Team Chat",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactMetricBox(
    label: String,
    value: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(0.75.dp, contentColor.copy(alpha = 0.2f)),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = contentColor.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 11.sp,
                    lineHeight = 13.5.sp,
                ).tabularMono(),
                fontWeight = FontWeight.Bold,
                color = contentColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CompactKeyValueCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    maxLines: Int = 2,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, lineHeight = 13.5.sp),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CompactDetailBatchesTable(
    batches: List<StockBatch>,
    defaultUom: String,
) {
    val sortedBatches = remember(batches) { AuditAndMergeUtils.sortBatchesFefo(batches) }
    val primaryFefoBatchId = remember(sortedBatches) { AuditAndMergeUtils.findPrimaryFefoBatchId(sortedBatches) }
    val totalBatchSum = remember(sortedBatches) { roundQty3(sortedBatches.sumOf { it.quantity }) }
    val semantic = LocalErpSemanticColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = 8.dp, vertical = 5.dp),
        ) {
            Text(
                text = "BATCH NO.",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1.15f),
            )
            Text(
                text = "QTY",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(0.95f),
            )
            Text(
                text = "EXPIRY / RECV.",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1.05f),
            )
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
        sortedBatches.forEachIndexed { idx, lot ->
            val isPrimaryFefo = lot.id == primaryFefoBatchId
            val (expBg, expFg) = when (lot.expiryStatus) {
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
                    .heightIn(min = 38.dp)
                    .background(rowBg)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1.15f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = lot.batchNumber,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 10.sp,
                            lineHeight = 12.5.sp,
                        ).tabularMono(),
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isPrimaryFefo) {
                        Surface(
                            color = semantic.fefoBg,
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier.testTag("detail_fefo_use_first_${lot.id}"),
                        ) {
                            Text(
                                text = "USE FIRST (FEFO)",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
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
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Text(
                    text = "${formatDisplayQty(lot.quantity)} ${lot.uom.ifBlank { defaultUom }}",
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp).tabularMono(),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.weight(0.95f),
                )
                Column(
                    horizontalAlignment = Alignment.End,
                    modifier = Modifier.weight(1.05f),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = lot.expiryDate.ifBlank { "No Exp" },
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp).tabularMono(),
                            fontWeight = FontWeight.SemiBold,
                            color = expFg,
                            maxLines = 1,
                        )
                        if (lot.expiryStatus == BatchExpiryStatus.EXPIRED || lot.expiryStatus == BatchExpiryStatus.EXPIRING_SOON) {
                            Surface(color = expBg, shape = RoundedCornerShape(4.dp)) {
                                Text(
                                    text = if (lot.expiryStatus == BatchExpiryStatus.EXPIRED) "EXP" else "≤30d",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = expFg,
                                    modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp),
                                )
                            }
                        }
                    }
                    if (lot.receivedDate.isNotBlank()) {
                        Text(
                            text = "R:${lot.receivedDate}",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp).tabularMono(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
            if (idx < sortedBatches.lastIndex) {
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "TOTAL BATCHES (${sortedBatches.size})",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
                text = "${formatDisplayQty(totalBatchSum)} $defaultUom",
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp).tabularMono(),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun CompactDetailLocationsTable(
    locations: List<LocationCountBreakdown>,
    defaultUom: String,
) {
    val textMeasurer = rememberTextMeasurer()
    val composeDensity = LocalDensity.current
    val typography = MaterialTheme.typography

    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)),
    ) {
        val availableWidth = maxWidth.coerceAtLeast(240.dp)
        val colMetrics = remember(locations, defaultUom, availableWidth, composeDensity) {
            val hPad = 16.dp
            val colGap = 6.dp
            val headerStyle = typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
            )
            val locStyle = typography.bodyMedium.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            val qtyStyle = typography.labelMedium.copy(
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            ).tabularMono()

            val locCandidate = longestVisualCandidate(
                locations.asSequence().map { it.locationName.ifBlank { "—" } },
                fallback = "C1",
            )
            val locWidth = measureFittedColumnDp(
                textMeasurer = textMeasurer,
                density = composeDensity,
                headerText = "LOC",
                headerStyle = headerStyle,
                contentCandidate = locCandidate,
                contentStyle = locStyle,
                extraPadding = 6.dp,
                minWidth = 36.dp,
                maxWidth = 108.dp,
            )

            val qtyCandidate = longestVisualCandidate(
                locations.asSequence().map { loc ->
                    "${formatDisplayQty(loc.quantity)} ${loc.uom.ifBlank { defaultUom }}"
                },
                fallback = "0 $defaultUom",
            )
            val qtyWidth = measureFittedColumnDp(
                textMeasurer = textMeasurer,
                density = composeDensity,
                headerText = "QTY",
                headerStyle = headerStyle,
                contentCandidate = qtyCandidate,
                contentStyle = qtyStyle,
                extraPadding = 6.dp,
                minWidth = 50.dp,
                maxWidth = 140.dp,
            )

            val depotWidth = (availableWidth - hPad - locWidth - colGap - colGap - qtyWidth).coerceAtLeast(120.dp)
            Triple(locWidth, depotWidth, qtyWidth)
        }
        val locColWidth = colMetrics.first
        val depotColWidth = colMetrics.second
        val qtyColWidth = colMetrics.third

        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 8.dp, vertical = 7.dp),
            ) {
                Text(
                    text = "LOC",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.width(locColWidth),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "DEPOT / PKG",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(depotColWidth),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "QTY",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(qtyColWidth),
                )
            }
            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
            locations.forEachIndexed { idx, loc ->
                val rowBg = if (idx % 2 == 0) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerLow
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .background(rowBg)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = loc.locationName.ifBlank { "—" },
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.sp,
                            lineHeight = 16.sp,
                        ),
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.width(locColWidth),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Column(
                        modifier = Modifier.width(depotColWidth),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = loc.warehouseName.ifBlank { "—" },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (loc.packageSummary.isNotBlank()) {
                            Text(
                                text = loc.packageSummary,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.5.sp,
                                    lineHeight = 13.5.sp,
                                ).tabularMono(),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "${formatDisplayQty(loc.quantity)} ${loc.uom.ifBlank { defaultUom }}",
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp).tabularMono(),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.width(qtyColWidth),
                    )
                }
                if (idx < locations.lastIndex) {
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                }
            }
        }
    }
}
