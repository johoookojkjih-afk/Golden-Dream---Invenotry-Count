package com.example.util

import com.example.data.model.BatchCountBreakdown
import com.example.data.model.CountHistory
import com.example.data.model.InventoryItem
import com.example.data.model.LocationCountBreakdown
import com.example.data.model.StockBatch
import com.example.data.model.WarehouseCountBreakdown
import com.google.firebase.Timestamp
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class PhysicalCountCsvExporterTest {

    @Test
    fun buildReportCsv_formatsVariancesChineseNamesWarehousesAndBatchBreakdown() {
        val countedAt = Timestamp(Date(1_770_000_000_000L))
        val items = listOf(
            InventoryItem(
                id = "i1",
                sku = "CHM-01",
                name = "氢氧化钠 \"Caustic Soda\", Flakes",
                uom = "kg",
                inStockQty = 100.0,
                physicalCountQty = 90.0,
                locationCounts = listOf(
                    LocationCountBreakdown("Location A", "w1", "Main Warehouse", 50.0, "kg"),
                    LocationCountBreakdown("Location B", "w2", "Cold Room", 40.0, "kg"),
                ),
                warehouseName = "Main Warehouse",
                varianceReason = "Spillage / Evaporation / Loss",
                recountRequired = true,
                countedByName = "Ali",
                lastCountedAt = countedAt,
            ),
            InventoryItem(
                id = "i2",
                sku = "PKG-02",
                name = "HDPE Drum",
                uom = "drum",
                warehouseName = "North Depot",
                inStockQty = 20.0,
                physicalCountQty = 25.0,
                varianceReason = "Previous Count Error",
                recountRequired = false,
                recountVerifiedByName = "Supervisor",
            ),
            InventoryItem(
                id = "i3",
                sku = "RAW-03",
                name = "Solvent Alpha",
                uom = "liters",
                warehouseName = "Main Warehouse",
                inStockQty = 50.0,
                physicalCountQty = 50.0,
            ),
            InventoryItem(
                id = "i4",
                sku = "UNC-04",
                name = "Unverified Resin",
                uom = "bags",
                inStockQty = 30.0,
                physicalCountQty = null,
            ),
        )

        val batches = mapOf(
            "i1" to listOf(
                StockBatch(
                    id = "b2",
                    itemId = "i1",
                    batchNumber = "LOT-B",
                    receivedDate = "2026-02-05",
                    manufactureDate = "2026-02-01",
                    expiryDate = "2029-08-01",
                    quantity = 50.0,
                    uom = "kg",
                    warehouseName = "Main Warehouse",
                    notes = "Bay 2",
                ),
                StockBatch(
                    id = "b1",
                    itemId = "i1",
                    batchNumber = "LOT-A",
                    receivedDate = "2026-01-12",
                    manufactureDate = "",
                    expiryDate = "",
                    quantity = 40.0,
                    uom = "kg",
                    warehouseName = "Cold Room",
                ),
            ),
        )

        val csv = PhysicalCountCsvExporter.buildReportCsv(items, batches)
        val lines = csv.trimEnd().lines()

        assertEquals(5, lines.size)
        assertEquals(
            "SKU,Item Name,UOM,ERP Closing Balance,Total Physical Count,Good Usable Qty,Damaged / Quarantine Qty,Package Breakdown,Plus/Minus Variance,Status,Variance Reason,Recount Status,Recount Verified By,Warehouse Breakdown,Location Breakdown,Batch & Expiry Breakdown,Counted By,Last Counted Time",
            lines[0],
        )

        // Sorted by natural SKU order: CHM-01 -> PKG-02 -> RAW-03 -> UNC-04
        assertTrue(lines[1].startsWith("CHM-01,\"氢氧化钠 \"\"Caustic Soda\"\", Flakes\",kg,100,90,90,0,,-10,Short (-),Spillage / Evaporation / Loss,RECOUNT REQUIRED,,"))
        assertTrue(lines[1].contains("Main Warehouse: 50 kg | Cold Room: 40 kg"))
        assertTrue(lines[1].contains("Location A (Main Warehouse): 50 kg | Location B (Cold Room): 40 kg"))
        // FEFO places LOT-B (expiring 2029-08-01) before LOT-A (No Expiry)
        val idxLotB = lines[1].indexOf("LOT-B: 50 kg [Rcvd 2026-02-05, Mfg 2026-02-01, Exp 2029-08-01 (Valid), Main Warehouse, Bay 2]")
        val idxLotA = lines[1].indexOf("LOT-A: 40 kg [Rcvd 2026-01-12, No Expiry, Cold Room]")
        assertTrue(idxLotB >= 0 && idxLotA > idxLotB)
        assertTrue(lines[1].contains(",Ali,"))

        assertEquals("PKG-02,HDPE Drum,drum,20,25,25,0,,+5,Extra (+),Previous Count Error,Verified,Supervisor,North Depot: 25 drum,,,,", lines[2])
        assertEquals("RAW-03,Solvent Alpha,liters,50,50,50,0,,0,Match (0),,,,Main Warehouse: 50 liters,,,,", lines[3])
        assertEquals("UNC-04,Unverified Resin,bags,30,,,,,,Uncounted,,,,,,,,", lines[4])
    }

    @Test
    fun buildReportCsv_sortsByNaturalSkuAndFormatsThreeDecimalQuantities() {
        val items = listOf(
            InventoryItem(
                id = "id10",
                sku = "AER00010",
                name = "Aerosol Valve",
                uom = "pcs",
                inStockQty = 1000.000,
                physicalCountQty = 1000.000,
                goodCountQty = 985.0,
                damagedCountQty = 15.0,
                packageSummary = "2 Ctn × 500 = 1000 pcs",
            ),
            InventoryItem(
                id = "id2",
                sku = "AER00002",
                name = "Resin Catalyst",
                uom = "kg",
                inStockQty = 40.0,
                physicalCountQty = 45.55,
            ),
            InventoryItem(
                id = "id1",
                sku = "AER00001",
                name = "Precision Additive",
                uom = "kg",
                inStockQty = 15.0,
                physicalCountQty = 12.375,
                goodCountQty = 10.125,
                damagedCountQty = 2.25,
            ),
        )

        val csv = PhysicalCountCsvExporter.buildReportCsv(items, emptyMap())
        val lines = csv.trimEnd().lines()
        assertEquals(4, lines.size)
        assertEquals("AER00001,Precision Additive,kg,15,12.375,10.125,2.25,,-2.625,Short (-),,,,Unassigned Warehouse: 12.375 kg,,,,", lines[1])
        assertEquals("AER00002,Resin Catalyst,kg,40,45.55,45.55,0,,+5.55,Extra (+),,,,Unassigned Warehouse: 45.55 kg,,,,", lines[2])
        assertEquals("AER00010,Aerosol Valve,pcs,1000,1000,985,15,2 Ctn × 500 = 1000 pcs,0,Match (0),,,,Unassigned Warehouse: 1000 pcs,,,,", lines[3])
    }

    @Test
    fun buildHistoryCsv_and_exportHistoryBytesWithBom_encodeCleanly() {
        val records = listOf(
            CountHistory(
                id = "h1",
                sku = "CN-801",
                itemName = "乙酸乙酯 Solvent",
                uom = "kg",
                erpClosingBalance = 100.0,
                physicalCountQty = 105.375,
                goodCountQty = 100.125,
                damagedCountQty = 5.25,
                variance = 5.375,
                status = "EXTRA",
                packageSummary = "4 Drum × 25 + 5.375 = 105.375 kg",
                warehouseBreakdown = listOf(
                    WarehouseCountBreakdown("w1", "Main Depot", 65.25, "kg"),
                    WarehouseCountBreakdown("w2", "Cold Room", 40.125, "kg"),
                ),
                locationBreakdown = listOf(
                    LocationCountBreakdown("Rack 1", "w1", "Main Depot", 65.25, "kg", "2 Drum × 30 + 5.25 = 65.25 kg"),
                    LocationCountBreakdown("Bay 2", "w2", "Cold Room", 40.125, "kg"),
                ),
                batchBreakdown = listOf(
                    BatchCountBreakdown("LOT-01", "2026-01-05", "2026-01-01", "2029-01-01", "w1", "Main Depot", 65.25, "kg", "Valid", "2 Drum × 30 + 5.25 = 65.25 kg"),
                    BatchCountBreakdown("LOT-02", "2025-12-03", "", "", "w2", "Cold Room", 40.125, "kg", "No Expiry / By Received Date"),
                ),
                countedByUid = "u1",
                countedByName = "Zain",
                varianceReason = "Unrecorded Issue / Usage",
                recountRequired = true,
                notes = "Found extra drum",
                countedAt = Timestamp(Date(1_770_000_000_000L)),
            ),
        )

        val csv = PhysicalCountCsvExporter.buildHistoryCsv(records)
        val lines = csv.trimEnd().lines()
        assertEquals(2, lines.size)
        assertEquals(
            "Counted Time,SKU,Item Name,UOM,ERP Closing Balance,Physical Count,Good Usable Qty,Damaged / Quarantine Qty,Package Breakdown,Plus/Minus Variance,Status,Variance Reason,Recount Flagged,Warehouse Breakdown,Location Breakdown,Batch & Expiry Breakdown,Counted By,Notes",
            lines[0],
        )
        assertTrue(lines[1].contains("CN-801,乙酸乙酯 Solvent,kg,100,105.375,100.125,5.25,4 Drum × 25 + 5.375 = 105.375 kg,+5.375,Extra (+),Unrecorded Issue / Usage,RECOUNT REQUIRED,Main Depot: 65.25 kg | Cold Room: 40.125 kg,Rack 1 (Main Depot): 65.25 kg [2 Drum × 30 + 5.25 = 65.25 kg] | Bay 2 (Cold Room): 40.125 kg,"))
        assertTrue(lines[1].contains("LOT-01: 65.25 kg [2 Drum × 30 + 5.25 = 65.25 kg, Rcvd 2026-01-05, Mfg 2026-01-01, Exp 2029-01-01 (Valid), Main Depot]"))
        assertTrue(lines[1].contains("LOT-02: 40.125 kg [Rcvd 2025-12-03, No Expiry, Cold Room]"))
        assertTrue(lines[1].endsWith(",Zain,Found extra drum"))

        val bytes = PhysicalCountCsvExporter.exportHistoryBytesWithBom(records)
        assertArrayEquals(
            byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()),
            bytes.copyOfRange(0, 3),
        )
        assertTrue(bytes.copyOfRange(3, bytes.size).toString(Charsets.UTF_8).contains("乙酸乙酯 Solvent"))
    }

    @Test
    fun inventoryItemAndCountHistory_effectiveGoodAndDamagedHelpers_deriveCleanDefaults() {
        val uncounted = InventoryItem(id = "u", sku = "A1", name = "Item", physicalCountQty = null)
        assertEquals(null, uncounted.effectiveGoodCountQty)
        assertEquals(null, uncounted.effectiveDamagedCountQty)
        assertEquals(false, uncounted.hasGoodDamagedSplit)

        val legacyCounted = InventoryItem(id = "l", sku = "A2", name = "Item", physicalCountQty = 25.5)
        assertEquals(25.5, legacyCounted.effectiveGoodCountQty)
        assertEquals(0.0, legacyCounted.effectiveDamagedCountQty)
        assertEquals(false, legacyCounted.hasGoodDamagedSplit)

        val splitCounted = InventoryItem(
            id = "s",
            sku = "A3",
            name = "Item",
            physicalCountQty = 25.375,
            goodCountQty = 20.125,
            damagedCountQty = 5.25,
        )
        assertEquals(true, splitCounted.hasGoodDamagedSplit)
        assertEquals(20.125, splitCounted.effectiveGoodCountQty)
        assertEquals(5.25, splitCounted.effectiveDamagedCountQty)

        val legacyHistory = CountHistory(id = "hl", physicalCountQty = 12.0)
        assertEquals(false, legacyHistory.hasGoodDamagedSplit)
        assertEquals(12.0, legacyHistory.effectiveGoodCountQty, 0.0001)
        assertEquals(0.0, legacyHistory.effectiveDamagedCountQty, 0.0001)
    }

    @Test
    fun exportBytesWithBom_startsWithUtf8BomPrefix() {
        val bytes = PhysicalCountCsvExporter.exportBytesWithBom(
            items = listOf(
                InventoryItem(id = "i1", sku = "CN-1", name = "乙酸乙酯", uom = "kg", inStockQty = 40.0, physicalCountQty = 40.0),
            ),
            batchesByItemId = emptyMap(),
        )
        assertArrayEquals(
            byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()),
            bytes.copyOfRange(0, 3),
        )
        val decoded = bytes.copyOfRange(3, bytes.size).toString(Charsets.UTF_8)
        assertTrue(decoded.contains("乙酸乙酯"))
    }

    @Test
    fun escapeCsvCell_neutralizesFormulasWhilePreservingSignedNumbers() {
        assertEquals("'-1+1", PhysicalCountCsvExporter.escapeCsvCell("-1+1"))
        assertEquals("'+cmd|'/C calc'!A0", PhysicalCountCsvExporter.escapeCsvCell("+cmd|'/C calc'!A0"))
        assertEquals("'=SUM(A1:A10)", PhysicalCountCsvExporter.escapeCsvCell("=SUM(A1:A10)"))
        assertEquals("'@SUM(1+1)", PhysicalCountCsvExporter.escapeCsvCell("@SUM(1+1)"))
        assertEquals("'\t=1+1", PhysicalCountCsvExporter.escapeCsvCell("\t=1+1"))
        assertEquals("'  =1+1", PhysicalCountCsvExporter.escapeCsvCell("  =1+1"))

        // Plain signed numbers in Variance column stay numeric
        assertEquals("-10", PhysicalCountCsvExporter.escapeCsvCell("-10"))
        assertEquals("+5", PhysicalCountCsvExporter.escapeCsvCell("+5"))
        assertEquals("-2.625", PhysicalCountCsvExporter.escapeCsvCell("-2.625"))
        assertEquals("+5.55", PhysicalCountCsvExporter.escapeCsvCell("+5.55"))
    }
}
