package com.example.util

import com.example.data.model.InventoryItem
import com.example.data.model.LocationCountBreakdown
import com.example.data.model.StockBatch
import com.example.data.model.Workspace
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class AuditAndMergeUtilsTest {

    @Test
    fun buildAuditReadinessReport_detectsPendingAndMissingBatchOrLocation() {
        val itemComplete = InventoryItem(
            id = "i1",
            sku = "SKU-001",
            name = "Titanium Dioxide",
            warehouseId = "wh1",
            location = "Rack A1",
            physicalCountQty = 100.0,
        )
        val itemMissingBatchOnly = InventoryItem(
            id = "i2",
            sku = "SKU-002",
            name = "Resin Base",
            warehouseId = "wh1",
            location = "",
            locationCounts = listOf(LocationCountBreakdown(locationName = "Bay B2", quantity = 50.0)),
            physicalCountQty = 50.0,
        )
        val itemMissingLocAndBatch = InventoryItem(
            id = "i3",
            sku = "SKU-003",
            name = "Solvent X",
            warehouseId = "wh2",
            location = "",
            physicalCountQty = 25.0,
        )
        val itemPending = InventoryItem(
            id = "i4",
            sku = "SKU-004",
            name = "Pigment Blue",
            warehouseId = "wh1",
            location = "",
            physicalCountQty = null,
        )

        val batchesByItem = mapOf(
            "i1" to listOf(StockBatch(id = "b1", itemId = "i1", batchNumber = "LOT-99", quantity = 100.0)),
            "i3" to listOf(StockBatch(id = "b2", itemId = "i3", batchNumber = "   ", quantity = 25.0)),
        )
        val ws = Workspace(id = "ws1", activeSessionScopeWarehouseId = "wh1")

        val report = AuditAndMergeUtils.buildAuditReadinessReport(
            items = listOf(itemComplete, itemMissingBatchOnly, itemMissingLocAndBatch, itemPending),
            batchesByItemId = batchesByItem,
            activeWorkspace = ws,
        )

        assertEquals(4, report.totalSkus)
        assertEquals(3, report.countedSkus)
        assertEquals(listOf(itemPending), report.pendingSkus)
        assertEquals(1, report.scopedPendingCount)
        assertFalse(report.isReadyToLock)
        assertEquals(2, report.incompleteWarnings.size)

        // Item missing BOTH batch & location sorts first
        assertEquals("i3", report.incompleteWarnings[0].item.id)
        assertTrue(report.incompleteWarnings[0].missingBatch)
        assertTrue(report.incompleteWarnings[0].missingLocation)

        // Item missing batch only comes second
        assertEquals("i2", report.incompleteWarnings[1].item.id)
        assertTrue(report.incompleteWarnings[1].missingBatch)
        assertFalse(report.incompleteWarnings[1].missingLocation)
    }

    @Test
    fun buildAuditReadinessReport_isReadyWhenAllCountedHaveBatchAndLocationAndZeroPending() {
        val readyItem = InventoryItem(
            id = "i1",
            sku = "SKU-010",
            name = "Caustic Soda",
            location = "Silo 1",
            physicalCountQty = 200.0,
        )
        val report = AuditAndMergeUtils.buildAuditReadinessReport(
            items = listOf(readyItem),
            batchesByItemId = mapOf(
                "i1" to listOf(StockBatch(id = "b1", itemId = "i1", batchNumber = "CS-2026", quantity = 200.0))
            ),
        )
        assertTrue(report.isReadyToLock)
        assertTrue(report.pendingSkus.isEmpty())
        assertTrue(report.incompleteWarnings.isEmpty())
    }

    @Test
    fun mergeLocationCountsConcurrent_combinesDifferentLocationsWithoutOverwriting() {
        val locA = LocationCountBreakdown(locationName = "Location A", warehouseId = "w1", quantity = 500.0)
        val locB = LocationCountBreakdown(locationName = "Location B", warehouseId = "w1", quantity = 400.0)

        val merged = AuditAndMergeUtils.mergeLocationCountsConcurrent(
            serverLocations = listOf(locA),
            incomingLocations = listOf(locB),
            initialLocations = emptyList(),
        )

        assertEquals(2, merged.size)
        assertEquals(900.0, merged.sumOf { it.quantity }, 0.0001)
        assertEquals("Location A", merged[0].locationName)
        assertEquals("Location B", merged[1].locationName)
    }

    @Test
    fun mergeLocationCountsConcurrent_preservesConcurrentEditToUntouchedRowAndAppliesExplicitDelete() {
        val initialA = LocationCountBreakdown(locationName = "Rack A", warehouseId = "w1", quantity = 100.0)
        val serverUpdatedA = LocationCountBreakdown(locationName = "Rack A", warehouseId = "w1", quantity = 150.0)
        val addedB = LocationCountBreakdown(locationName = "Rack B", warehouseId = "w2", quantity = 400.0)

        // Worker B didn't touch Rack A and added Rack B -> keeps server's updated Rack A (150) + Rack B (400) = 550
        val mergedAdd = AuditAndMergeUtils.mergeLocationCountsConcurrent(
            serverLocations = listOf(serverUpdatedA),
            incomingLocations = listOf(initialA, addedB),
            initialLocations = listOf(initialA),
        )
        assertEquals(2, mergedAdd.size)
        assertEquals(150.0, mergedAdd.first { it.locationName == "Rack A" }.quantity, 0.0001)
        assertEquals(400.0, mergedAdd.first { it.locationName == "Rack B" }.quantity, 0.0001)
        assertEquals(550.0, mergedAdd.sumOf { it.quantity }, 0.0001)

        // Worker B intentionally deleted Rack A -> Rack A is removed while keeping any other server row
        val mergedDelete = AuditAndMergeUtils.mergeLocationCountsConcurrent(
            serverLocations = listOf(serverUpdatedA, addedB),
            incomingLocations = listOf(addedB),
            initialLocations = listOf(initialA, addedB),
        )
        assertEquals(1, mergedDelete.size)
        assertEquals("Rack B", mergedDelete[0].locationName)
    }

    @Test
    fun mergeLocationCountsConcurrent_preservesMultipleEntriesForSameLocationAcrossSaves() {
        val d1First = LocationCountBreakdown(
            locationName = "D-1",
            warehouseId = "wh1",
            warehouseName = "Main Warehouse",
            quantity = 250.0,
            uom = "kg",
            packageSummary = "10 ctn × 25 kg",
        )
        val d1Second = LocationCountBreakdown(
            locationName = "D-1",
            warehouseId = "wh1",
            warehouseName = "Main Warehouse",
            quantity = 125.0,
            uom = "kg",
            packageSummary = "5 ctn × 25 kg",
        )
        val d1Third = LocationCountBreakdown(
            locationName = "D-1",
            warehouseId = "wh1",
            warehouseName = "Main Warehouse",
            quantity = 75.0,
            uom = "kg",
            packageSummary = "3 ctn × 25 kg",
        )

        // First save: D-1 once; second save: user adds another D-1 entry -> both kept
        val afterSecondSave = AuditAndMergeUtils.mergeLocationCountsConcurrent(
            serverLocations = listOf(d1First),
            incomingLocations = listOf(d1First, d1Second),
            initialLocations = listOf(d1First),
        )
        assertEquals(2, afterSecondSave.size)
        assertEquals(375.0, afterSecondSave.sumOf { it.quantity }, 0.0001)
        assertEquals("10 ctn × 25 kg", afterSecondSave[0].packageSummary)
        assertEquals("5 ctn × 25 kg", afterSecondSave[1].packageSummary)

        // Third save: user adds a third D-1 entry -> all 3 preserved
        val afterThirdSave = AuditAndMergeUtils.mergeLocationCountsConcurrent(
            serverLocations = afterSecondSave,
            incomingLocations = afterSecondSave + d1Third,
            initialLocations = afterSecondSave,
        )
        assertEquals(3, afterThirdSave.size)
        assertEquals(450.0, afterThirdSave.sumOf { it.quantity }, 0.0001)

        // Editing the second D-1 entry keeps the first and third untouched
        val editedSecond = d1Second.copy(quantity = 150.0, packageSummary = "6 ctn × 25 kg")
        val afterEdit = AuditAndMergeUtils.mergeLocationCountsConcurrent(
            serverLocations = afterThirdSave,
            incomingLocations = listOf(d1First, editedSecond, d1Third),
            initialLocations = afterThirdSave,
        )
        assertEquals(3, afterEdit.size)
        assertEquals(250.0, afterEdit[0].quantity, 0.0001)
        assertEquals(150.0, afterEdit[1].quantity, 0.0001)
        assertEquals(75.0, afterEdit[2].quantity, 0.0001)

        // Deleting one D-1 entry removes only that slot and keeps the remaining entries
        val afterDelete = AuditAndMergeUtils.mergeLocationCountsConcurrent(
            serverLocations = afterEdit,
            incomingLocations = listOf(d1First, d1Third),
            initialLocations = afterEdit,
        )
        assertEquals(2, afterDelete.size)
        assertEquals(325.0, afterDelete.sumOf { it.quantity }, 0.0001)
    }

    @Test
    fun mergeLocationCountsConcurrent_concurrentWorkersAddingSameLocationKeepBothRows() {
        val existingD1 = LocationCountBreakdown(
            locationName = "D-1",
            warehouseId = "wh1",
            quantity = 100.0,
            packageSummary = "4 ctn × 25 kg",
        )
        val workerBD1 = LocationCountBreakdown(
            locationName = "D-1",
            warehouseId = "wh1",
            quantity = 50.0,
            packageSummary = "2 ctn × 25 kg",
        )
        val workerCD1 = LocationCountBreakdown(
            locationName = "D-1",
            warehouseId = "wh1",
            quantity = 75.0,
            packageSummary = "3 ctn × 25 kg",
        )

        val merged = AuditAndMergeUtils.mergeLocationCountsConcurrent(
            serverLocations = listOf(existingD1, workerBD1),
            incomingLocations = listOf(existingD1, workerCD1),
            initialLocations = listOf(existingD1),
        )
        assertEquals(3, merged.size)
        assertEquals(225.0, merged.sumOf { it.quantity }, 0.0001)
    }

    @Test
    fun formatRecentTeammateCountBanner_respectsActorAndFiveMinuteWindow() {
        val now = 1_700_000_000_000L
        val justNowItem = InventoryItem(
            id = "i1",
            physicalCountQty = 120.0,
            countedByUid = "uid_worker_a",
            countedByName = "Ayesha",
            lastCountedAt = Timestamp(Date(now - 25_000L)),
        )
        assertEquals(
            "Recently counted by Ayesha just now",
            AuditAndMergeUtils.formatRecentTeammateCountBanner(justNowItem, "uid_worker_b", now),
        )
        // Own count shows no banner
        assertNull(
            AuditAndMergeUtils.formatRecentTeammateCountBanner(justNowItem, "uid_worker_a", now),
        )

        val threeMinItem = justNowItem.copy(lastCountedAt = Timestamp(Date(now - 3 * 60_000L)))
        assertEquals(
            "Recently counted by Ayesha 3 min ago",
            AuditAndMergeUtils.formatRecentTeammateCountBanner(threeMinItem, "uid_worker_b", now),
        )

        val staleItem = justNowItem.copy(lastCountedAt = Timestamp(Date(now - 6 * 60_000L)))
        assertNull(
            AuditAndMergeUtils.formatRecentTeammateCountBanner(staleItem, "uid_worker_b", now),
        )
    }

    @Test
    fun exceedsTolerancePct_and_computeVariancePct_detectThresholdAccurately() {
        assertEquals(0.0, AuditAndMergeUtils.computeVariancePct(100.0, 100.0), 0.001)
        assertEquals(5.0, AuditAndMergeUtils.computeVariancePct(100.0, 95.0), 0.001)
        assertFalse(AuditAndMergeUtils.exceedsTolerancePct(100.0, 95.0, 5.0))
        assertTrue(AuditAndMergeUtils.exceedsTolerancePct(100.0, 94.9, 5.0))
        assertTrue(AuditAndMergeUtils.exceedsTolerancePct(0.0, 1.0, 5.0))
        assertFalse(AuditAndMergeUtils.exceedsTolerancePct(0.0, 0.0, 5.0))
    }

    @Test
    fun sortBatchesFefo_and_findPrimaryFefoBatchId_prioritizeEarliestActiveExpiry() {
        val noExpiry = StockBatch(id = "b_no", itemId = "i1", batchNumber = "LOT-NOEXP", expiryDate = "", receivedDate = "2025-01-01", quantity = 50.0)
        val laterExp = StockBatch(id = "b_later", itemId = "i1", batchNumber = "LOT-2029", expiryDate = "2029-12-01", quantity = 30.0)
        val earliestActive = StockBatch(id = "b_first", itemId = "i1", batchNumber = "LOT-2028", expiryDate = "2028-06-01", quantity = 20.0)
        val zeroQtyExp = StockBatch(id = "b_zero", itemId = "i1", batchNumber = "LOT-2027", expiryDate = "2027-06-01", quantity = 0.0)
        val expiredOld = StockBatch(id = "b_exp", itemId = "i1", batchNumber = "LOT-EXP", expiryDate = "2020-01-01", quantity = 10.0)

        val sorted = AuditAndMergeUtils.sortBatchesFefo(listOf(noExpiry, laterExp, zeroQtyExp, earliestActive, expiredOld))
        assertEquals(listOf("b_exp", "b_zero", "b_first", "b_later", "b_no"), sorted.map { it.id })

        // Primary FEFO skips expired & 0-qty lots and picks earliest active non-expired lot
        assertEquals("b_first", AuditAndMergeUtils.findPrimaryFefoBatchId(sorted))
        assertEquals(setOf("b_first"), AuditAndMergeUtils.findPrimaryFefoBatchIdsByItemId(sorted))
    }

    @Test
    fun buildAuditReadinessReport_blocksLockWhenRecountRequiredPending() {
        val item = InventoryItem(
            id = "i1",
            sku = "CHM-10",
            name = "Peroxide",
            location = "Bay 1",
            inStockQty = 100.0,
            physicalCountQty = 80.0,
            recountRequired = true,
            varianceReason = "Spillage / Evaporation / Loss",
        )
        val report = AuditAndMergeUtils.buildAuditReadinessReport(
            items = listOf(item),
            batchesByItemId = mapOf(
                "i1" to listOf(StockBatch(id = "b1", itemId = "i1", batchNumber = "L1", quantity = 80.0))
            ),
        )
        assertFalse(report.isReadyToLock)
        assertEquals(listOf(item), report.recountRequiredItems)
    }

    @Test
    fun auditPdfReportGenerator_buildReportModel_includesReasonAccuracyAndCountedRows() {
        val ws = Workspace(id = "ws1", name = "Lahore Plant", activeSessionTitle = "Q4 Sign-Off", varianceTolerancePct = 3.0)
        val counted = InventoryItem(
            id = "i1",
            sku = "A-01",
            name = "Solvent",
            uom = "kg",
            inStockQty = 100.0,
            physicalCountQty = 90.0,
            goodCountQty = 88.0,
            damagedCountQty = 2.0,
            varianceReason = "Damaged / Leaking Container",
            recountRequired = true,
            countedByName = "Zain",
        )
        val matched = InventoryItem(
            id = "i2",
            sku = "B-02",
            name = "Resin",
            uom = "kg",
            inStockQty = 50.0,
            physicalCountQty = 50.0,
            countedByName = "Ayesha",
        )
        val uncounted = InventoryItem(id = "i3", sku = "C-03", name = "Dye", physicalCountQty = null)

        val model = AuditPdfReportGenerator.buildReportModel(ws, listOf(counted, matched, uncounted), Date(1_770_000_000_000L))
        assertEquals("Lahore Plant", model.workspaceName)
        assertEquals("Q4 Sign-Off", model.sessionTitle)
        assertEquals("3%", model.toleranceLabel)
        assertEquals(50, model.overallAccuracyPercent)
        assertEquals(2, model.countedSkus)
        assertEquals(3, model.totalSkus)
        assertEquals(1, model.recountPendingSkus)
        assertEquals(2, model.rows.size)
        assertEquals("Damaged / Leaking Container [RECOUNT]", model.rows[0].reason)
        assertEquals("Matched", model.rows[1].reason)
    }

    @Test
    fun findDuplicateBatch_matchesSameSkuAndWarehouseCaseInsensitivelyAndRespectsExclusions() {
        val batches = listOf(
            StockBatch(
                id = "b1",
                itemId = "item1",
                batchNumber = "LOT-2026-A",
                warehouseId = "wh1",
                warehouseName = "Main Warehouse",
                quantity = 50.0,
            ),
            StockBatch(
                id = "b2",
                itemId = "item1",
                batchNumber = "LOT-2026-B",
                warehouseId = "wh2",
                warehouseName = "Cold Room",
                quantity = 20.0,
            ),
        )

        val match = AuditAndMergeUtils.findDuplicateBatch(
            batches = batches,
            itemId = "item1",
            batchNumber = "  lot-2026-a ",
            warehouseId = "wh1",
            warehouseName = "Main Warehouse",
        )
        assertEquals("b1", match?.id)

        // Different warehouse with same batch number is allowed
        val otherWhMatch = AuditAndMergeUtils.findDuplicateBatch(
            batches = batches,
            itemId = "item1",
            batchNumber = "LOT-2026-A",
            warehouseId = "wh2",
            warehouseName = "Cold Room",
        )
        assertNull(otherWhMatch)

        // Editing the same batch excludes its own ID
        val selfExcluded = AuditAndMergeUtils.findDuplicateBatch(
            batches = batches,
            itemId = "item1",
            batchNumber = "LOT-2026-A",
            warehouseId = "wh1",
            warehouseName = "Main Warehouse",
            excludeBatchId = "b1",
        )
        assertNull(selfExcluded)
    }

    @Test
    fun workspace_supervisorRole_grantsSupervisorPermissionsWithoutOwnerStatus() {
        val ws = Workspace(
            id = "ws1",
            ownerId = "owner_1",
            memberUids = listOf("owner_1", "sup_1", "worker_1", "blocked_sup"),
            supervisorUids = listOf("sup_1", "blocked_sup"),
            blockedMemberUids = listOf("blocked_sup"),
            teamAllowedModules = listOf("STOCK_COUNT"),
        )

        assertTrue(ws.isOwner("owner_1"))
        assertFalse(ws.isOwner("sup_1"))
        assertTrue(ws.isSupervisor("sup_1"))
        assertFalse(ws.isSupervisor("owner_1"))
        assertFalse(ws.isSupervisor("worker_1"))
        assertFalse(ws.isSupervisor("blocked_sup"))

        assertTrue(ws.isSupervisorOrOwner("owner_1"))
        assertTrue(ws.isSupervisorOrOwner("sup_1"))
        assertFalse(ws.isSupervisorOrOwner("worker_1"))
        assertFalse(ws.isSupervisorOrOwner("blocked_sup"))

        assertTrue(ws.isDestinationAllowed("sup_1", "ITEM_SETUP"))
        assertFalse(ws.isDestinationAllowed("worker_1", "ITEM_SETUP"))
        assertTrue(ws.isDestinationAllowed("worker_1", "STOCK_COUNT"))
        assertFalse(ws.isDestinationAllowed("blocked_sup", "STOCK_COUNT"))
    }
}

