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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.EmeraldSync
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.util.QuantityAndSortUtils.PACKAGE_TYPE_OPTIONS
import com.example.util.QuantityAndSortUtils.PackageLineInput
import com.example.util.QuantityAndSortUtils.calculateMultiLinePackageTotal
import com.example.util.QuantityAndSortUtils.defaultPackageTypeForUom
import com.example.util.QuantityAndSortUtils.formatDisplayQty
import com.example.util.QuantityAndSortUtils.formatMultiLinePackageBreakdownSummary
import com.example.util.QuantityAndSortUtils.formatPackageFormulaBanner
import com.example.util.QuantityAndSortUtils.formatPackageLineShort
import com.example.util.QuantityAndSortUtils.formatQty
import com.example.util.QuantityAndSortUtils.parseDecimalOrNull
import com.example.util.QuantityAndSortUtils.sanitizeDecimalInput

private data class PackageCalcLineDraft(
    val id: Int,
    val pkgType: String,
    val unitsPerPkgText: String,
    val pkgCountText: String = "",
    val looseQtyText: String = "",
) {
    fun toInput(): PackageLineInput = PackageLineInput(
        pkgType = pkgType,
        unitsPerPkg = parseDecimalOrNull(unitsPerPkgText) ?: 0.0,
        pkgCount = parseDecimalOrNull(pkgCountText) ?: 0.0,
        looseQty = parseDecimalOrNull(looseQtyText) ?: 0.0,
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
    val lines = remember(itemKey) {
        mutableStateListOf(
            PackageCalcLineDraft(
                id = 1,
                pkgType = defaultType,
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
        it.pkgCountText.isNotEmpty() || it.looseQtyText.isNotEmpty()
    }
    val grandTotal = if (hasActiveCalculation) {
        calculateMultiLinePackageTotal(activeInputs)
    } else {
        0.0
    }
    val safeActiveIndex = activeLineIndex.coerceIn(0, (lines.size - 1).coerceAtLeast(0))
    val activeChipType = lines.getOrNull(safeActiveIndex)?.pkgType ?: defaultType

    val displayUomTitle = remember(displayUom) {
        displayUom.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(java.util.Locale.US) else ch.toString()
        }
    }

    val singleLineBanner = if (activeInputs.size == 1) {
        val single = activeInputs.first()
        formatPackageFormulaBanner(
            unitsPerPkg = single.unitsPerPkg,
            pkgCount = single.pkgCount,
            pkgType = single.pkgType,
            looseQty = single.looseQty,
            uom = displayUom,
            total = single.lineTotal,
        )
    } else {
        val firstDraft = lines.firstOrNull()
        val uText = firstDraft?.unitsPerPkgText?.ifBlank { "1" } ?: "1"
        val tText = firstDraft?.pkgType ?: defaultType
        "($uText × 0 $tText) + 0 Loose = 0 $displayUom"
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (compact) 0.35f else 0.45f),
        shape = RoundedCornerShape(if (compact) 12.dp else 14.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (hasActiveCalculation) {
                EmeraldSync.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)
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

                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(
                            alpha = if (safeActiveIndex == idx) 0.96f else 0.82f,
                        ),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            width = 1.dp,
                            color = when {
                                lineActive -> EmeraldSync.copy(alpha = 0.45f)
                                safeActiveIndex == idx && lines.size > 1 -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                            },
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("${testTagPrefix}_line_$idx"),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            // Line meta bar: Line #, Type dropdown pill, Subtotal, Delete button
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "Line ${idx + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Box {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier
                                                .heightIn(min = 28.dp)
                                                .clickable {
                                                    activeLineIndex = idx
                                                    showTypeMenu = true
                                                }
                                                .testTag("${testTagPrefix}_line_type_$idx"),
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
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
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Surface(
                                        color = if (lineActive) EmeraldSoft else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                        shape = RoundedCornerShape(6.dp),
                                        modifier = Modifier.testTag("${testTagPrefix}_line_subtotal_$idx"),
                                    ) {
                                        Text(
                                            text = "= ${formatDisplayQty(lineTotal)} $displayUomTitle",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            color = if (lineActive) EmeraldSync else MaterialTheme.colorScheme.onSurfaceVariant,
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

                            // Compact 46.dp input row: [Qty/Type] × [No. of Types] + [Loose]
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
                                    label = when (draft.pkgType) {
                                        "Pcs" -> "Pcs"
                                        "Loose" -> "Qty"
                                        else -> "${draft.pkgType}s"
                                    },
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

            // + Add Line button directly underneath the lines
            OutlinedButton(
                onClick = {
                    val lastType = lines.lastOrNull()?.pkgType ?: defaultType
                    val newId = nextLineId++
                    lines.add(
                        PackageCalcLineDraft(
                            id = newId,
                            pkgType = lastType,
                            unitsPerPkgText = "",
                        )
                    )
                    activeLineIndex = lines.lastIndex
                },
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .testTag("${testTagPrefix}_add_line_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Add Line (Different Carton / Bag / Loose)",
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
                        EmeraldSoft
                    } else {
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.78f)
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (hasActiveCalculation) {
                            EmeraldSync.copy(alpha = 0.5f)
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)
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
                                Text(
                                    text = "Line ${idx + 1}: ${formatPackageLineShort(line, uom = "", includeTotal = true)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = EmeraldSync.copy(alpha = 0.9f),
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
                                    color = EmeraldSync,
                                )
                                Text(
                                    text = "${formatDisplayQty(grandTotal)} $displayUomTitle",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    color = EmeraldSync,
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
                                    EmeraldSync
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
                                    EmeraldSync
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
