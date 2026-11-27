package com.example.util

import com.example.data.model.InventoryItem
import com.example.data.model.StockBatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class DashboardAnalyticsUtilsTest {

    private fun isoDateOffset(daysOffset: Int): String {
        val cal = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, daysOffset)
        }
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
    }

    @Test
    fun computeCategorySummaries_aggregatesVolumeAndVarianceAndSortsDescending() {
        val items = listOf(
            InventoryItem(
                id = "1",
                sku = "CHM-01",
                name = "Resin A",
                category = "Chemicals",
                inStockQty = 100.0,
                physicalCountQty = 90.0,
            ),
            InventoryItem(
                id = "2",
                sku = "CHM-02",
                name = "Solvent B",
                category = "Chemicals",
                inStockQty = 50.0,
                physicalCountQty = 55.0,
            ),
            InventoryItem(
                id = "3",
                sku = "PKG-01",
                name = "Carton Box",
                category = "Packaging",
                inStockQty = 300.0,
                physicalCountQty = 300.0,
            ),
            InventoryItem(
                id = "4",
                sku = "GEN-01",
                name = "Uncategorized Item",
                category = "",
                inStockQty = 40.0,
                physicalCountQty = null,
            ),
        )

        val summaries = DashboardAnalyticsUtils.computeCategorySummaries(items)
        assertEquals(3, summaries.size)

        // Packaging has highest closing volume (300)
        val pkg = summaries[0]
        assertEquals("Packaging", pkg.category)
        assertEquals(1, pkg.skuCount)
        assertEquals(1, pkg.matchedSkus)
        assertEquals(300.0, pkg.closingUnits, 0.0001)
        assertEquals(0.0, pkg.netVariance, 0.0001)

        // Chemicals next (150 closing, 145 counted, -5 net variance, 1 short, 1 extra)
        val chem = summaries[1]
        assertEquals("Chemicals", chem.category)
        assertEquals(2, chem.skuCount)
        assertEquals(2, chem.countedSkus)
        assertEquals(1, chem.shortageSkus)
        assertEquals(1, chem.overageSkus)
        assertEquals(150.0, chem.closingUnits, 0.0001)
        assertEquals(145.0, chem.countedUnits, 0.0001)
        assertEquals(-5.0, chem.netVariance, 0.0001)

        // Blank category falls back to "General"
        val gen = summaries[2]
        assertEquals("General", gen.category)
        assertEquals(0, gen.countedSkus)
        assertEquals(40.0, gen.closingUnits, 0.0001)
    }

    @Test
    fun computeBatchHealthCounts_bucketsValidExpiringExpiredAndNoExpiry() {
        val batches = listOf(
            StockBatch(id = "b1", batchNumber = "L1", expiryDate = isoDateOffset(120)),
            StockBatch(id = "b2", batchNumber = "L2", expiryDate = isoDateOffset(90)),
            StockBatch(id = "b3", batchNumber = "L3", expiryDate = isoDateOffset(15)),
            StockBatch(id = "b4", batchNumber = "L4", expiryDate = isoDateOffset(-5)),
            StockBatch(id = "b5", batchNumber = "L5", receivedDate = "2026-04-10", expiryDate = ""),
        )

        val counts = DashboardAnalyticsUtils.computeBatchHealthCounts(batches)
        assertEquals(2, counts.validCount)
        assertEquals(1, counts.expiringSoonCount)
        assertEquals(1, counts.expiredCount)
        assertEquals(1, counts.noExpiryCount)
        assertEquals(5, counts.totalCount)
    }

    @Test
    fun computeMiniReconciliationFractions_handlesShortageOverageAndUncounted() {
        // Shortage: closing 100, physical 75, safety 20
        val shortFractions = DashboardAnalyticsUtils.computeMiniReconciliationFractions(
            closingQty = 100.0,
            physicalQty = 75.0,
            safetyQty = 20.0,
        )
        assertEquals(100.0, shortFractions.scaleMax, 0.0001)
        assertEquals(1.0f, shortFractions.closingFraction, 0.0001f)
        assertEquals(0.75f, shortFractions.physicalFraction ?: -1f, 0.0001f)
        assertEquals(0.20f, shortFractions.safetyFraction, 0.0001f)

        // Overage: closing 80, physical 100 -> scaleMax becomes 100
        val overFractions = DashboardAnalyticsUtils.computeMiniReconciliationFractions(
            closingQty = 80.0,
            physicalQty = 100.0,
            safetyQty = 10.0,
        )
        assertEquals(100.0, overFractions.scaleMax, 0.0001)
        assertEquals(0.8f, overFractions.closingFraction, 0.0001f)
        assertEquals(1.0f, overFractions.physicalFraction ?: -1f, 0.0001f)

        // Uncounted
        val uncountedFractions = DashboardAnalyticsUtils.computeMiniReconciliationFractions(
            closingQty = 50.0,
            physicalQty = null,
            safetyQty = 25.0,
        )
        assertNull(uncountedFractions.physicalFraction)
        assertEquals(1.0f, uncountedFractions.closingFraction, 0.0001f)
        assertEquals(0.5f, uncountedFractions.safetyFraction, 0.0001f)
    }

    @Test
    fun computeDistributionSegments_aggregatesSortsAndComputesPercentages() {
        val segments = DashboardAnalyticsUtils.computeDistributionSegments(
            listOf(
                "Location B" to 400.0,
                "Location A" to 300.0,
                "Location A" to 200.0,
                "Empty Rack" to 0.0,
            )
        )
        assertEquals(2, segments.size)
        assertEquals("Location A", segments[0].label)
        assertEquals(500.0, segments[0].quantity, 0.0001)
        assertEquals(56, segments[0].percentage)
        assertEquals("Location B", segments[1].label)
        assertEquals(400.0, segments[1].quantity, 0.0001)
        assertEquals(44, segments[1].percentage)
    }
}
