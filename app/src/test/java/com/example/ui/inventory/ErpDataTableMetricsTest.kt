package com.example.ui.inventory

import androidx.compose.ui.unit.dp
import com.example.ui.theme.DisplayDensity
import com.example.util.BatchTableColumn
import com.example.util.CountHistoryColumn
import com.example.util.ErpItemColumn
import com.example.util.TableColumnPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ErpDataTableMetricsTest {

    @Test
    fun `compact density uses 44dp row height and enables horizontal scroll on 340dp so Qty never truncates`() {
        // 360dp screen with 10dp horizontal padding each side = 340dp available width
        val metrics = computeErpTableMetrics(
            availableWidth = 340.dp,
            density = DisplayDensity.COMPACT,
            selectionMode = false,
            showQuickCountAction = false,
        )

        assertTrue(metrics.isCompact)
        assertEquals(44.dp, metrics.rowHeight)
        assertTrue(metrics.totalTableWidth > 340.dp)
        assertTrue(metrics.erpBalWidth >= 68.dp)
        assertTrue(metrics.countWidth >= 68.dp)
        assertColumnWidthsSumMatchesTotal(metrics)
    }

    @Test
    fun `standard density on wide screen uses 48dp row height and expands item name column`() {
        val metrics = computeErpTableMetrics(
            availableWidth = 720.dp,
            density = DisplayDensity.STANDARD,
            selectionMode = false,
            showQuickCountAction = true,
        )

        assertFalse(metrics.isCompact)
        assertEquals(48.dp, metrics.rowHeight)
        assertEquals(720.dp, metrics.totalTableWidth)
        assertTrue(metrics.nameWidth > 156.dp)
        assertEquals(46.dp, metrics.actionWidth)
        assertColumnWidthsSumMatchesTotal(metrics)
    }

    @Test
    fun `narrow 360dp stock count with action enables horizontal scroll without squeezing columns`() {
        val metrics = computeErpTableMetrics(
            availableWidth = 340.dp,
            density = DisplayDensity.COMPACT,
            selectionMode = false,
            showQuickCountAction = true,
        )

        assertTrue(metrics.isCompact)
        assertTrue(metrics.totalTableWidth > 340.dp)
        assertEquals(40.dp, metrics.actionWidth)
        assertColumnWidthsSumMatchesTotal(metrics)
    }

    @Test
    fun `selection mode adds checkbox width cleanly to total table width`() {
        val metrics = computeErpTableMetrics(
            availableWidth = 340.dp,
            density = DisplayDensity.COMPACT,
            selectionMode = true,
            showQuickCountAction = false,
        )

        assertEquals(34.dp, metrics.checkboxWidth)
        assertTrue(metrics.totalTableWidth > 340.dp)
        assertColumnWidthsSumMatchesTotal(metrics)
    }

    @Test
    fun `hiding ERP columns zeros hidden column widths and expands visible columns cleanly`() {
        val subset = setOf(ErpItemColumn.SKU, ErpItemColumn.COUNT)
        val metrics = computeErpTableMetrics(
            availableWidth = 340.dp,
            density = DisplayDensity.COMPACT,
            selectionMode = false,
            showQuickCountAction = true,
            visibleColumns = subset,
        )

        assertEquals(subset, metrics.visibleColumns)
        assertEquals(0.dp, metrics.nameWidth)
        assertEquals(0.dp, metrics.erpBalWidth)
        assertEquals(0.dp, metrics.diffWidth)
        assertTrue(metrics.skuWidth > 78.dp)
        assertEquals(340.dp, metrics.totalTableWidth)
        assertColumnWidthsSumMatchesTotal(metrics)
    }

    @Test
    fun `empty ERP visibleColumns safely falls back to default columns`() {
        val metrics = computeErpTableMetrics(
            availableWidth = 400.dp,
            density = DisplayDensity.STANDARD,
            selectionMode = false,
            showQuickCountAction = false,
            visibleColumns = emptySet(),
        )

        assertEquals(TableColumnPreferences.defaultErpColumns, metrics.visibleColumns)
        assertColumnWidthsSumMatchesTotal(metrics)
    }

    @Test
    fun `batch table metrics allocate column widths accurately for full and custom subsets`() {
        val fullMetrics = computeBatchTableMetrics(
            availableWidth = 900.dp,
            density = DisplayDensity.STANDARD,
            showActions = true,
        )
        assertBatchColumnWidthsSumMatchesTotal(fullMetrics)
        assertEquals(900.dp, fullMetrics.totalTableWidth)
        assertTrue(fullMetrics.nameWidth > 152.dp)

        val compactSubset = setOf(BatchTableColumn.BATCH_NO, BatchTableColumn.QTY, BatchTableColumn.EXPIRY)
        val customMetrics = computeBatchTableMetrics(
            availableWidth = 340.dp,
            density = DisplayDensity.COMPACT,
            showActions = true,
            visibleColumns = compactSubset,
        )
        assertEquals(0.dp, customMetrics.skuWidth)
        assertEquals(0.dp, customMetrics.nameWidth)
        assertEquals(0.dp, customMetrics.receivedWidth)
        assertEquals(0.dp, customMetrics.statusWidth)
        assertTrue(customMetrics.batchNoWidth >= 90.dp)
        assertTrue(customMetrics.actionsWidth >= 96.dp)
        assertEquals(48.dp, customMetrics.rowHeight)
        assertTrue(customMetrics.totalTableWidth >= 340.dp)
        assertBatchColumnWidthsSumMatchesTotal(customMetrics)
    }

    @Test
    fun `history table metrics enable horizontal scroll on narrow screens and expand on wide screens`() {
        val narrow = computeHistoryTableMetrics(
            availableWidth = 340.dp,
            density = DisplayDensity.COMPACT,
        )
        assertTrue(narrow.isCompact)
        assertTrue(narrow.totalTableWidth > 340.dp)
        assertTrue(narrow.erpBalWidth >= 68.dp)
        assertTrue(narrow.countedWidth >= 68.dp)
        assertHistoryColumnWidthsSumMatchesTotal(narrow)

        val subset = setOf(CountHistoryColumn.SKU, CountHistoryColumn.COUNTED)
        val compactSubset = computeHistoryTableMetrics(
            availableWidth = 340.dp,
            density = DisplayDensity.COMPACT,
            visibleColumns = subset,
        )
        assertEquals(0.dp, compactSubset.dateTimeWidth)
        assertEquals(0.dp, compactSubset.itemNameWidth)
        assertEquals(340.dp, compactSubset.totalTableWidth)
        assertHistoryColumnWidthsSumMatchesTotal(compactSubset)

        val wide = computeHistoryTableMetrics(
            availableWidth = 900.dp,
            density = DisplayDensity.STANDARD,
        )
        assertEquals(900.dp, wide.totalTableWidth)
        assertTrue(wide.itemNameWidth > 152.dp)
        assertHistoryColumnWidthsSumMatchesTotal(wide)
    }

    @Test
    fun `warehouse table metrics allocate readable total qty width and expand name on wide screens`() {
        val narrow = computeWarehouseTableMetrics(
            availableWidth = 340.dp,
            density = DisplayDensity.COMPACT,
        )
        assertTrue(narrow.isCompact)
        assertTrue(narrow.totalTableWidth > 340.dp)
        assertTrue(narrow.totalQtyWidth >= 76.dp)
        assertWarehouseColumnWidthsSumMatchesTotal(narrow)

        val wide = computeWarehouseTableMetrics(
            availableWidth = 800.dp,
            density = DisplayDensity.STANDARD,
        )
        assertFalse(wide.isCompact)
        assertEquals(800.dp, wide.totalTableWidth)
        assertTrue(wide.nameWidth > 148.dp)
        assertWarehouseColumnWidthsSumMatchesTotal(wide)
    }

    private fun assertColumnWidthsSumMatchesTotal(metrics: ErpTableColumnMetrics) {
        val sum = (metrics.cellHorizontalPad * 2) +
            metrics.checkboxWidth +
            metrics.skuWidth +
            metrics.nameWidth +
            metrics.erpBalWidth +
            metrics.countWidth +
            metrics.diffWidth +
            metrics.actionWidth
        assertEquals(metrics.totalTableWidth, sum)
    }

    private fun assertBatchColumnWidthsSumMatchesTotal(metrics: BatchTableColumnMetrics) {
        val sum = (metrics.cellHorizontalPad * 2) +
            metrics.skuWidth +
            metrics.nameWidth +
            metrics.batchNoWidth +
            metrics.qtyWidth +
            metrics.receivedWidth +
            metrics.expiryWidth +
            metrics.statusWidth +
            metrics.actionsWidth
        assertEquals(metrics.totalTableWidth, sum)
    }

    private fun assertHistoryColumnWidthsSumMatchesTotal(metrics: HistoryTableColumnMetrics) {
        val sum = (metrics.cellHorizontalPad * 2) +
            metrics.dateTimeWidth +
            metrics.skuWidth +
            metrics.itemNameWidth +
            metrics.erpBalWidth +
            metrics.countedWidth +
            metrics.diffWidth +
            metrics.countedByWidth
        assertEquals(metrics.totalTableWidth, sum)
    }

    private fun assertWarehouseColumnWidthsSumMatchesTotal(metrics: WarehouseTableColumnMetrics) {
        val sum = (metrics.cellHorizontalPad * 2) +
            metrics.codeWidth +
            metrics.nameWidth +
            metrics.locationWidth +
            metrics.skuCountWidth +
            metrics.totalQtyWidth +
            metrics.actionsWidth
        assertEquals(metrics.totalTableWidth, sum)
    }

    @Test
    fun `longestVisualCandidate selects widest ASCII, formatted qty, and CJK labels accurately`() {
        val shortLocs = sequenceOf("C1", "C3", "C4", "C2")
        assertEquals("C1", longestVisualCandidate(shortLocs, fallback = "C1"))

        val mixedLocs = sequenceOf("C1", "E-Block", "Chemical Store")
        assertEquals("Chemical Store", longestVisualCandidate(mixedLocs, fallback = "C1"))

        val quantities = sequenceOf("332,200 PCS\\个", "2,112,000 PCS\\个", "50 pcs")
        assertEquals("2,112,000 PCS\\个", longestVisualCandidate(quantities, fallback = "0"))

        val mixedWarehouse = sequenceOf("WH-1", "Golden Dream Material Warehouse\\金梦材料仓")
        assertEquals("Golden Dream Material Warehouse\\金梦材料仓", longestVisualCandidate(mixedWarehouse))
    }
}
