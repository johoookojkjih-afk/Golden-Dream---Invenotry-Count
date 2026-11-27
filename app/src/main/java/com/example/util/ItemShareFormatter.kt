package com.example.util

import com.example.data.model.BatchExpiryStatus
import com.example.data.model.CountVarianceStatus
import com.example.data.model.InventoryItem
import com.example.data.model.MessageTagPriority
import com.example.data.model.StockBatch
import com.example.util.QuantityAndSortUtils.formatQty
import com.example.util.QuantityAndSortUtils.formatSignedQty
import com.example.util.QuantityAndSortUtils.roundQty3
import java.text.SimpleDateFormat
import java.util.Locale

object ItemShareFormatter {

    fun suggestShareTagPriority(
        item: InventoryItem,
        batches: List<StockBatch>,
        blindCountMode: Boolean = false,
    ): MessageTagPriority {
        val maskSystemBalance = blindCountMode && !item.isCounted
        if (!maskSystemBalance && item.varianceStatus == CountVarianceStatus.SHORTAGE) {
            return MessageTagPriority.SHORTAGE_ALERT
        }
        if (batches.any {
                it.expiryStatus == BatchExpiryStatus.EXPIRED ||
                    it.expiryStatus == BatchExpiryStatus.EXPIRING_SOON
            }
        ) {
            return MessageTagPriority.EXPIRY_WARNING
        }
        return MessageTagPriority.NOTE
    }

