package com.example.util

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs

object QuantityAndSortUtils {

    private const val MAX_QTY = 100_000_000.0
    private val TOKEN_REGEX = Regex("\\d+|\\D+")

    /**
     * Rounds a numeric quantity or variance to 3 decimal places and normalizes -0.0 to 0.0.
     */
    fun roundQty3(value: Double): Double {
        if (!value.isFinite()) return 0.0
        val rounded = Math.round(value * 1000.0) / 1000.0
        return if (abs(rounded) < 0.0005) 0.0 else rounded
    }

    /**
     * Returns true when a variance/value rounds cleanly to 0 within 3-decimal precision.
     */
    fun isZeroQty(value: Double): Boolean = abs(roundQty3(value)) < 0.0005

    /**
     * Formats quantities with up to 3 decimal places when fractional (e.g. 45.55, 12.375)
     * and clean whole numbers when .000 (e.g. 1000).
     */
    fun formatQty(value: Double): String {
        val rounded = roundQty3(value)
        if (abs(rounded) < 0.0005) return "0"
        return try {
            BigDecimal.valueOf(rounded)
                .stripTrailingZeros()
                .toPlainString()
        } catch (_: Exception) {
            rounded.toString()
        }
    }

    /**
     * Formats nullable variance values with explicit + / - prefix.
     */
    fun formatSignedQty(value: Double?): String {
        if (value == null) return "—"
        val rounded = roundQty3(value)
        return when {
            abs(rounded) < 0.0005 -> "0"
            rounded > 0.0 -> "+${formatQty(rounded)}"
            else -> "-${formatQty(-rounded)}"
        }
    }

    /**
     * Comma-formats read-only UI numbers with up to 3 decimals (e.g. 23,423,081 or 1,250.375)
     * without affecting TextField drafts or CSV numeric fields.
     */
    fun formatDisplayQty(value: Double): String {
        val rounded = roundQty3(value)
        if (abs(rounded) < 0.0005) return "0"
        return try {
            val symbols = DecimalFormatSymbols(Locale.US)
            val formatter = DecimalFormat("#,##0.###", symbols).apply {
                isGroupingUsed = true
                maximumFractionDigits = 3
                minimumFractionDigits = 0
            }
            formatter.format(BigDecimal.valueOf(rounded).stripTrailingZeros())
        } catch (_: Exception) {
            formatQty(rounded)
        }
    }

    /**
     * Comma-formats nullable variance values with explicit + / - prefix for read-only UI badges.
     */
    fun formatSignedDisplayQty(value: Double?): String {
        if (value == null) return "—"
        val rounded = roundQty3(value)
        return when {
            abs(rounded) < 0.0005 -> "0"
            rounded > 0.0 -> "+${formatDisplayQty(rounded)}"
            else -> "-${formatDisplayQty(-rounded)}"
        }
    }

    /**
     * Validates decimal keyboard input up to [maxWholeDigits] before '.' and [maxDecimals] after '.'.
     * Returns null if [raw] contains disallowed characters or exceeds bounds.
     */
    fun sanitizeDecimalInput(
        raw: String,
        maxWholeDigits: Int = 9,
        maxDecimals: Int = 3,
    ): String? {
        if (raw.isEmpty()) return ""
        var dotSeen = false
        val cleaned = StringBuilder()
        var wholeCount = 0
        var decimalCount = 0
        for (ch in raw) {
            when {
                ch.isDigit() -> {
                    if (!dotSeen) {
                        if (wholeCount >= maxWholeDigits) return null
                        wholeCount++
                    } else {
                        if (decimalCount >= maxDecimals) return null
                        decimalCount++
                    }
                    cleaned.append(ch)
                }
                ch == '.' -> {
                    if (dotSeen) return null
                    dotSeen = true
                    if (cleaned.isEmpty()) {
                        cleaned.append('0')
                        wholeCount = 1
                    }
                    cleaned.append('.')
                }
                else -> return null
            }
        }
        return cleaned.toString()
    }

