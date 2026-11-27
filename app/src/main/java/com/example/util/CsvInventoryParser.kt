package com.example.util

import com.example.data.model.CsvItemDraft
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

data class CsvParseResult(
    val items: List<CsvItemDraft>,
    val skippedRows: List<String> = emptyList(),
    val detectedHeader: Boolean = false,
)

object CsvInventoryParser {

    const val SAMPLE_CSV = """name,sku,warehouse,category,subCategory,specifications,location,uom,qtyOfPkg,inStockQty,safetyStockQty,leadTimeDays,notes
Kraft Shipping Boxes (Large),PKG-204,Main Warehouse,Packaging,Corrugated Cartons,18x12x12 double-wall 32ECT,Aisle A2,boxes,20,120,25,5,Standard export cartons
Nylon Cable Ties (UV Black),HDW-088,Main Warehouse,Hardware,Fastening,300mm x 4.8mm tensile 22kg,Bin C4,packs,100,45,15,7,Production harness bundle
Steel Hex Bolts M8,FAS-310,Raw Materials Store,Fasteners,Metric Bolts,SS304 M8x30mm DIN 933,Rack D1,pcs,50,500,100,10,Assembly line B fasteners"""

    /**
     * Decodes raw CSV bytes exported from Android, Google Sheets, WPS, or Windows/Mac Excel,
     * supporting UTF-8 (with/without BOM), UTF-16LE/BE, GB18030/GBK, and Big5.
     */
    fun decodeCsvBytes(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""

        // 1. Check explicit BOM markers
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            return decodeWithCharset(bytes, 3, Charsets.UTF_8, strict = false)
                ?: String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }

        // 2. Heuristic check for BOM-less UTF-16 (Excel Unicode Text)
        if (bytes.size >= 4 && bytes.size % 2 == 0) {
            val sampleLen = minOf(bytes.size, 256)
            var evenZeros = 0
            var oddZeros = 0
            for (i in 0 until sampleLen step 2) {
                if (bytes[i] == 0.toByte()) evenZeros++
                if (bytes[i + 1] == 0.toByte()) oddZeros++
            }
            val pairs = sampleLen / 2
            if (oddZeros > pairs / 3 && evenZeros == 0) {
                return String(bytes, Charsets.UTF_16LE)
            }
            if (evenZeros > pairs / 3 && oddZeros == 0) {
                return String(bytes, Charsets.UTF_16BE)
            }
        }

        // 3. Try strict UTF-8 first, then GB18030 (superset of GBK/GB2312), GBK, Big5
        decodeWithCharset(bytes, 0, Charsets.UTF_8, strict = true)?.let { return it }

        val fallbackCharsets = listOf("GB18030", "GBK", "Big5")
        for (name in fallbackCharsets) {
            val charset = runCatching { Charset.forName(name) }.getOrNull() ?: continue
            decodeWithCharset(bytes, 0, charset, strict = true)?.let { return it }
        }

