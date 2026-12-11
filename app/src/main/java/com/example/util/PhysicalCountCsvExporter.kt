package com.example.util

import com.example.data.model.CountHistory
import com.example.data.model.InventoryItem
import com.example.data.model.StockBatch
import com.example.util.QuantityAndSortUtils.formatQty
import com.example.util.QuantityAndSortUtils.formatSignedQty
import com.example.util.QuantityAndSortUtils.naturalSkuComparator
import com.example.util.QuantityAndSortUtils.roundQty3
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PhysicalCountCsvExporter {

    private val UTF8_BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
    private val SIGNED_NUMBER_REGEX = Regex("""^[+-]\d+(?:\.\d+)?$""")

    private val CSV_HEADERS = listOf(
        "SKU",
        "Item Name",
        "UOM",
        "ERP Closing Balance",
        "Total Physical Count",
        "Good Usable Qty",
        "Damaged / Quarantine Qty",
        "Package Breakdown",
        "Plus/Minus Variance",
        "Status",
        "Variance Reason",
        "Recount Status",
        "Recount Verified By",
        "Warehouse Breakdown",
        "Location Breakdown",
        "Batch & Expiry Breakdown",
        "Counted By",
        "Last Counted Time",
    )

    private val HISTORY_CSV_HEADERS = listOf(
        "Counted Time",
        "SKU",
        "Item Name",
        "UOM",
        "ERP Closing Balance",
        "Physical Count",
        "Good Usable Qty",
        "Damaged / Quarantine Qty",
        "Package Breakdown",
        "Plus/Minus Variance",
        "Status",
        "Variance Reason",
        "Recount Flagged",
        "Warehouse Breakdown",
        "Location Breakdown",
        "Batch & Expiry Breakdown",
        "Counted By",
        "Notes",
    )

    fun suggestedFilename(now: Date = Date()): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(now)
        return "Markhor_Physical_Count_$stamp.csv"
    }

    fun suggestedHistoryFilename(now: Date = Date()): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(now)
        return "Markhor_Count_History_$stamp.csv"
    }

    fun buildReportCsv(
        items: List<InventoryItem>,
        batchesByItemId: Map<String, List<StockBatch>>,
    ): String {
        val sb = StringBuilder()
        val timestampFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        sb.appendLine(CSV_HEADERS.joinToString(",") { escapeCsvCell(it) })

        val sortedItems = items.sortedWith(
            naturalSkuComparator(
                skuSelector = { it.sku },
                nameSelector = { it.name },
            )
        )

        for (item in sortedItems) {
            val physicalStr = item.physicalCountQty?.let { formatQty(it) }.orEmpty()
            val goodStr = item.effectiveGoodCountQty?.let { formatQty(it) }.orEmpty()
            val damagedStr = item.effectiveDamagedCountQty?.let { formatQty(it) }.orEmpty()
            val varianceStr = item.countVariance?.let { formatSignedQty(it) }.orEmpty()
            val statusStr = item.varianceStatus.label

            val batches = AuditAndMergeUtils.sortBatchesFefo(batchesByItemId[item.id].orEmpty())

            val warehouseBreakdown = if (batches.isNotEmpty()) {
                val grouped = linkedMapOf<String, Double>()
                batches.forEach { lot ->
                    val whName = lot.warehouseName.ifBlank {
                        item.warehouseName.ifBlank { "Unassigned Warehouse" }
                    }
                    grouped[whName] = roundQty3((grouped[whName] ?: 0.0) + lot.quantity)
                }
                grouped.entries.joinToString(" | ") { (wh, qty) ->
                    "$wh: ${formatQty(qty)} ${item.uom}"
                }
            } else if (item.physicalCountQty != null) {
                val whName = item.warehouseName.ifBlank { "Unassigned Warehouse" }
                "$whName: ${formatQty(item.physicalCountQty)} ${item.uom}"
            } else {
                ""
            }

            val locationBreakdown = item.locationCounts.joinToString(" | ") { loc ->
                val unit = loc.uom.ifBlank { item.uom }
                val base = if (loc.warehouseName.isNotBlank()) {
                    "${loc.locationName} (${loc.warehouseName}): ${formatQty(loc.quantity)} $unit"
                } else {
                    "${loc.locationName}: ${formatQty(loc.quantity)} $unit"
                }
                if (loc.packageSummary.isNotBlank()) "$base [${loc.packageSummary}]" else base
            }

            val batchBreakdown = if (batches.isEmpty()) {
                ""
            } else {
                batches.joinToString(" | ") { lot ->
                    buildString {
                        append(lot.batchNumber)
                        append(": ")
                        append(formatQty(lot.quantity))
                        append(' ')
                        append(lot.uom.ifBlank { item.uom })
                        val meta = buildList {
                            if (lot.packageSummary.isNotBlank()) add(lot.packageSummary)
                            if (lot.receivedDate.isNotBlank()) add("Rcvd ${lot.receivedDate}")
                            if (lot.manufactureDate.isNotBlank()) add("Mfg ${lot.manufactureDate}")
                            if (lot.expiryDate.isNotBlank()) {
                                add("Exp ${lot.expiryDate} (${lot.expiryStatus.label})")
                            } else {
                                add("No Expiry")
                            }
                            if (lot.warehouseName.isNotBlank()) add(lot.warehouseName)
                            if (lot.notes.isNotBlank()) add(lot.notes)
                        }
                        if (meta.isNotEmpty()) {
                            append(" [")
                            append(meta.joinToString(", "))
                            append(']')
                        }
                    }
                }
            }

            val resolvedPackageSummary = when {
                item.packageSummary.isNotBlank() -> item.packageSummary
                item.locationCounts.any { it.packageSummary.isNotBlank() } ->
                    item.locationCounts.filter { it.packageSummary.isNotBlank() }
                        .joinToString(" | ") { "${it.locationName}: ${it.packageSummary}" }
                batches.any { it.packageSummary.isNotBlank() } ->
                    batches.filter { it.packageSummary.isNotBlank() }
                        .joinToString(" | ") { "${it.batchNumber}: ${it.packageSummary}" }
                else -> ""
            }

            val row = listOf(
                item.sku,
                item.name,
                item.uom,
                formatQty(item.inStockQty),
                physicalStr,
                goodStr,
                damagedStr,
                resolvedPackageSummary,
                varianceStr,
                statusStr,
                item.varianceReason,
                when {
                    item.recountRequired -> "RECOUNT REQUIRED"
                    item.recountVerifiedByName.isNotBlank() -> "Verified"
                    else -> ""
                },
                item.recountVerifiedByName,
                warehouseBreakdown,
                locationBreakdown,
                batchBreakdown,
                item.countedByName,
                formatTimestamp(item.lastCountedAt, timestampFormat),
            )
            sb.appendLine(row.joinToString(",") { escapeCsvCell(it) })
        }

        return sb.toString()
    }

    fun exportBytesWithBom(
        items: List<InventoryItem>,
        batchesByItemId: Map<String, List<StockBatch>>,
    ): ByteArray {
        val csv = buildReportCsv(items, batchesByItemId)
        return UTF8_BOM + csv.toByteArray(Charsets.UTF_8)
    }

    fun buildHistoryCsv(history: List<CountHistory>): String {
        val sb = StringBuilder()
        val timestampFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        sb.appendLine(HISTORY_CSV_HEADERS.joinToString(",") { escapeCsvCell(it) })

        val sortedHistory = history.sortedWith(
            compareByDescending<CountHistory> { it.countedAt?.seconds ?: 0L }
                .thenByDescending { it.countedAt?.nanoseconds ?: 0 }
                .thenComparing(naturalSkuComparator(skuSelector = { it.sku }, nameSelector = { it.itemName }))
        )

        for (entry in sortedHistory) {
            val warehouseStr = entry.warehouseBreakdown.joinToString(" | ") { wb ->
                "${wb.warehouseName.ifBlank { "Unassigned Warehouse" }}: ${formatQty(wb.quantity)} ${wb.uom.ifBlank { entry.uom }}"
            }
            val locationStr = entry.locationBreakdown.joinToString(" | ") { loc ->
                val unit = loc.uom.ifBlank { entry.uom }
                val base = if (loc.warehouseName.isNotBlank()) {
                    "${loc.locationName} (${loc.warehouseName}): ${formatQty(loc.quantity)} $unit"
                } else {
                    "${loc.locationName}: ${formatQty(loc.quantity)} $unit"
                }
                if (loc.packageSummary.isNotBlank()) "$base [${loc.packageSummary}]" else base
            }
            val batchStr = entry.batchBreakdown.joinToString(" | ") { bb ->
                buildString {
                    append(bb.batchNumber)
                    append(": ")
                    append(formatQty(bb.quantity))
                    append(' ')
                    append(bb.uom.ifBlank { entry.uom })
                    val meta = buildList {
                        if (bb.packageSummary.isNotBlank()) add(bb.packageSummary)
                        if (bb.receivedDate.isNotBlank()) add("Rcvd ${bb.receivedDate}")
                        if (bb.manufactureDate.isNotBlank()) add("Mfg ${bb.manufactureDate}")
                        if (bb.expiryDate.isNotBlank()) {
                            add("Exp ${bb.expiryDate} (${bb.expiryStatus})")
                        } else {
                            add("No Expiry")
                        }
                        if (bb.warehouseName.isNotBlank()) add(bb.warehouseName)
                    }
                    if (meta.isNotEmpty()) {
                        append(" [")
                        append(meta.joinToString(", "))
                        append(']')
                    }
                }
            }

            val resolvedPackageSummary = when {
                entry.packageSummary.isNotBlank() -> entry.packageSummary
                entry.locationBreakdown.any { it.packageSummary.isNotBlank() } ->
                    entry.locationBreakdown.filter { it.packageSummary.isNotBlank() }
                        .joinToString(" | ") { "${it.locationName}: ${it.packageSummary}" }
                entry.batchBreakdown.any { it.packageSummary.isNotBlank() } ->
                    entry.batchBreakdown.filter { it.packageSummary.isNotBlank() }
                        .joinToString(" | ") { "${it.batchNumber}: ${it.packageSummary}" }
                else -> ""
            }

            val row = listOf(
                formatTimestamp(entry.countedAt, timestampFormat),
                entry.sku,
                entry.itemName,
                entry.uom,
                formatQty(entry.erpClosingBalance),
                formatQty(entry.physicalCountQty),
                formatQty(entry.effectiveGoodCountQty),
                formatQty(entry.effectiveDamagedCountQty),
                resolvedPackageSummary,
                formatSignedQty(entry.variance),
                entry.statusLabel,
                entry.varianceReason,
                if (entry.recountRequired) "RECOUNT REQUIRED" else "",
                warehouseStr,
                locationStr,
                batchStr,
                entry.countedByName,
                entry.notes,
            )
            sb.appendLine(row.joinToString(",") { escapeCsvCell(it) })
        }

        return sb.toString()
    }

    fun exportHistoryBytesWithBom(history: List<CountHistory>): ByteArray {
        val csv = buildHistoryCsv(history)
        return UTF8_BOM + csv.toByteArray(Charsets.UTF_8)
    }

    private fun formatTimestamp(
        ts: Timestamp?,
        dateFormat: SimpleDateFormat,
    ): String {
        if (ts == null) return ""
        return dateFormat.format(ts.toDate())
    }

    internal fun escapeCsvCell(raw: String): String {
        val safe = sanitizeCsvFormula(raw)
        val needsQuotes = safe.contains(',') ||
            safe.contains('"') ||
            safe.contains('\n') ||
            safe.contains('\r')
        return if (!needsQuotes) {
            safe
        } else {
            "\"" + safe.replace("\"", "\"\"") + "\""
        }
    }

    private fun sanitizeCsvFormula(raw: String): String {
        if (raw.isEmpty()) return raw
        val trimmedStart = raw.trimStart()
        if (trimmedStart.isEmpty()) return raw
        val firstChar = raw[0]
        val trimmedFirst = trimmedStart[0]
        if (firstChar in charArrayOf('=', '@', '\t', '\r') ||
            trimmedFirst in charArrayOf('=', '@', '\t', '\r')
        ) {
            return "'$raw"
        }
        if ((firstChar == '+' || firstChar == '-') && !SIGNED_NUMBER_REGEX.matches(raw.trim())) {
            return "'$raw"
        }
        if ((trimmedFirst == '+' || trimmedFirst == '-') && !SIGNED_NUMBER_REGEX.matches(trimmedStart)) {
            return "'$raw"
        }
        return raw
    }
}
