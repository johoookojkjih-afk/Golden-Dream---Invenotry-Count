package com.example.ui.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.BatchExpiryStatus
import com.example.data.model.CountHistory
import com.example.data.model.CountVarianceStatus
import com.example.ui.theme.AmberShortage
import com.example.ui.theme.AmberShortageSoft
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CrimsonSoft
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.EmeraldSync
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.util.QuantityAndSortUtils.formatQty
import com.example.util.QuantityAndSortUtils.isZeroQty
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun CountHistoryScreen(
    uiState: UiState<CountHistoryUiModel>,
    onSearchChange: (String) -> Unit,
    onVarianceFilterSelect: (CountHistoryVarianceFilter) -> Unit,
    onApplyAdvancedFilters: (
        dateFilter: CountHistoryDateFilter,
        customDate: String,
        warehouseName: String?,
        category: String?,
        staffName: String?,
    ) -> Unit,
    onClearAllFilters: () -> Unit,
    onExportHistoryCsv: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val formatter = remember { SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.getDefault()) }
    var showFilterSheet by remember { mutableStateOf(false) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        when (uiState) {
            is UiState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }

            is UiState.Error -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = uiState.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            is UiState.Success -> {
                val model = uiState.data
                val warehouseNames = remember(model.warehouses, model.allRecords) {
                    (model.warehouses.map { it.name } +
                        model.allRecords.flatMap { rec -> rec.warehouseBreakdown.map { it.warehouseName } })
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                        .distinct()
                        .sorted()
                }
                val selectedItemLabel = remember(model.selectedItemId, model.items, model.allRecords) {
                    model.selectedItemId?.let { targetId ->
                        val itemMatch = model.items.firstOrNull { it.id == targetId }
                        if (itemMatch != null) {
                            "${itemMatch.sku} · ${itemMatch.name}"
                        } else {
                            model.allRecords.firstOrNull { it.itemId == targetId }?.let { "${it.sku} · ${it.itemName}" }
                                ?: "Selected SKU"
                        }
                    }
                }
                val activeSummary = remember(
                    model.selectedDateFilter,
                    model.customDate,
                    model.selectedWarehouseName,
                    model.selectedCategory,
                    model.selectedStaffName,
                    selectedItemLabel,
                ) {
                    buildList {
                        when (model.selectedDateFilter) {
                            CountHistoryDateFilter.ALL -> Unit
                            CountHistoryDateFilter.CUSTOM -> add("Date: ${model.customDate.ifBlank { "Custom" }}")
                            else -> add(model.selectedDateFilter.label)
                        }
                        model.selectedWarehouseName?.let { add("WH: $it") }
                        model.selectedCategory?.let { add("Cat: $it") }
                        model.selectedStaffName?.let { add("Staff: $it") }
                        selectedItemLabel?.let { add("SKU: $it") }
                    }.joinToString(" · ")
                }

                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 880.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "history_summary_card", contentType = "summary_card") {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.24f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("count_history_summary_card"),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "PERMANENT AUDIT LOG",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = "${model.totalAudits} count snapshot(s) recorded",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = onExportHistoryCsv,
                                        enabled = model.allRecords.isNotEmpty(),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.testTag("export_history_csv_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Export CSV")
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    HistoryMiniStat(
                                        label = "Match (0)",
                                        count = model.matchCount,
                                        bg = EmeraldSoft,
                                        fg = EmeraldSync,
                                        modifier = Modifier.weight(1f),
                                    )
                                    HistoryMiniStat(
                                        label = "Short (-)",
                                        count = model.shortCount,
                                        bg = AmberShortageSoft,
                                        fg = AmberShortage,
                                        modifier = Modifier.weight(1f),
                                    )
                                    HistoryMiniStat(
                                        label = "Extra (+)",
                                        count = model.extraCount,
                                        bg = CrimsonSoft,
                                        fg = CrimsonAlert,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }

                    // Clean, uncluttered Search Bar + Filter Button + Single-Line Variance Status Pill Row
                    item(key = "history_compact_search_filter", contentType = "filter_bar") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OutlinedTextField(
                                    value = model.searchQuery,
                                    onValueChange = onSearchChange,
                                    placeholder = {
                                        Text(
                                            text = "Search by SKU, Item Name, or Batch…",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Search,
                                            contentDescription = "Search count history",
                                        )
                                    },
                                    trailingIcon = {
                                        if (model.searchQuery.isNotEmpty()) {
                                            IconButton(onClick = { onSearchChange("") }) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = "Clear search",
                                                )
                                            }
                                        }
                                    },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("history_search_input"),
                                )

                                OutlinedButton(
                                    onClick = { showFilterSheet = true },
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp),
                                    modifier = Modifier
                                        .height(44.dp)
                                        .testTag("history_open_filter_sheet_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FilterList,
                                        contentDescription = "Open count history filters",
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Filter",
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    if (model.activeAdvancedFilterCount > 0) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Surface(
                                            color = MaterialTheme.colorScheme.primary,
                                            shape = CircleShape,
                                        ) {
                                            Text(
                                                text = model.activeAdvancedFilterCount.toString(),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimary,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }
                            }

                            val varianceOptions = remember {
                                CountHistoryVarianceFilter.entries.map { DropdownOption(it, it.label) }
                            }
                            CompactFilterDropdown(
                                prefixLabel = "Variance",
                                selectedValue = model.selectedVarianceFilter,
                                options = varianceOptions,
                                onSelect = onVarianceFilterSelect,
                                isActiveFilter = model.selectedVarianceFilter != CountHistoryVarianceFilter.ALL,
                                testTag = "history_variance_dropdown",
                                modifier = Modifier.fillMaxWidth(),
                            )

                            if (activeSummary.isNotBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = activeSummary,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        TextButton(
                                            onClick = onClearAllFilters,
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                            modifier = Modifier.testTag("history_active_filter_clear_button"),
                                        ) {
                                            Text(
                                                text = "Clear",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (model.filteredRecords.isEmpty()) {
                        item(key = "history_empty", contentType = "empty_state") {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(20.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.24f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.History,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(40.dp),
                                    )
                                    Text(
                                        text = if (model.allRecords.isEmpty()) {
                                            "No count history snapshots yet"
                                        } else {
                                            "No audit logs match these filters"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        textAlign = TextAlign.Center,
                                    )
                                    Text(
                                        text = if (model.allRecords.isEmpty()) {
                                            "Every time your team saves a Physical Count or auto-sums batches in Stock Count, an immutable snapshot is logged here with ERP closing balance, variance, warehouses, and lots."
                                        } else {
                                            "Try clearing date, variance, warehouse, category, or staff filters."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                    )
                                    if (model.allRecords.isNotEmpty()) {
                                        Button(
                                            onClick = onClearAllFilters,
                                            shape = RoundedCornerShape(12.dp),
                                        ) {
                                            Text("Reset All Filters")
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        items(
                            items = model.filteredRecords,
                            key = { it.id },
                            contentType = { "history_row" },
                        ) { record ->
                            val tsText = record.countedAt?.toDate()?.let { formatter.format(it) } ?: "Syncing…"
                            CountHistoryCard(
                                record = record,
                                timestampText = tsText,
                            )
                        }
                    }
                }

                if (showFilterSheet) {
                    CountHistoryFilterBottomSheet(
                        dateFilter = model.selectedDateFilter,
                        customDate = model.customDate,
                        warehouseNames = warehouseNames,
                        selectedWarehouseName = model.selectedWarehouseName,
                        categories = model.categories,
                        selectedCategory = model.selectedCategory,
                        staffNames = model.staffNames,
                        selectedStaffName = model.selectedStaffName,
                        onDismiss = { showFilterSheet = false },
                        onApply = onApplyAdvancedFilters,
                        onClearAll = onClearAllFilters,
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryMiniStat(
    label: String,
    count: Int,
    bg: androidx.compose.ui.graphics.Color,
    fg: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = bg,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = fg,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = fg,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun CountHistoryCard(
    record: CountHistory,
    timestampText: String,
    modifier: Modifier = Modifier,
) {
    val (varBg, varFg) = varianceColors(record.varianceStatus)
    val zeroVar = isZeroQty(record.variance)

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(
            width = if (zeroVar) 1.dp else 1.3.dp,
            color = if (zeroVar) {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
            } else {
                varFg.copy(alpha = 0.45f)
            },
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("count_history_card_${record.id}"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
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
                    if (record.sku.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(7.dp),
                        ) {
                            Text(
                                text = record.sku,
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                    Text(
                        text = timestampText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                VarianceStatusPill(
                    status = record.varianceStatus,
                    variance = record.variance,
                    uom = record.uom,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = record.itemName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildString {
                        append("Counted by ${record.countedByName.ifBlank { "Operator" }}")
                        if (record.sessionTitle.isNotBlank()) {
                            append(" · Session: ${record.sessionTitle}")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Access Closing vs Physical Count vs Variance strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                        Text(
                            text = "ERP CLOSING",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                        Text(
                            text = "${formatQty(record.erpClosingBalance)} ${record.uom}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                        Text(
                            text = "PHYSICAL COUNT",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                        )
                        Text(
                            text = "${formatQty(record.physicalCountQty)} ${record.uom}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Surface(
                    color = varBg,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(0.85f),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                        Text(
                            text = when (record.varianceStatus) {
                                CountVarianceStatus.MATCH -> "MATCH"
                                CountVarianceStatus.SHORTAGE -> "SHORT (-)"
                                CountVarianceStatus.OVERAGE -> "EXTRA (+)"
                                CountVarianceStatus.UNCOUNTED -> "VARIANCE"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = varFg,
                            maxLines = 1,
                        )
                        Text(
                            text = formatSignedVariance(record.variance),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = varFg,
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
                        color = EmeraldSoft,
                        shape = RoundedCornerShape(9.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = "Good Usable: ${formatQty(record.effectiveGoodCountQty)} ${record.uom}",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = EmeraldSync,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                    Surface(
                        color = com.example.ui.theme.AmberShortageSoft,
                        shape = RoundedCornerShape(9.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = "Damaged / Hold: ${formatQty(record.effectiveDamagedCountQty)} ${record.uom}",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = com.example.ui.theme.AmberShortage,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            if (record.packageSummary.isNotBlank()) {
                Surface(
                    color = EmeraldSoft,
                    shape = RoundedCornerShape(9.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Package Breakdown: ${record.packageSummary}",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        color = EmeraldSync,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            if (record.warehouseBreakdown.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "WAREHOUSE BREAKDOWN",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        record.warehouseBreakdown.forEach { wb ->
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(7.dp),
                            ) {
                                Text(
                                    text = "${wb.warehouseName.ifBlank { "Unassigned" }}: ${formatQty(wb.quantity)} ${wb.uom}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (record.locationBreakdown.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "LOCATION BREAKDOWN",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        record.locationBreakdown.forEach { loc ->
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(7.dp),
                            ) {
                                Text(
                                    text = buildString {
                                        append("${loc.locationName}: ${formatQty(loc.quantity)} ${loc.uom}")
                                        if (loc.warehouseName.isNotBlank()) append(" (${loc.warehouseName})")
                                        if (loc.packageSummary.isNotBlank()) append(" [${loc.packageSummary}]")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (record.batchBreakdown.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "LOTS & EXPIRY SNAPSHOT (${record.batchBreakdown.size})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Bold,
                    )
                    record.batchBreakdown.forEach { bb ->
                        val (expBg, expFg) = when (bb.expiryStatusEnum) {
                            BatchExpiryStatus.EXPIRED -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.error
                            BatchExpiryStatus.EXPIRING_SOON -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.secondary
                            BatchExpiryStatus.VALID -> EmeraldSoft to EmeraldSync
                            BatchExpiryStatus.NO_EXPIRY -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(9.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "LOT ${bb.batchNumber}${if (bb.warehouseName.isNotBlank()) " · ${bb.warehouseName}" else ""}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = listOfNotNull(
                                            bb.receivedDate.takeIf { it.isNotBlank() }?.let { "Rcvd $it" },
                                            bb.manufactureDate.takeIf { it.isNotBlank() }?.let { "Mfg $it" },
                                            bb.expiryDate.takeIf { it.isNotBlank() }?.let { "Exp $it" } ?: "No Expiry",
                                        ).joinToString(" · "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (bb.packageSummary.isNotBlank()) {
                                        Text(
                                            text = bb.packageSummary,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "${formatQty(bb.quantity)} ${bb.uom}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Surface(
                                        color = expBg,
                                        shape = RoundedCornerShape(6.dp),
                                    ) {
                                        Text(
                                            text = bb.expiryStatus,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = expFg,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (record.notes.isNotBlank()) {
                Text(
                    text = "Notes: ${record.notes}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
