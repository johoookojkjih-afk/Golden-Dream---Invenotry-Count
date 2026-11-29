package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Test

class TableColumnPreferencesTest {

    @Test
    fun `toggleColumnSafely keeps at least one column visible`() {
        val singleColumn = setOf(ErpItemColumn.SKU)
        val result = TableColumnPreferences.toggleColumnSafely(singleColumn, ErpItemColumn.SKU)
        assertEquals(singleColumn, result)
    }

    @Test
    fun `toggleColumnSafely adds and removes columns when multiple are visible`() {
        val initial = setOf(ErpItemColumn.SKU, ErpItemColumn.ITEM_NAME)
        val removed = TableColumnPreferences.toggleColumnSafely(initial, ErpItemColumn.ITEM_NAME)
        assertEquals(setOf(ErpItemColumn.SKU), removed)

        val added = TableColumnPreferences.toggleColumnSafely(removed, ErpItemColumn.COUNT)
        assertEquals(setOf(ErpItemColumn.SKU, ErpItemColumn.COUNT), added)
    }

    @Test
    fun `encode and decode ErpItemColumns round-trip preserves subset and falls back on blank or invalid`() {
        val subset = setOf(ErpItemColumn.SKU, ErpItemColumn.COUNT, ErpItemColumn.DIFF_STATUS)
        val encoded = TableColumnPreferences.encodeColumns(subset)
        assertEquals(subset, TableColumnPreferences.decodeErpItemColumns(encoded))

        assertEquals(
            TableColumnPreferences.defaultErpColumns,
            TableColumnPreferences.decodeErpItemColumns(null),
        )
        assertEquals(
            TableColumnPreferences.defaultErpColumns,
            TableColumnPreferences.decodeErpItemColumns(""),
        )
        assertEquals(
            TableColumnPreferences.defaultErpColumns,
            TableColumnPreferences.decodeErpItemColumns("INVALID_COL"),
        )
    }

    @Test
    fun `encode and decode BatchTableColumns round-trip preserves subset and falls back cleanly`() {
        val subset = setOf(BatchTableColumn.BATCH_NO, BatchTableColumn.QTY, BatchTableColumn.EXPIRY)
        val encoded = TableColumnPreferences.encodeColumns(subset)
        assertEquals(subset, TableColumnPreferences.decodeBatchColumns(encoded))

        assertEquals(
            TableColumnPreferences.defaultBatchColumns,
            TableColumnPreferences.decodeBatchColumns("UNKNOWN"),
        )
    }

    @Test
    fun `encode and decode CountHistoryColumns round-trip preserves subset and falls back cleanly`() {
        val subset = setOf(
            CountHistoryColumn.DATE_TIME,
            CountHistoryColumn.SKU,
            CountHistoryColumn.COUNTED,
            CountHistoryColumn.DIFF_STATUS,
        )
        val encoded = TableColumnPreferences.encodeColumns(subset)
        assertEquals(subset, TableColumnPreferences.decodeHistoryColumns(encoded))

        assertEquals(
            TableColumnPreferences.defaultHistoryColumns,
            TableColumnPreferences.decodeHistoryColumns(null),
        )
        assertEquals(
            TableColumnPreferences.defaultHistoryColumns,
            TableColumnPreferences.decodeHistoryColumns(""),
        )
        assertEquals(
            TableColumnPreferences.defaultHistoryColumns,
            TableColumnPreferences.decodeHistoryColumns("NOT_A_COLUMN"),
        )
    }
}
