package com.example.util

import android.content.Context

enum class ErpItemColumn(
    val label: String,
    val shortHeader: String,
) {
    SKU(label = "SKU / Code", shortHeader = "SKU / CODE"),
    ITEM_NAME(label = "Item Name", shortHeader = "ITEM NAME"),
    ERP_BAL(label = "ERP Bal.", shortHeader = "ERP BAL."),
    COUNT(label = "Count", shortHeader = "COUNT"),
    DIFF_STATUS(label = "Diff / Status", shortHeader = "DIFF / STATUS"),
}

enum class BatchTableColumn(
    val label: String,
    val shortHeader: String,
) {
    SKU(label = "SKU", shortHeader = "SKU"),
    ITEM_NAME(label = "Item Name", shortHeader = "ITEM NAME"),
    BATCH_NO(label = "Batch No.", shortHeader = "BATCH NO."),
    QTY(label = "Qty", shortHeader = "QTY"),
    RECEIVED(label = "Received", shortHeader = "RECEIVED"),
    EXPIRY(label = "Expiry", shortHeader = "EXPIRY"),
    STATUS(label = "Status", shortHeader = "STATUS"),
}

enum class CountHistoryColumn(
    val label: String,
    val shortHeader: String,
) {
    DATE_TIME(label = "Date / Time", shortHeader = "DATE / TIME"),
    SKU(label = "SKU", shortHeader = "SKU"),
    ITEM_NAME(label = "Item Name", shortHeader = "ITEM NAME"),
    ERP_BAL(label = "ERP Bal.", shortHeader = "ERP BAL."),
    COUNTED(label = "Counted", shortHeader = "COUNTED"),
    DIFF_STATUS(label = "Diff / Status", shortHeader = "DIFF / STATUS"),
    COUNTED_BY(label = "Counted By", shortHeader = "COUNTED BY"),
}

enum class TableColumnScope(val prefKey: String) {
    INVENTORY_MASTER("erp_cols_inventory_master"),
    STOCK_COUNT("erp_cols_stock_count"),
    BATCHES("erp_cols_batches"),
    COUNT_HISTORY("erp_cols_count_history"),
}

object TableColumnPreferences {
    private const val PREFS_NAME = "markhor_ui_prefs"
    private const val DELIMITER = ","

    val defaultErpColumns: Set<ErpItemColumn> = ErpItemColumn.entries.toSet()
    val defaultBatchColumns: Set<BatchTableColumn> = BatchTableColumn.entries.toSet()
    val defaultHistoryColumns: Set<CountHistoryColumn> = CountHistoryColumn.entries.toSet()

    fun <T : Enum<T>> toggleColumnSafely(
        current: Set<T>,
        target: T,
    ): Set<T> {
        return if (target in current) {
            if (current.size <= 1) current else current - target
        } else {
            current + target
        }
    }

    fun encodeColumns(columns: Set<Enum<*>>): String {
        return columns.joinToString(DELIMITER) { it.name }
    }

    fun decodeErpItemColumns(raw: String?): Set<ErpItemColumn> {
        if (raw.isNullOrBlank()) return defaultErpColumns
        val parsed = raw.split(DELIMITER)
            .mapNotNull { token -> ErpItemColumn.entries.firstOrNull { it.name == token.trim() } }
            .toSet()
        return parsed.ifEmpty { defaultErpColumns }
    }

    fun decodeBatchColumns(raw: String?): Set<BatchTableColumn> {
        if (raw.isNullOrBlank()) return defaultBatchColumns
        val parsed = raw.split(DELIMITER)
            .mapNotNull { token -> BatchTableColumn.entries.firstOrNull { it.name == token.trim() } }
            .toSet()
        return parsed.ifEmpty { defaultBatchColumns }
    }

    fun decodeHistoryColumns(raw: String?): Set<CountHistoryColumn> {
        if (raw.isNullOrBlank()) return defaultHistoryColumns
        val parsed = raw.split(DELIMITER)
            .mapNotNull { token -> CountHistoryColumn.entries.firstOrNull { it.name == token.trim() } }
            .toSet()
        return parsed.ifEmpty { defaultHistoryColumns }
    }

    fun loadErpColumns(
        context: Context,
        scope: TableColumnScope,
    ): Set<ErpItemColumn> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return decodeErpItemColumns(prefs.getString(scope.prefKey, null))
    }

    fun saveErpColumns(
        context: Context,
        scope: TableColumnScope,
        columns: Set<ErpItemColumn>,
    ) {
        val safeCols = columns.ifEmpty { defaultErpColumns }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(scope.prefKey, encodeColumns(safeCols))
            .apply()
    }

    fun loadBatchColumns(context: Context): Set<BatchTableColumn> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return decodeBatchColumns(prefs.getString(TableColumnScope.BATCHES.prefKey, null))
    }

    fun saveBatchColumns(
        context: Context,
        columns: Set<BatchTableColumn>,
    ) {
        val safeCols = columns.ifEmpty { defaultBatchColumns }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(TableColumnScope.BATCHES.prefKey, encodeColumns(safeCols))
            .apply()
    }

    fun loadHistoryColumns(context: Context): Set<CountHistoryColumn> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return decodeHistoryColumns(prefs.getString(TableColumnScope.COUNT_HISTORY.prefKey, null))
    }

    fun saveHistoryColumns(
        context: Context,
        columns: Set<CountHistoryColumn>,
    ) {
        val safeCols = columns.ifEmpty { defaultHistoryColumns }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(TableColumnScope.COUNT_HISTORY.prefKey, encodeColumns(safeCols))
            .apply()
    }
}
