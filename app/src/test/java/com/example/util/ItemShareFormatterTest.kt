package com.example.util

import com.example.data.model.InventoryItem
import com.example.data.model.LocationCountBreakdown
import com.example.data.model.MessageTagPriority
import com.example.data.model.StockBatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ItemShareFormatterTest {

    private val sampleItem = InventoryItem(
        id = "item-1",
        workspaceId = "ws-1",
        sku = "AER00001",
        name = "Aerosol Valve Assembly",
        category = "Valves",
        subCategory = "Actuators",
        abcClass = "A",
        uom = "pcs",
        qtyOfPkg = 300.0,
        inStockQty = 1000.0,
        physicalCountQty = 775.0,
        goodCountQty = 750.0,
        damagedCountQty = 25.0,
        packageSummary = "300 × 2 Ctn = 600 | 150 × 1 Ctn = 150 | 25 × 1 Loose = 25 => Total 775 pcs",
        warehouseId = "wh-main",
        warehouseName = "Main Depot",
        locationCounts = listOf(
            LocationCountBreakdown(
                locationName = "Rack A1",
                warehouseId = "wh-main",
                warehouseName = "Main Depot",
                quantity = 600.0,
                uom = "pcs",
                packageSummary = "2 Ctn × 300 = 600 pcs",
            ),
            LocationCountBreakdown(
                locationName = "Rack B2",
                warehouseId = "wh-main",
                warehouseName = "Main Depot",
                quantity = 175.0,
                uom = "pcs",
            ),
        ),
        countedByName = "Zainab Ali",
    )

    private val sampleBatches = listOf(
        StockBatch(
            id = "b1",
            batchNumber = "LOT-2026-01",
            warehouseId = "wh-main",
            warehouseName = "Main Depot",
            quantity = 600.0,
            uom = "pcs",
            receivedDate = "2026-10-01",
            manufactureDate = "2026-09-15",
            expiryDate = "2028-09-15",
            notes = "Sealed master cartons",
        ),
        StockBatch(
            id = "b2",
            batchNumber = "LOT-2026-02",
            warehouseId = "wh-main",
            warehouseName = "Main Depot",
            quantity = 175.0,
            uom = "pcs",
            receivedDate = "2026-11-10",
            manufactureDate = "",
            expiryDate = "",
            notes = "25 pcs quarantined",
        ),
    )

    @Test
    fun buildExternalShareText_omitsCategoryCycleAndStockSummaryWhileKeepingDetails() {
        val report = ItemShareFormatter.buildExternalShareText(
            item = sampleItem,
            batches = sampleBatches,
            workspaceName = "Karachi Plant 1",
            blindCountMode = false,
            countedAtFormatted = "Nov 26, 2026 · 05:45",
        )

        // Header
        assertTrue(report.contains("Aerosol Valve Assembly (AER00001)"))
        assertTrue(report.contains("UOM: pcs · Package Size: 300 pcs/pkg"))

        // Omitted fields: Category, Sub-category, Count Cycle, and Stock Summary
        assertFalse(report.contains("Category:"))
        assertFalse(report.contains("Valves"))
        assertFalse(report.contains("Actuators"))
        assertFalse(report.contains("Class A"))
        assertFalse(report.contains("Cycle Count"))
        assertFalse(report.contains("STOCK SUMMARY"))
        assertFalse(report.contains("ERP Closing Balance"))
        assertFalse(report.contains("Total Physical Count"))
        assertFalse(report.contains("Good Usable Qty"))
        assertFalse(report.contains("Damaged / Hold Qty"))
        assertFalse(report.contains("Variance:"))
        assertFalse(report.contains("Package Breakdown:"))

        // Warehouse & Location Breakdown
        assertTrue(report.contains("Main Depot: 775 pcs"))
        assertTrue(report.contains("Location — Rack A1 (Main Depot): 600 pcs"))
        assertTrue(report.contains("Location — Rack B2 (Main Depot): 175 pcs"))

        // Batch / Lot Breakdown
        assertTrue(report.contains("Lot LOT-2026-01: 600 pcs"))
        assertTrue(report.contains("Rcvd: 2026-10-01 · Mfg: 2026-09-15 · Exp: 2028-09-15"))
        assertTrue(report.contains("Note: Sealed master cartons"))
        assertTrue(report.contains("Lot LOT-2026-02: 175 pcs"))
        assertTrue(report.contains("No Expiry"))

        // Audit Footer
        assertTrue(report.contains("Counted By: Zainab Ali"))
        assertTrue(report.contains("Last Counted: Nov 26, 2026 · 05:45"))
        assertTrue(report.contains("Workspace: Karachi Plant 1"))
    }

    @Test
    fun buildExternalShareText_masksSystemBalanceInBlindModeWhenUncounted() {
        val uncounted = sampleItem.copy(
            physicalCountQty = null,
            goodCountQty = null,
            damagedCountQty = null,
            locationCounts = emptyList(),
            countedByName = "",
        )
        val report = ItemShareFormatter.buildExternalShareText(
            item = uncounted,
            batches = emptyList(),
            workspaceName = "Karachi Plant 1",
            blindCountMode = true,
            countedAtFormatted = "—",
        )
        assertTrue(report.contains("Primary Warehouse — Main Depot: Hidden (Blind Mode)"))
        assertFalse(report.contains("1000 pcs"))
        assertFalse(report.contains("STOCK SUMMARY"))
    }

    @Test
    fun buildTeamChatShareText_staysWithinFirestore1000CharLimit() {
        val manyBatches = (1..25).map { idx ->
            StockBatch(
                id = "b$idx",
                batchNumber = "LOT-2026-${idx.toString().padStart(2, '0')}",
                warehouseName = "Main Depot",
                quantity = 20.0,
                uom = "pcs",
                receivedDate = "2026-11-01",
                manufactureDate = "2026-10-01",
                expiryDate = "2027-10-01",
                notes = "Batch notes for pallet $idx",
            )
        }
        val chatText = ItemShareFormatter.buildTeamChatShareText(
            item = sampleItem,
            batches = manyBatches,
            workspaceName = "Karachi Plant 1",
            countedAtFormatted = "Nov 26, 2026 · 05:45",
        )
        assertTrue(chatText.length <= 1000)
        assertTrue(chatText.contains("AER00001"))
        assertTrue(chatText.contains("Karachi Plant 1"))
    }

    @Test
    fun suggestShareTagPriority_picksShortageOrExpirySmartly() {
        assertEquals(
            MessageTagPriority.SHORTAGE_ALERT,
            ItemShareFormatter.suggestShareTagPriority(sampleItem, sampleBatches, blindCountMode = false),
        )
        val matchedItem = sampleItem.copy(physicalCountQty = 1000.0, goodCountQty = 1000.0, damagedCountQty = 0.0)
        val expiredBatch = sampleBatches.first().copy(expiryDate = "2020-01-01")
        assertEquals(
            MessageTagPriority.EXPIRY_WARNING,
            ItemShareFormatter.suggestShareTagPriority(matchedItem, listOf(expiredBatch), blindCountMode = false),
        )
        assertEquals(
            MessageTagPriority.NOTE,
            ItemShareFormatter.suggestShareTagPriority(matchedItem, sampleBatches, blindCountMode = false),
        )
    }
}
