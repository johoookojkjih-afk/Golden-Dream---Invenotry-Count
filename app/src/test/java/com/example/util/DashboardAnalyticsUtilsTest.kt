package com.example.util

import com.example.data.model.CountHistory
import com.example.data.model.InventoryItem
import com.example.data.model.StockBatch
import com.example.data.model.Warehouse
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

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
        // Shortage: closing 100, physical 75
        val shortFractions = DashboardAnalyticsUtils.computeMiniReconciliationFractions(
            closingQty = 100.0,
            physicalQty = 75.0,
        )
        assertEquals(100.0, shortFractions.scaleMax, 0.0001)
        assertEquals(1.0f, shortFractions.closingFraction, 0.0001f)
        assertEquals(0.75f, shortFractions.physicalFraction ?: -1f, 0.0001f)

        // Overage: closing 80, physical 100 -> scaleMax becomes 100
        val overFractions = DashboardAnalyticsUtils.computeMiniReconciliationFractions(
            closingQty = 80.0,
            physicalQty = 100.0,
        )
        assertEquals(100.0, overFractions.scaleMax, 0.0001)
        assertEquals(0.8f, overFractions.closingFraction, 0.0001f)
        assertEquals(1.0f, overFractions.physicalFraction ?: -1f, 0.0001f)

        // Uncounted
        val uncountedFractions = DashboardAnalyticsUtils.computeMiniReconciliationFractions(
            closingQty = 50.0,
            physicalQty = null,
        )
        assertNull(uncountedFractions.physicalFraction)
        assertEquals(1.0f, uncountedFractions.closingFraction, 0.0001f)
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

    @Test
    fun computeInventoryAccuracy_returnsEmptyWhenNoCountedItems() {
        val summary = DashboardAnalyticsUtils.computeInventoryAccuracy(
            items = listOf(
                InventoryItem(id = "1", sku = "A1", name = "Item 1", inStockQty = 50.0, physicalCountQty = null),
            ),
            warehouses = emptyList(),
        )
        assertEquals(0, summary.totalCountedSkus)
        assertEquals(0.0, summary.overallAccuracyPercent, 0.0001)
        assertTrue(summary.warehouseAccuracies.isEmpty())
    }

    @Test
    fun computeInventoryAccuracy_classifiesExactMinorMajorAndAggregatesByWarehouse() {
        val warehouses = listOf(
            Warehouse(id = "wh_main", name = "Main Depot"),
            Warehouse(id = "wh_cold", name = "Cold Room"),
        )
        val items = listOf(
            // Main Depot: 2 exact, 1 minor (1% off), 1 major (zero ERP balance with 5 counted) -> 50% accuracy
            InventoryItem(
                id = "1",
                sku = "AER00001",
                warehouseId = "wh_main",
                warehouseName = "Old Name",
                inStockQty = 100.0,
                physicalCountQty = 100.0,
            ),
            InventoryItem(
                id = "2",
                sku = "AER00002",
                warehouseId = "wh_main",
                warehouseName = "Main Depot",
                inStockQty = 100.0,
                physicalCountQty = 98.0, // exactly 2% minor variance
            ),
            InventoryItem(
                id = "3",
                sku = "AER00003",
                warehouseId = "wh_main",
                warehouseName = "Main Depot",
                inStockQty = 0.0,
                physicalCountQty = 5.0, // zero closing + non-zero count -> major variance
            ),
            InventoryItem(
                id = "4",
                sku = "AER00004",
                warehouseId = "wh_main",
                warehouseName = "Main Depot",
                inStockQty = 200.0,
                physicalCountQty = 200.0, // exact
            ),
            // Cold Room: 2 exact -> 100% accuracy
            InventoryItem(
                id = "5",
                sku = "AER00005",
                warehouseId = "wh_cold",
                warehouseName = "Cold Room",
                inStockQty = 50.0,
                physicalCountQty = 50.0,
            ),
            InventoryItem(
                id = "6",
                sku = "AER00006",
                warehouseId = "wh_cold",
                warehouseName = "Cold Room",
                inStockQty = 12.375,
                physicalCountQty = 12.375,
            ),
            // Uncounted item ignored
            InventoryItem(
                id = "7",
                sku = "AER00007",
                warehouseId = "wh_cold",
                warehouseName = "Cold Room",
                inStockQty = 90.0,
                physicalCountQty = null,
            ),
        )

        val summary = DashboardAnalyticsUtils.computeInventoryAccuracy(items, warehouses)
        assertEquals(6, summary.totalCountedSkus)
        assertEquals(4, summary.matchedSkus)
        assertEquals(1, summary.minorVarianceSkus)
        assertEquals(1, summary.majorVarianceSkus)
        assertEquals(66.7, summary.overallAccuracyPercent, 0.0001)
        assertEquals(4f / 6f, summary.exactFraction, 0.0001f)
        assertEquals(1f / 6f, summary.minorFraction, 0.0001f)
        assertEquals(1f / 6f, summary.majorFraction, 0.0001f)

        assertEquals(2, summary.warehouseAccuracies.size)
        // Sorted descending by accuracyPercent: Cold Room (100%) then Main Depot (50%)
        val cold = summary.warehouseAccuracies[0]
        assertEquals("wh_cold", cold.warehouseId)
        assertEquals("Cold Room", cold.warehouseName)
        assertEquals(2, cold.countedSkus)
        assertEquals(2, cold.matchedSkus)
        assertEquals(100.0, cold.accuracyPercent, 0.0001)

        val main = summary.warehouseAccuracies[1]
        assertEquals("wh_main", main.warehouseId)
        assertEquals("Main Depot", main.warehouseName)
        assertEquals(4, main.countedSkus)
        assertEquals(2, main.matchedSkus)
        assertEquals(1, main.minorVarianceSkus)
        assertEquals(1, main.majorVarianceSkus)
        assertEquals(50.0, main.accuracyPercent, 0.0001)
    }

    @Test
    fun computeDailyAuditTrend_buildsChronologicalWindowAndComputesDailyMatchRate() {
        val tz = TimeZone.getTimeZone("UTC")
        val nowCal = Calendar.getInstance(tz).apply {
            set(2026, Calendar.APRIL, 20, 14, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val twoDaysAgo = Calendar.getInstance(tz).apply {
            set(2026, Calendar.APRIL, 18, 9, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val history = listOf(
            CountHistory(
                id = "h1",
                status = "MATCH",
                variance = 0.0,
                countedAt = Timestamp(Date(nowCal.timeInMillis)),
            ),
            CountHistory(
                id = "h2",
                status = "SHORT",
                variance = -4.0,
                countedAt = Timestamp(Date(nowCal.timeInMillis - 60_000L)),
            ),
            CountHistory(
                id = "h3",
                status = "MATCH",
                variance = 0.0,
                countedAt = Timestamp(Date(twoDaysAgo.timeInMillis)),
            ),
        )

        val trend = DashboardAnalyticsUtils.computeDailyAuditTrend(
            history = history,
            days = 7,
            nowMillis = nowCal.timeInMillis,
            timeZone = tz,
        )

        assertEquals(7, trend.size)
        assertEquals("2026-04-14", trend.first().dayKey)
        assertEquals("2026-04-20", trend.last().dayKey)

        val day18 = trend.first { it.dayKey == "2026-04-18" }
        assertEquals(1, day18.auditCount)
        assertEquals(1, day18.matchedCount)
        assertEquals(0, day18.varianceCount)
        assertEquals(100.0, day18.accuracyPercent, 0.0001)

        val day19 = trend.first { it.dayKey == "2026-04-19" }
        assertEquals(0, day19.auditCount)
        assertEquals(0.0, day19.accuracyPercent, 0.0001)

        val day20 = trend.last()
        assertEquals(2, day20.auditCount)
        assertEquals(1, day20.matchedCount)
        assertEquals(1, day20.varianceCount)
        assertEquals(50.0, day20.accuracyPercent, 0.0001)
    }

    @Test
    fun computeTopVarianceTornado_ranksNonZeroVariancesByAbsoluteMagnitude() {
        val items = listOf(
            InventoryItem(id = "1", sku = "AER00001", name = "Exact Match", inStockQty = 50.0, physicalCountQty = 50.0),
            InventoryItem(id = "2", sku = "AER00002", name = "Pending", inStockQty = 50.0, physicalCountQty = null),
            InventoryItem(id = "3", sku = "AER00003", name = "Small Extra", inStockQty = 10.0, physicalCountQty = 12.5),
            InventoryItem(id = "4", sku = "AER00004", name = "Large Short", inStockQty = 100.0, physicalCountQty = 75.0),
            InventoryItem(id = "5", sku = "AER00005", name = "Medium Extra", inStockQty = 40.0, physicalCountQty = 55.25),
        )

        val entries = DashboardAnalyticsUtils.computeTopVarianceTornado(items, limit = 2)
        assertEquals(2, entries.size)
        assertEquals("AER00004", entries[0].sku)
        assertEquals(-25.0, entries[0].variance, 0.0001)
        assertEquals("AER00005", entries[1].sku)
        assertEquals(15.25, entries[1].variance, 0.0001)
    }
}