    fun buildExternalShareText(
        item: InventoryItem,
        batches: List<StockBatch>,
        workspaceName: String = "",
        blindCountMode: Boolean = false,
        countedAtFormatted: String? = null,
    ): String {
        val maskSystemBalance = blindCountMode && !item.isCounted
        val uom = item.uom.trim().ifBlank { "pcs" }
        val categoryLabel = listOf(
            item.category.trim().ifBlank { "General" },
            item.subCategory.trim(),
        ).filter { it.isNotBlank() }.joinToString(" / ")

        val countedAtText = countedAtFormatted ?: formatLastCountedTime(item)
        val warehouseEntries = computeWarehouseEntries(item, batches)
        val varianceLabel = when {
            maskSystemBalance -> "Hidden (Blind Mode)"
            !item.isCounted -> "Pending Count"
            item.varianceStatus == CountVarianceStatus.MATCH -> "Match (0)"
            item.varianceStatus == CountVarianceStatus.SHORTAGE ->
                "Short (${formatSignedQty(item.countVariance)} $uom)"
            item.varianceStatus == CountVarianceStatus.OVERAGE ->
                "Extra (${formatSignedQty(item.countVariance)} $uom)"
            else -> "Pending Count"
        }

        val sb = StringBuilder()
        // Header
        sb.appendLine("${item.name.ifBlank { "Unnamed Item" }} (${item.sku.ifBlank { "NO-SKU" }})")
        sb.appendLine("Category: $categoryLabel · Class ${item.resolvedAbcClass.code} (${item.resolvedAbcClass.cadenceLabel})")
        sb.appendLine("UOM: $uom · Package Size: ${formatQty(item.qtyOfPkg)} $uom/pkg")
        sb.appendLine()

        // Stock Summary
        sb.appendLine("STOCK SUMMARY")
        sb.appendLine("• ERP Closing Balance: ${if (maskSystemBalance) "Hidden (Blind Mode)" else "${formatQty(item.inStockQty)} $uom"}")
        sb.appendLine(
            "• Total Physical Count: ${item.physicalCountQty?.let { "${formatQty(it)} $uom" } ?: "Uncounted"}"
        )
        if (item.isCounted) {
            val goodQty = item.effectiveGoodCountQty ?: item.physicalCountQty ?: 0.0
            val damagedQty = item.effectiveDamagedCountQty ?: 0.0
            sb.appendLine("• Good Usable Qty: ${formatQty(goodQty)} $uom")
            sb.appendLine("• Damaged / Hold Qty: ${formatQty(damagedQty)} $uom")
        } else {
            sb.appendLine("• Good Usable Qty: —")
            sb.appendLine("• Damaged / Hold Qty: —")
        }
        sb.appendLine("• Variance: $varianceLabel")
        if (item.packageSummary.isNotBlank()) {
            sb.appendLine("• Package Breakdown: ${item.packageSummary}")
        }
        sb.appendLine()

        // Warehouse & Location Breakdown
        sb.appendLine("WAREHOUSE & LOCATION BREAKDOWN")
        if (warehouseEntries.isNotEmpty()) {
            warehouseEntries.forEach { (whName, qty) ->
                sb.appendLine("• Warehouse — $whName: ${formatQty(qty)} $uom")
            }
        } else {
            val primaryWh = item.warehouseName.trim().ifBlank { "Unassigned Warehouse" }
            val qtyText = if (maskSystemBalance) "Hidden (Blind Mode)" else "${formatQty(item.inStockQty)} $uom"
            sb.appendLine("• Primary Warehouse — $primaryWh: $qtyText")
        }
        if (item.locationCounts.isNotEmpty()) {
            item.locationCounts.forEach { loc ->
                val locWh = loc.warehouseName.trim().takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                val locUom = loc.uom.trim().ifBlank { uom }
                val pkgPart = loc.packageSummary.trim().takeIf { it.isNotBlank() }?.let { " [$it]" }.orEmpty()
                sb.appendLine("• Location — ${loc.locationName}$locWh: ${formatQty(loc.quantity)} $locUom$pkgPart")
            }
        } else if (item.location.isNotBlank()) {
            sb.appendLine("• Primary Bin/Location: ${item.location.trim()}")
        }
        sb.appendLine()

        // Batch / Lot Breakdown
        sb.appendLine("BATCH / LOT BREAKDOWN (${batches.size})")
        if (batches.isEmpty()) {
            sb.appendLine("• No active batches/lots recorded.")
        } else {
            batches.forEach { lot ->
                val lotUom = lot.uom.trim().ifBlank { uom }
                val whPart = lot.warehouseName.trim().takeIf { it.isNotBlank() }?.let { " · WH: $it" }.orEmpty()
                val rcvdPart = lot.receivedDate.trim().takeIf { it.isNotBlank() }?.let { " · Rcvd: $it" }.orEmpty()
                val mfgPart = lot.manufactureDate.trim().takeIf { it.isNotBlank() }?.let { " · Mfg: $it" }.orEmpty()
                val expPart = lot.expiryDate.trim().takeIf { it.isNotBlank() }?.let { " · Exp: $it" } ?: " · No Expiry"
                val pkgPart = lot.packageSummary.trim().takeIf { it.isNotBlank() }?.let { " · Pkg: $it" }.orEmpty()
                val notePart = lot.notes.trim().takeIf { it.isNotBlank() }?.let { " · Note: $it" }.orEmpty()
                sb.appendLine(
                    "• Lot ${lot.batchNumber}: ${formatQty(lot.quantity)} $lotUom (${lot.expiryStatus.label})$whPart$rcvdPart$mfgPart$expPart$pkgPart$notePart"
                )
            }
        }
        sb.appendLine()

        // Audit Footer
        sb.appendLine("AUDIT FOOTER")
        sb.appendLine("• Counted By: ${item.countedByName.trim().ifBlank { "Not yet counted" }}")
        sb.appendLine("• Last Counted: $countedAtText")
        sb.append("• Workspace: ${workspaceName.trim().ifBlank { "Markhor ERP" }}")

        return sb.toString().trim()
    }

