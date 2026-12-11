package com.example.ui.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ErpTokens
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalErpSemanticColors
import com.example.util.QuantityAndSortUtils.PACKAGE_TYPE_OPTIONS
import com.example.util.QuantityAndSortUtils.PackageCalcMode
import com.example.util.QuantityAndSortUtils.PackageLineInput
import com.example.util.QuantityAndSortUtils.calculateMultiLinePackageTotal
import com.example.util.QuantityAndSortUtils.defaultPackageTypeForUom
import com.example.util.QuantityAndSortUtils.formatDisplayQty
import com.example.util.QuantityAndSortUtils.formatMultiLinePackageBreakdownSummary
import com.example.util.QuantityAndSortUtils.formatPackageFormulaBanner
import com.example.util.QuantityAndSortUtils.formatPackageLineShort
import com.example.util.QuantityAndSortUtils.formatQty
import com.example.util.QuantityAndSortUtils.formatReverseWeightFormulaBanner
import com.example.util.QuantityAndSortUtils.parseDecimalOrNull
import com.example.util.QuantityAndSortUtils.sanitizeDecimalInput

private data class PackageCalcLineDraft(
    val id: Int,
    val pkgType: String,
    val mode: PackageCalcMode = PackageCalcMode.BY_UNIT_WEIGHT,
    val unitsPerPkgText: String = "",
    val pkgCountText: String = "",
    val looseQtyText: String = "",
    val totalWeightText: String = "",
) {
    fun toInput(): PackageLineInput = PackageLineInput(
        pkgType = pkgType,
        unitsPerPkg = parseDecimalOrNull(unitsPerPkgText) ?: 0.0,
        pkgCount = parseDecimalOrNull(pkgCountText) ?: 0.0,
        looseQty = parseDecimalOrNull(looseQtyText) ?: 0.0,
        mode = mode,
        totalWeightQty = parseDecimalOrNull(totalWeightText) ?: 0.0,
    )
}

/**
 * Universal Multi-Line Package / Carton / Bag / Drum / Bundle Multiplier Calculator
 * (Qty per Pkg × No. of Pkgs + Loose Qty per line, auto-summed across lines) shared across
 * Normal, Location-Wise, and Batch counting.
 */
