package com.example.ui.inventory

import androidx.compose.ui.unit.dp
import com.example.ui.theme.DisplayDensity
import com.example.util.BatchTableColumn
import com.example.util.ErpItemColumn
import com.example.util.TableColumnPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ErpDataTableMetricsTest {

    @Test
    fun `compact density uses 40dp row height and fits 360dp inventory master without horizontal scroll`() {
        // 360dp screen with 10dp horizontal padding each side = 340dp available width
        val metrics = computeErpTableMetrics(
            availableWidth = 340.dp,
            density = DisplayDensity.COMPACT,
            selectionMode = false,
            showQuickCountAction = false,
        )

        assertTrue(metrics.isCompact)
        assertEquals(40.dp, metrics.rowHeight)
        assertEquals(340.dp, metrics.totalTableWidth)
        assertColumnWidthsSumMatchesTotal(metrics)
    }

    @Test
    fun `standard density on wide screen uses 46dp row height and expands item name column`() {
        val metrics = computeErpTableMetrics(
            availableWidth = 720.dp,
            density = DisplayDensity.STANDARD,
            selectionMode = false,
            showQuickCountAction = true,
        )

        assertFalse(metrics.isCompact)
        assertEquals(46.dp, metrics.rowHeight)
        assertEquals(720.dp, metrics.totalTableWidth)
        assertTrue(metrics.nameWidth > 136.dp)
        assertTrue(metrics.actionWidth > 0.dp)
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
        assertEquals(44.dp, metrics.actionWidth)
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
        assertTrue(metrics.skuWidth > 80.dp)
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
        assertTrue(fullMetrics.nameWidth > 142.dp)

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
        assertTrue(customMetrics.batchNoWidth >= 92.dp)
        assertEquals(340.dp, customMetrics.totalTableWidth)
        assertBatchColumnWidthsSumMatchesTotal(customMetrics)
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
}