    /**
     * Parses user-entered decimal text into a non-negative 3-decimal Double within Firestore limits.
     */
    fun parseDecimalOrNull(raw: String): Double? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == ".") return null
        val parsed = trimmed.toDoubleOrNull() ?: return null
        if (!parsed.isFinite() || parsed < 0.0 || parsed > MAX_QTY) return null
        return roundQty3(parsed)
    }

    /**
     * Natural alphanumeric comparator for SKUs such as AER00001, AER00002, ..., AER00010, SKU-2, SKU-10.
     * Case-insensitive for alphabetic chunks; numeric runs compared numerically without leading-zero drift.
     */
    fun compareNaturalSku(a: String, b: String): Int {
        val trimmedA = a.trim()
        val trimmedB = b.trim()
        if (trimmedA.isEmpty() && trimmedB.isEmpty()) return 0
        if (trimmedA.isEmpty()) return 1
        if (trimmedB.isEmpty()) return -1

        val tokensA = TOKEN_REGEX.findAll(trimmedA).map { it.value }.toList()
        val tokensB = TOKEN_REGEX.findAll(trimmedB).map { it.value }.toList()
        val limit = minOf(tokensA.size, tokensB.size)

        for (i in 0 until limit) {
            val partA = tokensA[i]
            val partB = tokensB[i]
            val isDigitsA = partA[0].isDigit()
            val isDigitsB = partB[0].isDigit()

            if (isDigitsA && isDigitsB) {
                val strippedA = partA.trimStart('0')
                val strippedB = partB.trimStart('0')
                val lenCmp = strippedA.length.compareTo(strippedB.length)
                if (lenCmp != 0) return lenCmp
                val valCmp = strippedA.compareTo(strippedB)
                if (valCmp != 0) return valCmp
                val rawLenCmp = partA.length.compareTo(partB.length)
                if (rawLenCmp != 0) return rawLenCmp
            } else {
                val cmp = partA.compareTo(partB, ignoreCase = true)
                if (cmp != 0) return cmp
            }
        }

        val countCmp = tokensA.size.compareTo(tokensB.size)
        if (countCmp != 0) return countCmp
        return trimmedA.compareTo(trimmedB, ignoreCase = true)
    }

    fun <T> naturalSkuComparator(
        skuSelector: (T) -> String,
        nameSelector: (T) -> String = { "" },
    ): Comparator<T> = Comparator { first, second ->
        val skuCmp = compareNaturalSku(skuSelector(first), skuSelector(second))
        if (skuCmp != 0) {
            skuCmp
        } else {
            nameSelector(first).compareTo(nameSelector(second), ignoreCase = true)
        }
    }

    private val ISO_DATE_FORMAT_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")

    /**
     * Strictly validates YYYY-MM-DD dates (rejecting invalid months/days like 2026-02-30 or 2026-13-01).
     */
    fun isValidIsoDate(raw: String): Boolean {
        val trimmed = raw.trim()
        if (!ISO_DATE_FORMAT_REGEX.matches(trimmed)) return false
        return try {
            val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
                isLenient = false
            }
            sdf.parse(trimmed) != null
        } catch (_: Exception) {
            false
        }
    }

    fun isoDateToUtcMillis(isoDate: String): Long? {
        val trimmed = isoDate.trim()
        if (!isValidIsoDate(trimmed)) return null
        return try {
            val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
                isLenient = false
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }
            sdf.parse(trimmed)?.time
        } catch (_: Exception) {
            null
        }
    }

    fun utcMillisToIsoDate(utcMillis: Long): String {
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }
        return sdf.format(java.util.Date(utcMillis))
    }

    val PACKAGE_TYPE_OPTIONS = listOf("Ctn", "Bag", "Drum", "Bundle", "Box", "Roll", "Pallet", "Loose", "Pcs")

    enum class PackageCalcMode {
        BY_UNIT_WEIGHT,
        BY_TOTAL_WEIGHT,
    }

    data class PackageLineInput(
        val pkgType: String,
        val unitsPerPkg: Double = 0.0,
        val pkgCount: Double = 0.0,
        val looseQty: Double = 0.0,
        val mode: PackageCalcMode = PackageCalcMode.BY_UNIT_WEIGHT,
        val totalWeightQty: Double = 0.0,
    ) {
        val averagePerPkg: Double?
            get() = if (mode == PackageCalcMode.BY_TOTAL_WEIGHT) {
                calculateAverageWeightPerPkg(totalWeightQty, pkgCount)
            } else {
                null
            }

        val lineTotal: Double
            get() = when (mode) {
                PackageCalcMode.BY_UNIT_WEIGHT -> calculatePackageTotal(unitsPerPkg, pkgCount, looseQty)
                PackageCalcMode.BY_TOTAL_WEIGHT -> {
                    val safeTotal = if (totalWeightQty.isFinite() && totalWeightQty > 0.0) totalWeightQty else 0.0
                    roundQty3(safeTotal.coerceIn(0.0, MAX_QTY))
                }
            }

        val isActive: Boolean
            get() = when (mode) {
                PackageCalcMode.BY_UNIT_WEIGHT ->
                    (pkgCount.isFinite() && pkgCount > 0.0 && unitsPerPkg.isFinite() && unitsPerPkg > 0.0) ||
                        (looseQty.isFinite() && looseQty > 0.0)
                PackageCalcMode.BY_TOTAL_WEIGHT ->
                    totalWeightQty.isFinite() && totalWeightQty > 0.0
            }
    }

    fun defaultPackageTypeForUom(uom: String, qtyOfPkg: Double = 1.0): String {
        val normalized = uom.trim().lowercase()
        return when {
            normalized.contains("drum") -> "Drum"
            normalized.contains("bag") -> "Bag"
            normalized.contains("bundle") || normalized.contains("bdl") -> "Bundle"
            normalized.contains("roll") -> "Roll"
            normalized.contains("box") -> "Box"
            normalized.contains("pallet") || normalized.contains("plt") -> "Pallet"
            normalized.contains("ctn") || normalized.contains("carton") -> "Ctn"
            normalized.contains("liter") || normalized.contains("litre") -> if (qtyOfPkg > 1.0) "Drum" else "Pcs"
            normalized == "kg" || normalized == "kgs" -> if (qtyOfPkg > 1.0) "Bag" else "Pcs"
            qtyOfPkg > 1.0 -> "Ctn"
            else -> "Pcs"
        }
    }

    fun calculatePackageTotal(
        unitsPerPkg: Double,
        pkgCount: Double,
        looseQty: Double = 0.0,
    ): Double {
        val safeUnits = if (unitsPerPkg.isFinite() && unitsPerPkg > 0.0) unitsPerPkg else 0.0
        val safeCount = if (pkgCount.isFinite() && pkgCount > 0.0) pkgCount else 0.0
        val safeLoose = if (looseQty.isFinite() && looseQty > 0.0) looseQty else 0.0
        return roundQty3(((safeUnits * safeCount) + safeLoose).coerceIn(0.0, MAX_QTY))
    }

    /**
     * Reverse / Average Weight calculation (Total Weight ÷ Total Ctns/Drums),
     * rounded Half-Up to 3 decimal places using BigDecimal for exact decimal accuracy
     * (e.g., 487.55 ÷ 20 = 24.378).
     */
    fun calculateAverageWeightPerPkg(
        totalWeightQty: Double,
        pkgCount: Double,
    ): Double? {
        if (!totalWeightQty.isFinite() || totalWeightQty <= 0.0) return null
        if (!pkgCount.isFinite() || pkgCount <= 0.0) return null
        return try {
            val avg = BigDecimal.valueOf(totalWeightQty)
                .divide(BigDecimal.valueOf(pkgCount), 3, RoundingMode.HALF_UP)
                .toDouble()
            roundQty3(avg.coerceIn(0.0, MAX_QTY))
        } catch (_: Exception) {
            roundQty3((totalWeightQty / pkgCount).coerceIn(0.0, MAX_QTY))
        }
    }

    fun calculateMultiLinePackageTotal(lines: List<PackageLineInput>): Double {
        val sum = lines.sumOf { it.lineTotal }
        return roundQty3(sum.coerceIn(0.0, MAX_QTY))
    }

    private fun pkgTypeLabel(pkgType: String, count: Double): String {
        val clean = pkgType.trim().ifBlank { "Ctn" }
        val singular = abs(roundQty3(count) - 1.0) < 0.0005
        return when (clean) {
            "Ctn" -> "Ctn"
            "Bag" -> if (singular) "Bag" else "Bags"
            "Drum" -> if (singular) "Drum" else "Drums"
            "Bundle" -> if (singular) "Bundle" else "Bundles"
            "Box" -> if (singular) "Box" else "Boxes"
            "Roll" -> if (singular) "Roll" else "Rolls"
            "Pallet" -> if (singular) "Pallet" else "Pallets"
            "Loose" -> "Loose"
            else -> clean
        }
    }

    private fun displayUomTitle(uom: String): String {
        val trimmed = uom.trim().ifBlank { "pcs" }
        return trimmed.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(java.util.Locale.US) else ch.toString()
        }
    }

    /**
     * Formats persisted package breakdown for Count History and CSV export:
     * e.g. "2 Ctn × 300 = 600 pcs" or "4 Drums × 25.5 + 10 = 112 kg"
     */
    fun formatPackageBreakdownSummary(
        pkgCount: Double,
        pkgType: String,
        unitsPerPkg: Double,
        looseQty: Double,
        uom: String,
        total: Double = calculatePackageTotal(unitsPerPkg, pkgCount, looseQty),
    ): String {
        val safeCount = roundQty3(pkgCount.coerceAtLeast(0.0))
        val safeUnits = roundQty3(unitsPerPkg.coerceAtLeast(0.0))
        val safeLoose = roundQty3(looseQty.coerceAtLeast(0.0))
        val safeTotal = roundQty3(total.coerceAtLeast(0.0))
        val cleanUom = uom.trim()
        val uomSuffix = if (cleanUom.isNotEmpty()) " $cleanUom" else ""
        if (safeCount <= 0.0 && safeLoose <= 0.0) return ""
        if (safeCount <= 0.0 || safeUnits <= 0.0) {
            return "${formatQty(safeTotal)}$uomSuffix (Loose)"
        }
        val typeText = pkgType.trim().ifBlank { "Ctn" }
        val loosePart = if (safeLoose > 0.0) " + ${formatQty(safeLoose)}" else ""
        return "${formatQty(safeCount)} $typeText × ${formatQty(safeUnits)}$loosePart = ${formatQty(safeTotal)}$uomSuffix"
    }

    /**
     * Formats reverse-weight line summary for Count History and CSV export:
     * e.g. "487.55 kg / 20 Ctn (Avg 24.378)"
     */
    fun formatReverseWeightBreakdownSummary(
        totalWeightQty: Double,
        pkgCount: Double,
        pkgType: String,
        uom: String,
    ): String {
        val safeTotal = roundQty3(totalWeightQty.coerceAtLeast(0.0))
        if (safeTotal <= 0.0) return ""
        val safeCount = roundQty3(pkgCount.coerceAtLeast(0.0))
        val cleanUom = uom.trim()
        val uomSuffix = if (cleanUom.isNotEmpty()) " $cleanUom" else ""
        val avg = calculateAverageWeightPerPkg(safeTotal, safeCount)
        if (safeCount <= 0.0 || avg == null) {
            return "${formatQty(safeTotal)}$uomSuffix"
        }
        val typeText = pkgType.trim().ifBlank { "Ctn" }
        return "${formatQty(safeTotal)}$uomSuffix / ${formatQty(safeCount)} $typeText (Avg ${formatQty(avg)})"
    }

    /**
     * Formats a single multi-line package entry concisely,
     * e.g. "300 × 2 Ctn = 600" or "487.55 kg / 20 Ctn (Avg 24.378)".
     */
    fun formatPackageLineShort(line: PackageLineInput, uom: String = "", includeTotal: Boolean = true): String {
        if (line.mode == PackageCalcMode.BY_TOTAL_WEIGHT) {
            return formatReverseWeightBreakdownSummary(
                totalWeightQty = line.totalWeightQty,
                pkgCount = line.pkgCount,
                pkgType = line.pkgType,
                uom = uom,
            )
        }
        val safeCount = roundQty3(line.pkgCount.coerceAtLeast(0.0))
        val safeUnits = roundQty3(line.unitsPerPkg.coerceAtLeast(0.0))
        val safeLoose = roundQty3(line.looseQty.coerceAtLeast(0.0))
        val safeTotal = line.lineTotal
        if (safeCount <= 0.0 && safeLoose <= 0.0) return ""
        val cleanUom = uom.trim()
        val uomSuffix = if (cleanUom.isNotEmpty()) " $cleanUom" else ""
        if (safeCount <= 0.0 || safeUnits <= 0.0) {
            return if (includeTotal) "${formatQty(safeTotal)} Loose = ${formatQty(safeTotal)}$uomSuffix" else "${formatQty(safeTotal)} Loose"
        }
        val typeText = line.pkgType.trim().ifBlank { "Ctn" }
        val loosePart = if (safeLoose > 0.0) " + ${formatQty(safeLoose)}" else ""
        val expr = "${formatQty(safeUnits)} × ${formatQty(safeCount)} $typeText$loosePart"
        return if (includeTotal) "$expr = ${formatQty(safeTotal)}$uomSuffix" else expr
    }

    /**
     * Formats single or multi-line package breakdowns for Count History & CSV Export while keeping
     * the persisted string cleanly within Firestore's [maxChars] limit (preserving the Grand Total).
     */
    fun formatMultiLinePackageBreakdownSummary(
        lines: List<PackageLineInput>,
        uom: String,
        maxChars: Int = 300,
    ): String {
        val activeLines = lines.filter { it.isActive }
        if (activeLines.isEmpty()) return ""
        if (activeLines.size == 1) {
            val single = activeLines.first()
            if (single.mode == PackageCalcMode.BY_TOTAL_WEIGHT) {
                return formatReverseWeightBreakdownSummary(
                    totalWeightQty = single.totalWeightQty,
                    pkgCount = single.pkgCount,
                    pkgType = single.pkgType,
                    uom = uom,
                ).take(maxChars)
            }
            return formatPackageBreakdownSummary(
                pkgCount = single.pkgCount,
                pkgType = single.pkgType,
                unitsPerPkg = single.unitsPerPkg,
                looseQty = single.looseQty,
                uom = uom,
                total = single.lineTotal,
            ).take(maxChars)
        }
        val cleanUom = uom.trim()
        val uomSuffix = if (cleanUom.isNotEmpty()) " $cleanUom" else ""
        val grandTotal = calculateMultiLinePackageTotal(activeLines)
        val totalSuffix = " => Total ${formatQty(grandTotal)}$uomSuffix"
        val fullParts = activeLines.map { formatPackageLineShort(it, uom = "", includeTotal = true) }
        val fullJoined = fullParts.joinToString(" | ") + totalSuffix
        if (fullJoined.length <= maxChars) return fullJoined

        val compactParts = activeLines.map { line ->
            if (line.mode == PackageCalcMode.BY_TOTAL_WEIGHT) {
                val safeTotal = roundQty3(line.totalWeightQty.coerceAtLeast(0.0))
                val safeCount = roundQty3(line.pkgCount.coerceAtLeast(0.0))
                val avg = calculateAverageWeightPerPkg(safeTotal, safeCount)
                val typeText = line.pkgType.trim().ifBlank { "Ctn" }
                if (safeCount > 0.0 && avg != null) {
                    "${formatQty(safeTotal)}/${formatQty(safeCount)}$typeText(Avg${formatQty(avg)})"
                } else {
                    formatQty(safeTotal)
                }
            } else {
                val safeCount = roundQty3(line.pkgCount.coerceAtLeast(0.0))
                val safeUnits = roundQty3(line.unitsPerPkg.coerceAtLeast(0.0))
                val safeLoose = roundQty3(line.looseQty.coerceAtLeast(0.0))
                if (safeCount <= 0.0 || safeUnits <= 0.0) {
                    "${formatQty(line.lineTotal)} Loose"
                } else {
                    val typeText = line.pkgType.trim().ifBlank { "Ctn" }
                    val loosePart = if (safeLoose > 0.0) "+${formatQty(safeLoose)}" else ""
                    "${formatQty(safeUnits)}×${formatQty(safeCount)}$typeText$loosePart=${formatQty(line.lineTotal)}"
                }
            }
        }
        val compactJoined = compactParts.joinToString(" + ") + totalSuffix
        if (compactJoined.length <= maxChars) return compactJoined

        val availableForParts = (maxChars - totalSuffix.length - 4).coerceAtLeast(16)
        val builder = StringBuilder()
        for (part in compactParts) {
            val next = if (builder.isEmpty()) part else " + $part"
            if (builder.length + next.length <= availableForParts) {
                builder.append(next)
            } else {
                break
            }
        }
        if (builder.isEmpty()) {
            return totalSuffix.trim().take(maxChars)
        }
        return "$builder …$totalSuffix".take(maxChars)
    }

    /**
     * Formats the live calculator formula banner:
     * e.g. "300 × 2 Ctn = 600 Pcs" or "25.5 × 4 Drums + 10 = 112 Kg"
     */
    fun formatPackageFormulaBanner(
        unitsPerPkg: Double,
        pkgCount: Double,
        pkgType: String,
        looseQty: Double,
        uom: String,
        total: Double = calculatePackageTotal(unitsPerPkg, pkgCount, looseQty),
    ): String {
        val safeCount = roundQty3(pkgCount.coerceAtLeast(0.0))
        val safeUnits = roundQty3(unitsPerPkg.coerceAtLeast(0.0))
        val safeLoose = roundQty3(looseQty.coerceAtLeast(0.0))
        val safeTotal = roundQty3(total.coerceAtLeast(0.0))
        val unitLabel = displayUomTitle(uom)
        val pkgLabel = pkgTypeLabel(pkgType, safeCount)
        val loosePart = if (safeLoose > 0.0) " + ${formatQty(safeLoose)}" else ""
        return "${formatQty(safeUnits)} × ${formatQty(safeCount)} $pkgLabel$loosePart = ${formatQty(safeTotal)} $unitLabel"
    }

    /**
     * Formats the live reverse-weight calculator formula banner:
     * e.g. "487.55 Kg ÷ 20 Ctn = Avg 24.378 / Ctn"
     */
    fun formatReverseWeightFormulaBanner(
        totalWeightQty: Double,
        pkgCount: Double,
        pkgType: String,
        uom: String,
    ): String {
        val safeTotal = roundQty3(totalWeightQty.coerceAtLeast(0.0))
        val safeCount = roundQty3(pkgCount.coerceAtLeast(0.0))
        val unitLabel = displayUomTitle(uom)
        val typeText = pkgType.trim().ifBlank { "Ctn" }
        val avg = calculateAverageWeightPerPkg(safeTotal, safeCount)
        return if (safeCount > 0.0 && avg != null) {
            "${formatQty(safeTotal)} $unitLabel ÷ ${formatQty(safeCount)} $typeText = Avg ${formatQty(avg)} / $typeText"
        } else {
            "${formatQty(safeTotal)} $unitLabel (Enter $typeText for Avg)"
        }
    }

    data class ParsedPackageCount(
        val pkgCount: Double,
        val pkgType: String,
    )

    data class AggregateAverageSummary(
        val entryCount: Int,
        val totalQty: Double,
        val avgPerEntry: Double?,
        val totalPkgCount: Double,
        val packagedQtyTotal: Double,
        val pkgTypeLabel: String,
        val avgWeightPerPkg: Double?,
    )

    private val REVERSE_PKG_COUNT_REGEX = Regex(
        """/\s*([0-9]+(?:\.[0-9]+)?)\s*([A-Za-z]+)\s*\(\s*Avg""",
        RegexOption.IGNORE_CASE,
    )
    private val LEADING_PKG_COUNT_REGEX = Regex(
        """^\s*([0-9]+(?:\.[0-9]+)?)\s*([A-Za-z]+)\s*[×xX]""",
    )
    private val TRAILING_PKG_COUNT_REGEX = Regex(
        """[×xX]\s*([0-9]+(?:\.[0-9]+)?)\s*([A-Za-z]+)""",
    )

    private fun singularizePkgType(rawType: String): String {
        val trimmed = rawType.trim()
        return when (trimmed.lowercase(Locale.US)) {
            "ctn", "ctns", "carton", "cartons" -> "Ctn"
            "bag", "bags" -> "Bag"
            "drum", "drums" -> "Drum"
            "bundle", "bundles", "bdl", "bdls" -> "Bundle"
            "box", "boxes" -> "Box"
            "roll", "rolls" -> "Roll"
            "pallet", "pallets", "plt", "plts" -> "Pallet"
            "pcs", "pc" -> "Pcs"
            "loose" -> "Loose"
            else -> trimmed.ifBlank { "Pkg" }
        }
    }

    /**
     * Extracts total package/carton count and normalized package type from a persisted
     * single-line or multi-line [packageSummary] string (supporting both standard multiplier
     * and reverse-weight formats). Returns null when blank, loose-only, or ellipsis-truncated.
     */
    fun extractPackageCountAndType(packageSummary: String): ParsedPackageCount? {
        val trimmed = packageSummary.trim()
        if (trimmed.isEmpty() || trimmed.contains('…')) return null

        var sumCount = 0.0
        val normalizedTypes = LinkedHashSet<String>(4)

        val chunks = trimmed.split(" | ")
        for (chunk in chunks) {
            val withoutTotal = chunk.substringBefore("=> Total").trim()
            if (withoutTotal.isEmpty()) continue
            val subParts = withoutTotal.split(" + ")
            for (rawPart in subParts) {
                val part = rawPart.trim()
                if (part.isEmpty()) continue
                val match = REVERSE_PKG_COUNT_REGEX.find(part)
                    ?: LEADING_PKG_COUNT_REGEX.find(part)
                    ?: TRAILING_PKG_COUNT_REGEX.find(part)
                    ?: continue
                val count = match.groupValues[1].toDoubleOrNull() ?: continue
                val singular = singularizePkgType(match.groupValues[2])
                if (!count.isFinite() || count <= 0.0 || singular == "Loose") continue
                sumCount += count
                normalizedTypes.add(singular)
            }
        }

        val roundedCount = roundQty3(sumCount.coerceIn(0.0, MAX_QTY))
        if (roundedCount <= 0.0) return null
        val label = when {
            normalizedTypes.size == 1 -> pkgTypeLabel(normalizedTypes.first(), roundedCount)
            else -> if (abs(roundedCount - 1.0) < 0.0005) "Pkg" else "Pkgs"
        }
        return ParsedPackageCount(
            pkgCount = roundedCount,
            pkgType = label,
        )
    }

    /**
     * Computes aggregate sum, average qty per entry (location/batch), and combined package-based
     * average weight (Total Qty ÷ Total Ctns/Pkgs) across a list of (quantity, packageSummary) pairs.
     */
    fun computeAggregateAverageSummary(
        entries: List<Pair<Double, String>>,
    ): AggregateAverageSummary {
        if (entries.isEmpty()) {
            return AggregateAverageSummary(
                entryCount = 0,
                totalQty = 0.0,
                avgPerEntry = null,
                totalPkgCount = 0.0,
                packagedQtyTotal = 0.0,
                pkgTypeLabel = "Ctn",
                avgWeightPerPkg = null,
            )
        }
        val safeTotalQty = roundQty3(
            entries.sumOf { (qty, _) ->
                if (qty.isFinite() && qty > 0.0) qty else 0.0
            }.coerceIn(0.0, MAX_QTY),
        )
        val avgPerEntry = if (safeTotalQty > 0.0) {
            calculateAverageWeightPerPkg(safeTotalQty, entries.size.toDouble())
        } else {
            0.0
        }

        var sumPkgCount = 0.0
        var sumPackagedQty = 0.0
        val singularPkgTypes = LinkedHashSet<String>(4)
        for ((qty, summary) in entries) {
            val safeQty = if (qty.isFinite() && qty > 0.0) qty else 0.0
            val parsed = extractPackageCountAndType(summary)
            if (parsed != null && parsed.pkgCount > 0.0) {
                sumPkgCount += parsed.pkgCount
                sumPackagedQty += safeQty
                singularPkgTypes.add(singularizePkgType(parsed.pkgType))
            }
        }
        val roundedPkgCount = roundQty3(sumPkgCount.coerceIn(0.0, MAX_QTY))
        val roundedPackagedQty = roundQty3(sumPackagedQty.coerceIn(0.0, MAX_QTY))
        val resolvedPkgLabel = when {
            roundedPkgCount <= 0.0 -> "Ctn"
            singularPkgTypes.size == 1 -> pkgTypeLabel(singularPkgTypes.first(), roundedPkgCount)
            else -> if (abs(roundedPkgCount - 1.0) < 0.0005) "Pkg" else "Pkgs"
        }
        val avgWeightPerPkg = if (roundedPkgCount > 0.0 && roundedPackagedQty > 0.0) {
            calculateAverageWeightPerPkg(roundedPackagedQty, roundedPkgCount)
        } else {
            null
        }
        return AggregateAverageSummary(
            entryCount = entries.size,
            totalQty = safeTotalQty,
            avgPerEntry = avgPerEntry,
            totalPkgCount = roundedPkgCount,
            packagedQtyTotal = roundedPackagedQty,
            pkgTypeLabel = resolvedPkgLabel,
            avgWeightPerPkg = avgWeightPerPkg,
        )
    }

    val PREDEFINED_FACILITY_LOCATIONS: List<String> = listOf(
        "Dock",
        "E-Block",
        "A-Block",
        "B-Block",
        "G-4",
        "G-5",
        "G-1",
        "G-2",
        "G-3",
        "G-6",
        "G-7",
        "G-8",
        "G-9",
        "D-1",
        "D-2",
        "D-3",
        "D-4",
        "C-4",
        "C-3",
        "C-2",
        "C-1",
        "F-Block",
        "Supplier/Return",
        "Chemical Store",
        "Insect factory",
    )

    /**
     * Returns the canonical 25 facility locations in facility order, followed by any
     * non-blank custom/legacy locations not already present (case-insensitive).
     */
    fun mergeFacilityLocations(dynamicLocations: Iterable<String>): List<String> {
        val seenLower = HashSet<String>(PREDEFINED_FACILITY_LOCATIONS.size + 8)
        val result = ArrayList<String>(PREDEFINED_FACILITY_LOCATIONS.size + 8)
        PREDEFINED_FACILITY_LOCATIONS.forEach { loc ->
            if (seenLower.add(loc.lowercase(Locale.US))) {
                result.add(loc)
            }
        }
        dynamicLocations
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
            .forEach { custom ->
                if (seenLower.add(custom.lowercase(Locale.US))) {
                    result.add(custom)
                }
            }
        return result
    }
}