@Composable
fun PackageMultiplierCalculator(
    itemKey: String,
    itemUom: String,
    defaultUnitsPerPkg: Double,
    existingSummary: String = "",
    compact: Boolean = false,
    showTypeChips: Boolean = !compact,
    showFormulaBanner: Boolean = true,
    clearSignal: Int = 0,
    maxSummaryLength: Int = 300,
    testTagPrefix: String = "pkg_calc",
    onCalculatedChange: (total: Double, packageSummary: String) -> Unit,
    onPackageSummaryCleared: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val sanitizedDefaultUnits = if (defaultUnitsPerPkg.isFinite() && defaultUnitsPerPkg > 0.0) {
        defaultUnitsPerPkg
    } else {
        1.0
    }
    val displayUom = itemUom.trim().ifBlank { "pcs" }
    val defaultType = remember(itemKey, displayUom, sanitizedDefaultUnits) {
        defaultPackageTypeForUom(displayUom, sanitizedDefaultUnits)
    }

    var nextLineId by remember(itemKey) { mutableIntStateOf(2) }
    var activeLineIndex by remember(itemKey) { mutableIntStateOf(0) }
    var defaultCalcMode by remember(itemKey) { mutableStateOf(PackageCalcMode.BY_UNIT_WEIGHT) }
    val lines = remember(itemKey) {
        mutableStateListOf(
            PackageCalcLineDraft(
                id = 1,
                pkgType = defaultType,
                mode = PackageCalcMode.BY_UNIT_WEIGHT,
                unitsPerPkgText = formatQty(sanitizedDefaultUnits),
            )
        )
    }

    LaunchedEffect(clearSignal) {
        if (clearSignal > 0) {
            lines.clear()
            lines.add(
                PackageCalcLineDraft(
                    id = 1,
                    pkgType = defaultType,
                    mode = defaultCalcMode,
                    unitsPerPkgText = formatQty(sanitizedDefaultUnits),
                )
            )
            nextLineId = 2
            activeLineIndex = 0
        }
    }

    fun emitFromLines(currentLines: List<PackageCalcLineDraft> = lines) {
        val parsed = currentLines.map { it.toInput() }
        val active = parsed.filter { it.isActive }
        if (active.isNotEmpty()) {
            val grandTotal = calculateMultiLinePackageTotal(active)
            val summary = formatMultiLinePackageBreakdownSummary(
                lines = active,
                uom = displayUom,
                maxChars = maxSummaryLength,
            )
            onCalculatedChange(grandTotal, summary)
        } else {
            onPackageSummaryCleared()
        }
    }

    val parsedLines = lines.map { it.toInput() }
    val activeInputs = parsedLines.filter { it.isActive }
    val hasActiveCalculation = activeInputs.isNotEmpty()
    val hasAnyTypedValue = lines.size > 1 || lines.any {
        it.pkgCountText.isNotEmpty() || it.looseQtyText.isNotEmpty() || it.totalWeightText.isNotEmpty()
    }
    val grandTotal = if (hasActiveCalculation) {
        calculateMultiLinePackageTotal(activeInputs)
    } else {
        0.0
    }
    val safeActiveIndex = activeLineIndex.coerceIn(0, (lines.size - 1).coerceAtLeast(0))
    val activeDraft = lines.getOrNull(safeActiveIndex)
    val activeChipType = activeDraft?.pkgType ?: defaultType
    val activeCalcMode = activeDraft?.mode ?: defaultCalcMode

    val displayUomTitle = remember(displayUom) {
        displayUom.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(java.util.Locale.US) else ch.toString()
        }
    }

    val singleLineBanner = if (activeInputs.size == 1) {
        val single = activeInputs.first()
        if (single.mode == PackageCalcMode.BY_TOTAL_WEIGHT) {
            formatReverseWeightFormulaBanner(
                totalWeightQty = single.totalWeightQty,
                pkgCount = single.pkgCount,
                pkgType = single.pkgType,
                uom = displayUom,
            )
        } else {
            formatPackageFormulaBanner(
                unitsPerPkg = single.unitsPerPkg,
                pkgCount = single.pkgCount,
                pkgType = single.pkgType,
                looseQty = single.looseQty,
                uom = displayUom,
                total = single.lineTotal,
            )
        }
    } else {
        val firstDraft = lines.firstOrNull()
        val tText = firstDraft?.pkgType ?: defaultType
        if (activeCalcMode == PackageCalcMode.BY_TOTAL_WEIGHT) {
            "0 $displayUomTitle ÷ 0 $tText = Avg — / $tText"
        } else {
            val uText = firstDraft?.unitsPerPkgText?.ifBlank { "1" } ?: "1"
            "($uText × 0 $tText) + 0 Loose = 0 $displayUomTitle"
        }
    }

    val semantic = LocalErpSemanticColors.current

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = if (compact) ErpTokens.ButtonShape else ErpTokens.CardShape,
        border = BorderStroke(
            width = 1.dp,
            color = if (hasActiveCalculation) {
                semantic.success.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outline
            },
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("${testTagPrefix}_container"),
    ) {
        Column(
            modifier = Modifier.padding(if (compact) 9.dp else 11.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            // Header row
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
                    Icon(
                        imageVector = Icons.Rounded.Calculate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(if (compact) 16.dp else 18.dp),
                    )
                    Text(
                        text = if (compact) "PACKAGE MULTIPLIER (${lines.size})" else "PACKAGE CALCULATOR · ${lines.size} LINE(S)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (hasAnyTypedValue) {
                    TextButton(
                        onClick = {
                            lines.clear()
                            lines.add(
                                PackageCalcLineDraft(
                                    id = 1,
                                    pkgType = defaultType,
                                    mode = defaultCalcMode,
                                    unitsPerPkgText = formatQty(sanitizedDefaultUnits),
                                )
                            )
                            nextLineId = 2
                            activeLineIndex = 0
                            onPackageSummaryCleared()
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.testTag("${testTagPrefix}_reset_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Clear,
                            contentDescription = "Clear package inputs",
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text("Clear", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            // Clean Compact Calculation Mode Toggle Pill Bar (By Ctn Weight vs By Total Weight)
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = ErpTokens.ButtonShape,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("${testTagPrefix}_mode_toggle"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    CalcModeTogglePill(
                        title = "By Ctn Weight",
                        subtitle = "Qty/Ctn × Ctns",
                        selected = activeCalcMode == PackageCalcMode.BY_UNIT_WEIGHT,
                        onClick = {
                            defaultCalcMode = PackageCalcMode.BY_UNIT_WEIGHT
                            val current = lines.getOrNull(safeActiveIndex)
                            if (current != null) {
                                val restoredUnits = current.unitsPerPkgText.ifBlank {
                                    if (safeActiveIndex == 0) formatQty(sanitizedDefaultUnits) else ""
                                }
                                lines[safeActiveIndex] = current.copy(
                                    mode = PackageCalcMode.BY_UNIT_WEIGHT,
                                    unitsPerPkgText = restoredUnits,
                                )
                                emitFromLines()
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("${testTagPrefix}_mode_by_unit"),
                    )
                    CalcModeTogglePill(
                        title = "By Total Weight",
                        subtitle = "Total ÷ Ctns = Avg",
                        selected = activeCalcMode == PackageCalcMode.BY_TOTAL_WEIGHT,
                        onClick = {
                            defaultCalcMode = PackageCalcMode.BY_TOTAL_WEIGHT
                            val current = lines.getOrNull(safeActiveIndex)
                            if (current != null) {
                                lines[safeActiveIndex] = current.copy(
                                    mode = PackageCalcMode.BY_TOTAL_WEIGHT,
                                )
                                emitFromLines()
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("${testTagPrefix}_mode_by_total"),
                    )
                }
            }

            if (existingSummary.isNotBlank() && !hasActiveCalculation) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Last saved breakdown: $existingSummary",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }

            if (showTypeChips) {
                // Quick Package Type selector bar (applies to focused/active line)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PACKAGE_TYPE_OPTIONS.forEach { option ->
                        val selected = activeChipType == option
                        FilterChip(
                            selected = selected,
                            onClick = {
                                val idx = safeActiveIndex
                                val current = lines.getOrNull(idx) ?: return@FilterChip
                                val updatedUnits = if ((option == "Pcs" || option == "Loose") && current.unitsPerPkgText.isBlank()) {
                                    "1"
                                } else {
                                    current.unitsPerPkgText
                                }
                                lines[idx] = current.copy(
                                    pkgType = option,
                                    unitsPerPkgText = updatedUnits,
                                )
                                emitFromLines()
                            },
                            shape = RoundedCornerShape(999.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                            label = {
                                Text(
                                    text = option,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                )
                            },
                            modifier = Modifier.testTag("${testTagPrefix}_type_${option.lowercase()}"),
                        )
                    }
                }
            }

            // Multi-line Calculator Rows (each row compact 44.dp-48.dp height for 360dp phones)
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                lines.forEachIndexed { idx, draft ->
                    val lineInput = draft.toInput()
                    val lineActive = lineInput.isActive
                    val lineTotal = if (lineActive) lineInput.lineTotal else 0.0
                    var showTypeMenu by remember(draft.id) { mutableStateOf(false) }
                    val unitFieldTag = if (idx == 0) {
                        "${testTagPrefix}_units_per_pkg_input"
                    } else {
                        "${testTagPrefix}_units_per_pkg_input_$idx"
                    }
                    val countFieldTag = if (idx == 0) {
                        "${testTagPrefix}_pkg_count_input"
                    } else {
                        "${testTagPrefix}_pkg_count_input_$idx"
                    }
                    val looseFieldTag = if (idx == 0) {
                        "${testTagPrefix}_loose_qty_input"
                    } else {
                        "${testTagPrefix}_loose_qty_input_$idx"
                    }

                    val totalWeightFieldTag = if (idx == 0) {
                        "${testTagPrefix}_total_weight_input"
                    } else {
                        "${testTagPrefix}_total_weight_input_$idx"
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = ErpTokens.ButtonShape,
                        border = BorderStroke(
                            width = 1.dp,
                            color = when {
                                lineActive -> semantic.success.copy(alpha = 0.45f)
                                safeActiveIndex == idx && lines.size > 1 -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                else -> MaterialTheme.colorScheme.outline
                            },
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { activeLineIndex = idx }
                            .testTag("${testTagPrefix}_line_$idx"),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            // Line meta bar: Line #, Type dropdown pill, Per-line mode chip, Subtotal, Delete button
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Text(
                                        text = "Line ${idx + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Box {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable {
                                                    activeLineIndex = idx
                                                    showTypeMenu = true
                                                }
                                                .testTag("${testTagPrefix}_line_type_$idx"),
                                        ) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                                shape = RoundedCornerShape(6.dp),
                                                modifier = Modifier.heightIn(min = 28.dp),
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                                ) {
                                                    Text(
                                                        text = draft.pkgType,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    )
                                                    Icon(
                                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                                        contentDescription = "Choose package type for line ${idx + 1}",
                                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        modifier = Modifier.size(14.dp),
                                                    )
                                                }
                                            }
                                        }
                                        DropdownMenu(
                                            expanded = showTypeMenu,
                                            onDismissRequest = { showTypeMenu = false },
                                        ) {
                                            PACKAGE_TYPE_OPTIONS.forEach { option ->
                                                DropdownMenuItem(
                                                    text = { Text(option) },
                                                    onClick = {
                                                        showTypeMenu = false
                                                        activeLineIndex = idx
                                                        val updatedUnits = if ((option == "Pcs" || option == "Loose") && draft.unitsPerPkgText.isBlank()) {
                                                            "1"
                                                        } else {
                                                            draft.unitsPerPkgText
                                                        }
                                                        lines[idx] = lines[idx].copy(
                                                            pkgType = option,
                                                            unitsPerPkgText = updatedUnits,
                                                        )
                                                        emitFromLines()
                                                    },
                                                )
                                            }
                                        }
                                    }

                                    // Per-line quick mode switch chip so mixed multi-line entries are crystal clear
                                    val isReverseLine = draft.mode == PackageCalcMode.BY_TOTAL_WEIGHT
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                            .clip(ErpTokens.ChipShape)
                                            .clickable {
                                                activeLineIndex = idx
                                                val nextMode = if (isReverseLine) {
                                                    PackageCalcMode.BY_UNIT_WEIGHT
                                                } else {
                                                    PackageCalcMode.BY_TOTAL_WEIGHT
                                                }
                                                defaultCalcMode = nextMode
                                                val restoredUnits = if (nextMode == PackageCalcMode.BY_UNIT_WEIGHT && draft.unitsPerPkgText.isBlank() && idx == 0) {
                                                    formatQty(sanitizedDefaultUnits)
                                                } else {
                                                    draft.unitsPerPkgText
                                                }
                                                lines[idx] = draft.copy(
                                                    mode = nextMode,
                                                    unitsPerPkgText = restoredUnits,
                                                )
                                                emitFromLines()
                                            }
                                            .testTag("${testTagPrefix}_line_mode_chip_$idx"),
                                    ) {
                                        Surface(
                                            color = if (isReverseLine) semantic.primaryLight else MaterialTheme.colorScheme.surfaceContainerLow,
                                            shape = ErpTokens.ChipShape,
                                            border = BorderStroke(
                                                width = 0.75.dp,
                                                color = if (isReverseLine) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline,
                                            ),
                                            modifier = Modifier.heightIn(min = 28.dp),
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                            ) {
                                                Text(
                                                    text = if (isReverseLine) "Total÷Ctn" else "Wt×Ctn",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isReverseLine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Surface(
                                        color = if (lineActive) semantic.matchBg else MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f),
                                        shape = ErpTokens.ChipShape,
                                        modifier = Modifier.testTag("${testTagPrefix}_line_subtotal_$idx"),
                                    ) {
                                        Text(
                                            text = "= ${formatDisplayQty(lineTotal)} $displayUomTitle",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            color = if (lineActive) semantic.matchFg else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                        )
                                    }
                                    if (lines.size > 1) {
                                        IconButton(
                                            onClick = {
                                                lines.removeAt(idx)
                                                if (activeLineIndex >= lines.size) {
                                                    activeLineIndex = (lines.size - 1).coerceAtLeast(0)
                                                }
                                                emitFromLines()
                                            },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("${testTagPrefix}_remove_line_$idx"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = "Remove package line ${idx + 1}",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }

                            val countFieldLabel = when (draft.pkgType) {
                                "Pcs" -> "Pcs"
                                "Loose" -> "Qty"
                                else -> "${draft.pkgType}s"
                            }

                            if (draft.mode == PackageCalcMode.BY_TOTAL_WEIGHT) {
                                // Reverse / Average Weight Mode: [Total Weight / Qty] ÷ [Total Ctns / Drums] -> Avg: X / Ctn
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    CompactPackageDecimalField(
                                        value = draft.totalWeightText,
                                        label = "Total $displayUomTitle",
                                        placeholder = "0.000",
                                        onFocus = { activeLineIndex = idx },
                                        onValueChange = { raw ->
                                            sanitizeDecimalInput(raw, maxWholeDigits = 9, maxDecimals = 3)?.let { clean ->
                                                lines[idx] = lines[idx].copy(totalWeightText = clean)
                                                emitFromLines()
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1.15f)
                                            .testTag(totalWeightFieldTag),
                                    )
                                    Text(
                                        text = "÷",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    CompactPackageDecimalField(
                                        value = draft.pkgCountText,
                                        label = "Total $countFieldLabel",
                                        placeholder = "0",
                                        onFocus = { activeLineIndex = idx },
                                        onValueChange = { raw ->
                                            sanitizeDecimalInput(raw, maxWholeDigits = 9, maxDecimals = 3)?.let { clean ->
                                                lines[idx] = lines[idx].copy(pkgCountText = clean)
                                                emitFromLines()
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(0.95f)
                                            .testTag(countFieldTag),
                                    )
                                }

                                val avgValue = lineInput.averagePerPkg
                                Surface(
                                    color = if (avgValue != null) semantic.primaryLight else MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = ErpTokens.ChipShape,
                                    border = BorderStroke(
                                        width = 0.75.dp,
                                        color = if (avgValue != null) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline,
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("${testTagPrefix}_avg_badge_$idx"),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 9.dp, vertical = 5.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = if (avgValue != null) {
                                                "Avg: ${formatDisplayQty(avgValue)} / ${draft.pkgType}"
                                            } else {
                                                "Avg: — / ${draft.pkgType}"
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            color = if (avgValue != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "Counted: ${formatDisplayQty(lineTotal)} $displayUomTitle",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (lineActive) semantic.matchFg else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            } else {
                                // Standard Mode: [Qty/Type] × [No. of Types] + [Loose]
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    CompactPackageDecimalField(
                                        value = draft.unitsPerPkgText,
                                        label = "Qty/${draft.pkgType}",
                                        placeholder = if (idx == 0) formatQty(sanitizedDefaultUnits) else "0",
                                        onFocus = { activeLineIndex = idx },
                                        onValueChange = { raw ->
                                            sanitizeDecimalInput(raw, maxWholeDigits = 9, maxDecimals = 3)?.let { clean ->
                                                lines[idx] = lines[idx].copy(unitsPerPkgText = clean)
                                                emitFromLines()
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag(unitFieldTag),
                                    )
                                    Text(
                                        text = "×",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    CompactPackageDecimalField(
                                        value = draft.pkgCountText,
                                        label = countFieldLabel,
                                        placeholder = "0",
                                        onFocus = { activeLineIndex = idx },
                                        onValueChange = { raw ->
                                            sanitizeDecimalInput(raw, maxWholeDigits = 9, maxDecimals = 3)?.let { clean ->
                                                lines[idx] = lines[idx].copy(pkgCountText = clean)
                                                emitFromLines()
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag(countFieldTag),
                                    )
                                    Text(
                                        text = "+",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    CompactPackageDecimalField(
                                        value = draft.looseQtyText,
                                        label = "Loose",
                                        placeholder = "0",
                                        onFocus = { activeLineIndex = idx },
                                        onValueChange = { raw ->
                                            sanitizeDecimalInput(raw, maxWholeDigits = 9, maxDecimals = 3)?.let { clean ->
                                                lines[idx] = lines[idx].copy(looseQtyText = clean)
                                                emitFromLines()
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(0.85f)
                                            .testTag(looseFieldTag),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // + Add Line button directly underneath the lines
            OutlinedButton(
                onClick = {
                    val lastLine = lines.lastOrNull()
                    val lastType = lastLine?.pkgType ?: defaultType
                    val inheritedMode = lastLine?.mode ?: defaultCalcMode
                    val newId = nextLineId++
                    lines.add(
                        PackageCalcLineDraft(
                            id = newId,
                            pkgType = lastType,
                            mode = inheritedMode,
                            unitsPerPkgText = "",
                        )
                    )
                    activeLineIndex = lines.lastIndex
                },
                shape = ErpTokens.ButtonShape,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = ErpTokens.ButtonHeight)
                    .testTag("${testTagPrefix}_add_line_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Add Line (Different Carton / Avg Weight)",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (showFormulaBanner) {
                // Live Auto-Summed Grand Total Formula Banner
                Surface(
                    color = if (hasActiveCalculation) {
                        semantic.matchBg
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    shape = ErpTokens.ButtonShape,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (hasActiveCalculation) {
                            semantic.success.copy(alpha = 0.5f)
                        } else {
                            MaterialTheme.colorScheme.outline
                        },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("${testTagPrefix}_formula_banner"),
                ) {
                    if (activeInputs.size > 1) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            activeInputs.forEachIndexed { idx, line ->
                                val previewUom = if (line.mode == PackageCalcMode.BY_TOTAL_WEIGHT) displayUom else ""
                                Text(
                                    text = "Line ${idx + 1}: ${formatPackageLineShort(line, uom = previewUom, includeTotal = true)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = semantic.matchFg.copy(alpha = 0.9f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Grand Total (${activeInputs.size} lines)",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = semantic.matchFg,
                                )
                                Text(
                                    text = "${formatDisplayQty(grandTotal)} $displayUomTitle",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    color = semantic.matchFg,
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = if (hasActiveCalculation) "Total" else "Formula",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (hasActiveCalculation) {
                                    semantic.matchFg
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = singleLineBanner,
                                style = MaterialTheme.typography.titleSmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = if (hasActiveCalculation) {
                                    semantic.matchFg
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactPackageDecimalField(
    value: String,
    label: String,
    placeholder: String,
    onFocus: () -> Unit,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    val borderColor = if (isFocused) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.38f)
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(9.dp),
        border = BorderStroke(if (isFocused) 1.5.dp else 1.dp, borderColor),
        modifier = modifier.height(46.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 11.sp),
                color = if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = TextStyle(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                        ),
                        maxLines = 1,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    textStyle = TextStyle(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .onFocusChanged { state ->
                            isFocused = state.isFocused
                            if (state.isFocused) onFocus()
                        },
                )
            }
        }
    }
}

@Composable
private fun CalcModeTogglePill(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(8.dp),
        border = if (selected) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
        } else {
            null
        },
        modifier = modifier
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .semantics { role = Role.Tab },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

