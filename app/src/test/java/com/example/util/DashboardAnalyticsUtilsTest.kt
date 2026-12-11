package com.example.util

import com.example.data.model.AbcPriorityClass
import com.example.data.model.CountHistory
import com.example.data.model.InventoryItem
import com.example.data.model.LocationCountBreakdown
import com.example.data.model.StockBatch
import com.example.data.model.Warehouse
import com.example.data.model.Workspace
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

    @Test
    fun computeAbcClassAnalytics_computesCompletionAndAccuracyPerClass() {
        val items = listOf(
            InventoryItem(id = "1", sku = "A1", abcClass = "A", inStockQty = 100.0, physicalCountQty = 100.0),
            InventoryItem(id = "2", sku = "A2", abcClass = "A", inStockQty = 50.0, physicalCountQty = 45.0),
            InventoryItem(id = "3", sku = "B1", abcClass = "B", inStockQty = 30.0, physicalCountQty = 30.0),
            InventoryItem(id = "4", sku = "B2", abcClass = "B", inStockQty = 20.0, physicalCountQty = null),
            InventoryItem(id = "5", sku = "C1", abcClass = "C", inStockQty = 10.0, physicalCountQty = null),
        )

        val abc = DashboardAnalyticsUtils.computeAbcClassAnalytics(items)
        assertEquals(3, abc.size)
        val classA = abc.first { it.abcClass == AbcPriorityClass.A }
        assertEquals(2, classA.skuCount)
        assertEquals(2, classA.countedSkus)
        assertEquals(1, classA.matchedSkus)
        assertEquals(100.0, classA.completionPercent, 0.0001)
        assertEquals(50.0, classA.accuracyPercent, 0.0001)
        assertEquals(-5.0, classA.netVariance, 0.0001)

        val classB = abc.first { it.abcClass == AbcPriorityClass.B }
        assertEquals(2, classB.skuCount)
        assertEquals(1, classB.countedSkus)
        assertEquals(50.0, classB.completionPercent, 0.0001)
        assertEquals(100.0, classB.accuracyPercent, 0.0001)
    }

    @Test
    fun computeTopLocations_mergesLocationCountsAndFallbackItemLocations() {
        val items = listOf(
            InventoryItem(
                id = "1",
                sku = "LOC1",
                warehouseName = "Main Depot",
                location = "Rack A",
                inStockQty = 40.0,
                physicalCountQty = 35.0,
            ),
            InventoryItem(
                id = "2",
                sku = "LOC2",
                warehouseName = "Main Depot",
                inStockQty = 60.0,
                physicalCountQty = 60.0,
                locationCounts = listOf(
                    LocationCountBreakdown(locationName = "Rack A", warehouseName = "Main Depot", quantity = 25.0),
                    LocationCountBreakdown(locationName = "Rack B", warehouseName = "Main Depot", quantity = 35.0),
                ),
            ),
        )

        val locs = DashboardAnalyticsUtils.computeTopLocations(items, limit = 5)
        assertEquals(2, locs.size)
        assertEquals("Rack A", locs[0].locationName)
        assertEquals(60.0, locs[0].stockUnits, 0.0001)
        assertEquals(2, locs[0].skuCount)
        assertEquals(1, locs[0].shortageSkus)
        assertEquals("Rack B", locs[1].locationName)
        assertEquals(35.0, locs[1].stockUnits, 0.0001)
    }

    @Test
    fun computeOperatorAuditSummaries_andConditionSplit_aggregateCorrectly() {
        val history = listOf(
            CountHistory(id = "h1", countedByName = "Alice", status = "MATCH", physicalCountQty = 20.0),
            CountHistory(id = "h2", countedByName = "Alice", status = "SHORT", physicalCountQty = 10.0),
            CountHistory(id = "h3", countedByName = "Bob", status = "MATCH", physicalCountQty = 50.0),
        )
        val ops = DashboardAnalyticsUtils.computeOperatorAuditSummaries(history)
        assertEquals(2, ops.size)
        assertEquals("Alice", ops[0].operatorName)
        assertEquals(2, ops[0].auditCount)
        assertEquals(50.0, ops[0].accuracyPercent, 0.0001)

        val split = DashboardAnalyticsUtils.computeConditionSplit(
            listOf(
                InventoryItem(id = "1", inStockQty = 50.0, physicalCountQty = 50.0, goodCountQty = 45.0, damagedCountQty = 5.0),
                InventoryItem(id = "2", inStockQty = 50.0, physicalCountQty = 50.0),
            )
        )
        assertEquals(95.0, split.goodUnits, 0.0001)
        assertEquals(5.0, split.damagedUnits, 0.0001)
        assertEquals(95.0, split.usablePercent, 0.0001)
        assertEquals(1, split.itemsWithDamage)
    }

    @Test
    fun computeReorderAndExpiryAlerts_and_formatShareText_prioritizeDeficitsAndExpiry() {
        val items = listOf(
            InventoryItem(
                id = "i1",
                sku = "SOL-01",
                name = "Acetone Drum",
                warehouseName = "Main",
                uom = "kg",
                inStockQty = 80.0,
                physicalCountQty = 25.0,
                minOrderQty = 100.0,
            ),
            InventoryItem(
                id = "i2",
                sku = "RES-02",
                name = "Alkyd Resin",
                warehouseName = "Main",
                uom = "kg",
                inStockQty = 40.0,
                physicalCountQty = null,
                minOrderQty = 50.0,
            ),
            InventoryItem(
                id = "i3",
                sku = "PIG-03",
                name = "White Pigment",
                uom = "kg",
                inStockQty = 30.0,
                physicalCountQty = 65.0,
                minOrderQty = 50.0,
            ),
            InventoryItem(
                id = "i4",
                sku = "NO-MIN",
                name = "Zero Stock No Threshold",
                inStockQty = 0.0,
                minOrderQty = 0.0,
            ),
        )
        val batches = listOf(
            StockBatch(
                id = "b_exp",
                itemId = "i1",
                sku = "SOL-01",
                itemName = "Acetone Drum",
                batchNumber = "LOT-EXP",
                expiryDate = isoDateOffset(-3),
                quantity = 10.0,
                uom = "kg",
            ),
            StockBatch(
                id = "b_soon",
                itemId = "i2",
                sku = "RES-02",
                itemName = "Alkyd Resin",
                batchNumber = "LOT-SOON",
                expiryDate = isoDateOffset(12),
                quantity = 20.0,
                uom = "kg",
            ),
            StockBatch(
                id = "b_zero",
                itemId = "i2",
                sku = "RES-02",
                batchNumber = "LOT-EMPTY",
                expiryDate = isoDateOffset(5),
                quantity = 0.0,
                uom = "kg",
            ),
            StockBatch(
                id = "b_ok",
                itemId = "i3",
                sku = "PIG-03",
                itemName = "White Pigment",
                batchNumber = "LOT-OK",
                expiryDate = isoDateOffset(120),
                quantity = 50.0,
                uom = "kg",
            ),
        )

        val summary = DashboardAnalyticsUtils.computeReorderAndExpiryAlerts(items, batches)
        assertEquals(2, summary.lowStockItems.size)
        assertEquals(2, summary.expiryAlertBatches.size)
        assertEquals(4, summary.totalAlerts)

        // Largest % deficit sorts first: i1 has 75/100 (75%), i2 has 10/50 (20%)
        assertEquals("SOL-01", summary.lowStockItems[0].sku)
        assertEquals(75.0, summary.lowStockItems[0].deficitQty, 0.0001)
        assertTrue(summary.lowStockItems[0].usesPhysicalCount)

        assertEquals("RES-02", summary.lowStockItems[1].sku)
        assertEquals(10.0, summary.lowStockItems[1].deficitQty, 0.0001)
        assertTrue(!summary.lowStockItems[1].usesPhysicalCount)

        // Expired lot first, then expiring soon; zero-qty and valid lots excluded
        assertEquals("LOT-EXP", summary.expiryAlertBatches[0].batchNumber)
        assertEquals("LOT-SOON", summary.expiryAlertBatches[1].batchNumber)

        val shareText = DashboardAnalyticsUtils.formatReorderShareText("Lahore Plant", summary)
        assertTrue(shareText.contains("Lahore Plant"))
        assertTrue(shareText.contains("SOL-01"))
        assertTrue(shareText.contains("+75 kg"))
        assertTrue(shareText.contains("LOT-EXP"))
        assertTrue(shareText.contains("LOT-SOON"))
    }

    @Test
    fun computeSessionTeamPerformance_computesCountsAccuracyAndLastActiveForSession() {
        val t1 = 1_770_000_100_000L
        val t2 = 1_770_000_500_000L
        val tOld = 1_760_000_000_000L
        val ws = Workspace(
            id = "ws1",
            activeSessionId = "sess_q1",
            memberNames = mapOf("u_bilal" to "Bilal"),
        )
        val items = listOf(
            InventoryItem(
                id = "i1",
                sku = "S1",
                inStockQty = 10.0,
                physicalCountQty = 10.0,
                countSessionId = "sess_q1",
                countedByUid = "u_ayesha",
                countedByName = "Ayesha",
                lastCountedAt = Timestamp(Date(t1)),
            ),
            InventoryItem(
                id = "i2",
                sku = "S2",
                inStockQty = 20.0,
                physicalCountQty = 18.0,
                countSessionId = "sess_q1",
                countedByUid = "u_ayesha",
                countedByName = "Ayesha",
                lastCountedAt = Timestamp(Date(t2)),
            ),
            InventoryItem(
                id = "i3",
                sku = "S3",
                inStockQty = 30.0,
                physicalCountQty = 30.0,
                countSessionId = "sess_q1",
                countedByUid = "u_bilal",
                countedByName = "",
                lastCountedAt = Timestamp(Date(t1)),
            ),
            // Different session item ignored
            InventoryItem(
                id = "i4",
                sku = "S4",
                inStockQty = 5.0,
                physicalCountQty = 5.0,
                countSessionId = "sess_old",
                countedByUid = "u_bilal",
                countedByName = "Bilal",
                lastCountedAt = Timestamp(Date(tOld)),
            ),
        )
        val history = listOf(
            CountHistory(
                id = "h_old",
                sessionId = "sess_old",
                countedByUid = "u_bilal",
                countedByName = "Bilal",
                countedAt = Timestamp(Date(tOld)),
            ),
        )

        val rows = DashboardAnalyticsUtils.computeSessionTeamPerformance(items, history, ws)
        assertEquals(2, rows.size)
        assertEquals("Ayesha", rows[0].staffName)
        assertEquals(2, rows[0].skusCounted)
        assertEquals(1, rows[0].matchedSkus)
        assertEquals(50.0, rows[0].accuracyPercent, 0.0001)
        assertEquals(t2, rows[0].lastActiveAtMillis)

        assertEquals("Bilal", rows[1].staffName)
        assertEquals(1, rows[1].skusCounted)
        assertEquals(100.0, rows[1].accuracyPercent, 0.0001)
        assertEquals(t1, rows[1].lastActiveAtMillis)
    }
}