        return String(bytes, Charsets.UTF_8)
    }

    private fun decodeWithCharset(
        bytes: ByteArray,
        offset: Int,
        charset: Charset,
        strict: Boolean,
    ): String? {
        return try {
            val decoder = charset.newDecoder()
            if (strict) {
                decoder.onMalformedInput(CodingErrorAction.REPORT)
                decoder.onUnmappableCharacter(CodingErrorAction.REPORT)
            } else {
                decoder.onMalformedInput(CodingErrorAction.REPLACE)
                decoder.onUnmappableCharacter(CodingErrorAction.REPLACE)
            }
            decoder.decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset)).toString()
        } catch (_: Exception) {
            null
        }
    }

    fun parse(rawCsv: String): CsvParseResult {
        val cleaned = rawCsv.removePrefix("\uFEFF").trim()
        if (cleaned.isBlank()) {
            return CsvParseResult(emptyList(), listOf("CSV content is empty"))
        }

        val delimiter = detectDelimiter(cleaned)
        val rows = parseCsvRows(cleaned, delimiter).filter { row -> row.any { it.isNotBlank() } }
        if (rows.isEmpty()) {
            return CsvParseResult(emptyList(), listOf("No non-empty rows found"))
        }

        val firstRow = rows.first()
        val headerMap = detectHeaders(firstRow)
        val hasHeader = headerMap != null
        val dataRows = if (hasHeader) rows.drop(1) else rows
        val startLineNumber = if (hasHeader) 2 else 1

        val parsed = mutableListOf<CsvItemDraft>()
        val skipped = mutableListOf<String>()

        dataRows.forEachIndexed { offset, row ->
            val lineNum = startLineNumber + offset
            fun col(key: String, positionalIdx: Int): String {
                val idx = if (headerMap != null) headerMap[key] ?: return "" else positionalIdx
                return row.getOrNull(idx)?.trim().orEmpty()
            }

            val rawName = col("name", 0)
            if (rawName.isBlank()) {
                skipped.add("Row $lineNum: missing item name")
                return@forEachIndexed
            }

            val cleanName = rawName.take(80)
            val rawSku = col("sku", 1)
            val cleanSku = if (rawSku.isNotBlank()) {
                rawSku.uppercase().take(32)
            } else {
                generateFallbackSku(cleanName, lineNum)
            }

            val warehouseName = col("warehouse", 2).take(60)
            val category = col("category", 3).ifBlank { "General" }.take(40)
            val subCategory = col("subCategory", 4).take(40)
            val specifications = col("specifications", 5).take(300)
            val location = col("location", 6).take(60)
            val uom = col("uom", 7).ifBlank { "pcs" }.take(24)
            val qtyOfPkg = parsePositiveDecimal(col("qtyOfPkg", 8), defaultValue = 1.0, max = 1_000_000.0)
            val inStockQty = parseNonNegDecimal(col("inStockQty", 9), defaultValue = 0.0)
            val onHoldQty = parseNonNegDecimal(col("onHoldQty", -1), defaultValue = 0.0)
            val orderedQty = parseNonNegDecimal(col("orderedQty", -1), defaultValue = 0.0)
            val committedQty = parseNonNegDecimal(col("committedQty", -1), defaultValue = 0.0)
            val allocatedQty = parseNonNegDecimal(col("allocatedQty", -1), defaultValue = 0.0)
            val backOrderQty = parseNonNegDecimal(col("backOrderQty", -1), defaultValue = 0.0)
            val inTransitQty = parseNonNegDecimal(col("inTransitQty", -1), defaultValue = 0.0)
            val damagedQty = parseNonNegDecimal(col("damagedQty", -1), defaultValue = 0.0)
            val blockedQty = parseNonNegDecimal(col("blockedQty", -1), defaultValue = 0.0)
            val safetyStockQty = parseNonNegDecimal(col("safetyStockQty", 10), defaultValue = 5.0)
            val leadTimeDays = parseNonNegLong(col("leadTimeDays", 11), defaultValue = 0L, max = 3650L)
            val safetyStockDays = parseNonNegLong(col("safetyStockDays", -1), defaultValue = 0L, max = 3650L)
            val notes = col("notes", 12).take(300)

            parsed.add(
                CsvItemDraft(
                    name = cleanName,
                    sku = cleanSku,
                    warehouseName = warehouseName,
                    category = category,
                    subCategory = subCategory,
                    specifications = specifications,
                    location = location,
                    uom = uom,
                    qtyOfPkg = qtyOfPkg,
                    inStockQty = inStockQty,
                    onHoldQty = onHoldQty,
                    orderedQty = orderedQty,
                    committedQty = committedQty,
                    allocatedQty = allocatedQty,
                    backOrderQty = backOrderQty,
                    inTransitQty = inTransitQty,
                    damagedQty = damagedQty,
                    blockedQty = blockedQty,
                    safetyStockQty = safetyStockQty,
                    leadTimeDays = leadTimeDays,
                    safetyStockDays = safetyStockDays,
                    notes = notes,
                ),
            )
        }

        return CsvParseResult(
            items = parsed,
            skippedRows = skipped,
            detectedHeader = hasHeader,
        )
    }

    private fun detectDelimiter(input: String): Char {
        val firstLine = input.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        var commas = 0
        var tabs = 0
        var semicolons = 0
        var inQuotes = false
        for (c in firstLine) {
            when {
                c == '"' -> inQuotes = !inQuotes
                !inQuotes && c == ',' -> commas++
                !inQuotes && c == '\t' -> tabs++
                !inQuotes && c == ';' -> semicolons++
            }
        }
        return when {
            tabs > commas && tabs >= semicolons -> '\t'
            semicolons > commas && semicolons > tabs -> ';'
            else -> ','
        }
    }

    private fun detectHeaders(headerRow: List<String>): Map<String, Int>? {
        val mapping = mutableMapOf<String, Int>()
        headerRow.forEachIndexed { idx, rawCell ->
            val normalized = rawCell.trim().lowercase()
                .replace("_", "")
                .replace("-", "")
                .replace(" ", "")
            val canonical = when (normalized) {
                "name", "itemname", "item", "product", "productname", "title", "material",
                "名称", "品名", "物品名称", "物料名称", "产品名称", "商品名称", "货品名称", "项目名称", "商品名", "名字",
                "名稱", "物品名稱", "物料名稱", "產品名稱", "商品名稱" -> "name"

                "sku", "code", "itemcode", "partnumber", "partno", "barcode", "id",
                "编码", "物料编码", "商品编码", "货号", "条码", "编号", "料号", "sku编码",
                "編碼", "物料編碼", "貨號", "編號" -> "sku"

                "warehouse", "warehousename", "wh", "depot",
                "仓库", "仓库名称", "库房", "所属仓库", "倉庫", "倉庫名稱" -> "warehouse"

                "category", "cat", "group", "department", "type",
                "分类", "类别", "大类", "品类", "产品分类", "分類", "類別" -> "category"

                "subcategory", "subcat", "subgroup",
                "子分类", "二级分类", "小类", "子类", "子分類", "二級分類" -> "subCategory"

                "specifications", "specification", "specs", "spec",
                "规格", "规格型号", "型号", "参数", "技术规格", "規格", "規格型號", "型號" -> "specifications"

                "location", "aisle", "bin", "zone", "shelf",
                "库位", "货位", "货架", "位置", "仓位", "庫位", "貨位" -> "location"

                "uom", "unit", "measure", "unitofmeasure", "unitofmeasurement",
                "单位", "计量单位", "單位", "計量單位" -> "uom"

                "qtyofpkg", "pkgqty", "packqty", "unitsperpack", "packsize",
                "包装数量", "每包数量", "装箱数", "件装量", "包装规格", "包裝數量" -> "qtyOfPkg"

                "instockqty", "instock", "quantity", "qty", "stock", "onhand", "count", "balance",
                "库存", "库存数量", "在库数量", "现有库存", "数量", "实盘数量", "庫存", "庫存數量", "數量" -> "inStockQty"

                "onholdqty", "onhold", "holdqty",
                "暂扣数量", "冻结数量", "挂起数量", "暫扣數量" -> "onHoldQty"

                "orderedqty", "ordered", "onorderqty",
                "已订购数量", "订购数量", "在订数量", "訂購數量" -> "orderedQty"

                "committedqty", "committed",
                "已承诺数量", "已占用数量", "承诺数量", "已承諾數量" -> "committedQty"

                "allocatedqty", "allocated",
                "已分配数量", "分配数量", "已分配數量" -> "allocatedQty"

                "backorderqty", "backorder", "backorderedqty",
                "欠交数量", "缺货数量", "补货数量", "欠交數量" -> "backOrderQty"

                "intransitqty", "intransit", "transitqty",
                "在途数量", "运输中数量", "在途數量" -> "inTransitQty"

                "damagedqty", "damaged",
                "损坏数量", "不良品数量", "破损数量", "損壞數量" -> "damagedQty"

                "blockedqty", "blocked",
                "锁定数量", "禁用数量", "鎖定數量" -> "blockedQty"

                "safetystockqty", "safetystock", "minthreshold", "min", "minstock", "reorder", "reorderlevel",
                "安全库存", "最低库存", "警戒库存", "安全库存数量", "安全庫存" -> "safetyStockQty"

                "leadtimedays", "leadtime",
                "交货期", "提前期", "采购周期", "交期天数", "交貨期" -> "leadTimeDays"

                "safetystockdays", "safetydays",
                "安全天数", "安全库存天数", "安全天數" -> "safetyStockDays"

                "notes", "note", "description", "desc", "remarks",
                "备注", "说明", "描述", "備註", "說明" -> "notes"

                else -> null
            }
            if (canonical != null && !mapping.containsKey(canonical)) {
                mapping[canonical] = idx
            }
        }
        return if (mapping.containsKey("name") || mapping.size >= 2) mapping else null
    }

    private fun parseNonNegLong(raw: String, defaultValue: Long, max: Long = 100_000_000L): Long {
        if (raw.isBlank()) return defaultValue
        val numeric = raw.replace(",", "").trim()
        return numeric.toLongOrNull()?.coerceIn(0L, max)
            ?: numeric.toDoubleOrNull()?.toLong()?.coerceIn(0L, max)
            ?: defaultValue
    }

    private fun parseNonNegDecimal(raw: String, defaultValue: Double, max: Double = 100_000_000.0): Double {
        if (raw.isBlank()) return defaultValue
        val numeric = raw.replace(",", "").trim()
        val parsed = numeric.toDoubleOrNull() ?: return defaultValue
        if (!parsed.isFinite()) return defaultValue
        return QuantityAndSortUtils.roundQty3(parsed.coerceIn(0.0, max))
    }

    private fun parsePositiveDecimal(raw: String, defaultValue: Double, max: Double): Double {
        if (raw.isBlank()) return defaultValue
        val numeric = raw.replace(",", "").trim()
        val parsed = numeric.toDoubleOrNull() ?: return defaultValue
        if (!parsed.isFinite() || parsed <= 0.0) return defaultValue
        return QuantityAndSortUtils.roundQty3(parsed.coerceIn(0.001, max))
    }

    private fun generateFallbackSku(name: String, rowNumber: Int): String {
        val prefix = name.uppercase()
            .filter { it in 'A'..'Z' || it in '0'..'9' }
            .take(4)
            .ifBlank { "ITEM" }
        return "$prefix-${rowNumber.toString().padStart(3, '0')}"
    }

    internal fun parseCsvRows(input: String, delimiter: Char = ','): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0

        while (i < input.length) {
            val c = input[i]
            when {
                inQuotes -> {
                    if (c == '"') {
                        if (i + 1 < input.length && input[i + 1] == '"') {
                            cell.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        cell.append(c)
                    }
                }
                c == '"' -> {
                    inQuotes = true
                }
                c == delimiter -> {
                    currentRow.add(cell.toString())
                    cell.clear()
                }
                c == '\r' -> {
                    if (i + 1 < input.length && input[i + 1] == '\n') {
                        i++
                    }
                    currentRow.add(cell.toString())
                    cell.clear()
                    rows.add(currentRow.toList())
                    currentRow.clear()
                }
                c == '\n' -> {
                    currentRow.add(cell.toString())
                    cell.clear()
                    rows.add(currentRow.toList())
                    currentRow.clear()
                }
                else -> cell.append(c)
            }
            i++
        }

        if (cell.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(cell.toString())
            rows.add(currentRow.toList())
        }
        return rows
    }
}