    fun buildTeamChatShareText(
        item: InventoryItem,
        batches: List<StockBatch>,
        workspaceName: String = "",
        blindCountMode: Boolean = false,
        countedAtFormatted: String? = null,
        maxChars: Int = 1000,
    ): String {
        val full = buildExternalShareText(
            item = item,
            batches = batches,
            workspaceName = workspaceName,
            blindCountMode = blindCountMode,
            countedAtFormatted = countedAtFormatted,
        )
        if (full.length <= maxChars) return full

        // Compact fallback preserving Header, Stock Summary, Footer, and bounded Breakdown rows
        val maskSystemBalance = blindCountMode && !item.isCounted
        val uom = item.uom.trim().ifBlank { "pcs" }
        val countedAtText = countedAtFormatted ?: formatLastCountedTime(item)
        val varianceLabel = when {
            maskSystemBalance -> "Blind"
            !item.isCounted -> "Pending"
            item.varianceStatus == CountVarianceStatus.MATCH -> "Match (0)"
            item.varianceStatus == CountVarianceStatus.SHORTAGE -> "Short (${formatSignedQty(item.countVariance)})"
            item.varianceStatus == CountVarianceStatus.OVERAGE -> "Extra (${formatSignedQty(item.countVariance)})"
            else -> "Pending"
        }

        val headerAndSummary = buildString {
            appendLine("${item.name.ifBlank { "Unnamed" }} (${item.sku}) · ${item.category.ifBlank { "General" }} · $uom (${formatQty(item.qtyOfPkg)}/pkg)")
            appendLine(
                "ERP: ${if (maskSystemBalance) "Hidden" else "${formatQty(item.inStockQty)} $uom"} | " +
                    "Count: ${item.physicalCountQty?.let { "${formatQty(it)} $uom" } ?: "Uncounted"} | " +
                    "Var: $varianceLabel"
            )
            if (item.isCounted) {
                appendLine(
                    "Good: ${formatQty(item.effectiveGoodCountQty ?: 0.0)} $uom | " +
                        "Damaged: ${formatQty(item.effectiveDamagedCountQty ?: 0.0)} $uom"
                )
            }
            if (item.packageSummary.isNotBlank()) {
                appendLine("Pkg: ${item.packageSummary.take(120)}")
            }
        }

        val footer = buildString {
            append("By ${item.countedByName.ifBlank { "Unassigned" }} · $countedAtText · ${workspaceName.ifBlank { "Markhor ERP" }}")
        }

        val middleBudget = (maxChars - headerAndSummary.length - footer.length - 8).coerceAtLeast(0)
        val middleLines = buildList {
            if (item.locationCounts.isNotEmpty()) {
                item.locationCounts.forEach { loc ->
                    add("Loc ${loc.locationName}: ${formatQty(loc.quantity)} ${loc.uom.ifBlank { uom }}")
                }
            } else if (item.warehouseName.isNotBlank()) {
                add("WH ${item.warehouseName}: ${if (maskSystemBalance) "Hidden" else "${formatQty(item.inStockQty)} $uom"}")
            }
            batches.forEach { lot ->
                val exp = lot.expiryDate.ifBlank { "No Exp" }
                add("Lot ${lot.batchNumber}: ${formatQty(lot.quantity)} ${lot.uom.ifBlank { uom }} (Exp: $exp)")
            }
        }

        val middleSb = StringBuilder()
        var omitted = 0
        for ((idx, line) in middleLines.withIndex()) {
            val candidate = if (middleSb.isEmpty()) line else "\n$line"
            val reserve = if (idx < middleLines.lastIndex) 20 else 0
            if (middleSb.length + candidate.length + reserve <= middleBudget) {
                middleSb.append(candidate)
            } else {
                omitted = middleLines.size - idx
                break
            }
        }
        if (omitted > 0 && middleBudget >= 20) {
            if (middleSb.isNotEmpty()) middleSb.append("\n")
            middleSb.append("… (+$omitted more)")
        }

        val assembled = buildString {
            append(headerAndSummary.trimEnd())
            if (middleSb.isNotEmpty()) {
                appendLine()
                append(middleSb.toString())
            }
            appendLine()
            append(footer)
        }
        return assembled.take(maxChars)
    }

    private fun computeWarehouseEntries(
        item: InventoryItem,
        batches: List<StockBatch>,
    ): List<Pair<String, Double>> {
        return when {
            batches.isNotEmpty() -> {
                batches.groupBy { it.warehouseName.ifBlank { item.warehouseName.ifBlank { "Unassigned Warehouse" } } }
                    .entries
                    .map { (wh, lots) -> wh to roundQty3(lots.sumOf { it.quantity }) }
                    .sortedByDescending { it.second }
            }
            item.locationCounts.isNotEmpty() -> {
                item.locationCounts.groupBy { it.warehouseName.ifBlank { item.warehouseName.ifBlank { "Unassigned Warehouse" } } }
                    .entries
                    .map { (wh, locs) -> wh to roundQty3(locs.sumOf { it.quantity }) }
                    .sortedByDescending { it.second }
            }
            else -> emptyList()
        }
    }

    private fun formatLastCountedTime(item: InventoryItem): String {
        val date = item.lastCountedAt?.toDate() ?: return "—"
        return SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.getDefault()).format(date)
    }
}
