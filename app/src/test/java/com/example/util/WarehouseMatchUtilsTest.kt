package com.example.util

import com.example.data.model.InventoryItem
import com.example.data.model.LocationCountBreakdown
import com.example.data.model.StockBatch
import com.example.data.model.Warehouse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WarehouseMatchUtilsTest {

    private val mainWh = Warehouse(
        id = "wh_main",
        code = "WH-MAIN",
        name = "Main Warehouse",
        isDefault = true,
    )
    private val northWh = Warehouse(
        id = "wh_north",
        code = "WH-N",
        name = "North Depot",
        isDefault = false,
    )
    private val coldWh = Warehouse(
        id = "wh_cold",
        code = "WH-COLD",
        name = "Cold Storage",
        isDefault = false,
    )
    private val warehouses = listOf(mainWh, northWh, coldWh)

    @Test
    fun resolveWarehouseForItem_matchesIdCodeAndName_withoutDefaultFallback() {
        val byTrimmedId = InventoryItem(id = "1", warehouseId = " wh_north ")
        val byCode = InventoryItem(id = "2", warehouseId = "wh-cold")
        val byNameOnly = InventoryItem(id = "3", warehouseId = "", warehouseName = " north depot ")
        val unassigned = InventoryItem(id = "4", warehouseId = "", warehouseName = "")
        val unknown = InventoryItem(id = "5", warehouseId = "wh_deleted", warehouseName = "Ghost Depot")

        assertEquals(northWh, WarehouseMatchUtils.resolveWarehouseForItem(byTrimmedId, warehouses))
        assertEquals(coldWh, WarehouseMatchUtils.resolveWarehouseForItem(byCode, warehouses))
        assertEquals(northWh, WarehouseMatchUtils.resolveWarehouseForItem(byNameOnly, warehouses))
        assertNull(WarehouseMatchUtils.resolveWarehouseForItem(unassigned, warehouses))
        assertNull(WarehouseMatchUtils.resolveWarehouseForItem(unknown, warehouses))
    }

    @Test
    fun computeWarehouseAggregates_keepsSeparateDepotsAndUnassignedIsolated() {
        val items = listOf(
            InventoryItem(id = "i1", warehouseId = "wh_main", warehouseName = "Main Warehouse", inStockQty = 100.0),
            InventoryItem(id = "i2", warehouseId = "wh_north", warehouseName = "North Depot", inStockQty = 45.25),
            InventoryItem(id = "i3", warehouseId = "", warehouseName = "north depot", inStockQty = 14.75),
            InventoryItem(id = "i4", warehouseId = "WH-COLD", warehouseName = "", inStockQty = 20.0),
            InventoryItem(id = "i5", warehouseId = "", warehouseName = "", inStockQty = 12.0),
        )

        val agg = WarehouseMatchUtils.computeWarehouseAggregates(items, warehouses)
        assertEquals(1, agg.itemCountByWarehouse["wh_main"])
        assertEquals(2, agg.itemCountByWarehouse["wh_north"])
        assertEquals(1, agg.itemCountByWarehouse["wh_cold"])
        assertEquals(100.0, agg.stockUnitsByWarehouse["wh_main"] ?: 0.0, 0.0001)
        assertEquals(60.0, agg.stockUnitsByWarehouse["wh_north"] ?: 0.0, 0.0001)
        assertEquals(20.0, agg.stockUnitsByWarehouse["wh_cold"] ?: 0.0, 0.0001)
        assertEquals(1, agg.unassignedItemsCount)
    }

    @Test
    fun itemMatchesWarehouseFilter_supportsPrimaryLocationBatchAndUnassigned() {
        val northItem = InventoryItem(id = "n1", warehouseId = "", warehouseName = "North Depot")
        val splitLocationItem = InventoryItem(
            id = "s1",
            warehouseId = "wh_main",
            warehouseName = "Main Warehouse",
            locationCounts = listOf(
                LocationCountBreakdown(locationName = "Bay 2", warehouseId = "wh_cold", warehouseName = "Cold Storage", quantity = 8.0),
            ),
        )
        val batchLinkedItem = InventoryItem(id = "b1", warehouseId = "wh_main", warehouseName = "Main Warehouse")
        val unassignedItem = InventoryItem(id = "u1", warehouseId = "", warehouseName = "")
        val northBatches = listOf(StockBatch(id = "lot1", itemId = "b1", warehouseId = "", warehouseName = "North Depot"))

        assertTrue(WarehouseMatchUtils.itemMatchesWarehouseFilter(northItem, "wh_north", warehouses))
        assertFalse(WarehouseMatchUtils.itemMatchesWarehouseFilter(northItem, "wh_main", warehouses))

        assertTrue(WarehouseMatchUtils.itemMatchesWarehouseFilter(splitLocationItem, "wh_cold", warehouses))
        assertTrue(WarehouseMatchUtils.itemMatchesWarehouseFilter(splitLocationItem, "wh_main", warehouses))

        assertTrue(
            WarehouseMatchUtils.itemMatchesWarehouseFilter(
                item = batchLinkedItem,
                targetWarehouseId = "wh_north",
                warehouses = warehouses,
                batchesForItem = northBatches,
            )
        )

        assertTrue(WarehouseMatchUtils.itemMatchesWarehouseFilter(unassignedItem, "", warehouses))
        assertFalse(WarehouseMatchUtils.itemMatchesWarehouseFilter(northItem, "", warehouses))
        assertFalse(
            WarehouseMatchUtils.itemMatchesWarehouseFilter(
                item = unassignedItem,
                targetWarehouseId = "",
                warehouses = warehouses,
                batchesForItem = northBatches,
            )
        )
    }

    @Test
    fun resolveDialogAndBulkSelections_neverSilentlyDefaultToMainWarehouse() {
        assertNull(
            WarehouseMatchUtils.resolveDialogWarehouseSelection(
                currentWarehouseId = null,
                currentWarehouseName = null,
                warehouses = warehouses,
            )
        )
        assertEquals(
            northWh,
            WarehouseMatchUtils.resolveDialogWarehouseSelection(
                currentWarehouseId = "",
                currentWarehouseName = "North Depot",
                warehouses = warehouses,
            )
        )

        val sameDepotItems = listOf(
            InventoryItem(id = "1", warehouseId = "wh_north", warehouseName = "North Depot"),
            InventoryItem(id = "2", warehouseId = "", warehouseName = "north depot"),
        )
        assertEquals(
            "wh_north" to "North Depot",
            WarehouseMatchUtils.resolveCommonWarehouseForBulk(sameDepotItems, warehouses),
        )

        val mixedDepotItems = listOf(
            InventoryItem(id = "1", warehouseId = "wh_north", warehouseName = "North Depot"),
            InventoryItem(id = "2", warehouseId = "wh_cold", warehouseName = "Cold Storage"),
        )
        assertEquals(
            null to null,
            WarehouseMatchUtils.resolveCommonWarehouseForBulk(mixedDepotItems, warehouses),
        )
    }

    @Test
    fun dashboardBucketKey_and_enrichItemsWarehouseDisplayNames_preserveSeparateDepots() {
        val keyById = WarehouseMatchUtils.dashboardBucketKey("wh_north", "Old Label", warehouses)
        val keyByName = WarehouseMatchUtils.dashboardBucketKey("", "north depot", warehouses)
        assertEquals(keyById, keyByName)
        assertEquals("id:wh_north", keyById.first)
        assertEquals("North Depot", keyById.third)

        val keyUnassigned = WarehouseMatchUtils.dashboardBucketKey("", "", warehouses)
        assertEquals("unassigned", keyUnassigned.first)
        assertEquals("Unassigned Warehouse", keyUnassigned.third)

        val items = listOf(
            InventoryItem(id = "1", warehouseId = "wh_north", warehouseName = ""),
            InventoryItem(id = "2", warehouseId = "WH-COLD", warehouseName = "Main Warehouse"),
            InventoryItem(id = "3", warehouseId = "", warehouseName = ""),
        )
        val enriched = WarehouseMatchUtils.enrichItemsWarehouseDisplayNames(items, warehouses)
        assertEquals("North Depot", enriched[0].warehouseName)
        assertEquals("wh_north", enriched[0].warehouseId)
        assertEquals("Cold Storage", enriched[1].warehouseName)
        assertEquals("WH-COLD", enriched[1].warehouseId)
        assertEquals("", enriched[2].warehouseName)
    }

    @Test
    fun deletedWarehouseMatching_catchesIdCodeAndLegacyBlankIdName_withoutStealingOtherDepots() {
        val byId = InventoryItem(id = "i1", warehouseId = "wh_north", warehouseName = "Stale Label")
        val byCode = InventoryItem(id = "i2", warehouseId = "wh-n", warehouseName = "")
        val byLegacyName = InventoryItem(id = "i3", warehouseId = "", warehouseName = " north depot ")
        val explicitOtherIdWithSameName = InventoryItem(
            id = "i4",
            warehouseId = "wh_cold",
            warehouseName = "North Depot",
        )
        val batchByLegacyName = StockBatch(id = "b1", itemId = "i1", warehouseId = "", warehouseName = "NORTH DEPOT")
        val batchOtherWh = StockBatch(id = "b2", itemId = "i1", warehouseId = "wh_main", warehouseName = "Main Warehouse")

        assertTrue(WarehouseMatchUtils.itemMatchesDeletedWarehouse(byId, northWh))
        assertTrue(WarehouseMatchUtils.itemMatchesDeletedWarehouse(byCode, northWh))
        assertTrue(WarehouseMatchUtils.itemMatchesDeletedWarehouse(byLegacyName, northWh))
        assertFalse(WarehouseMatchUtils.itemMatchesDeletedWarehouse(explicitOtherIdWithSameName, northWh))
        assertTrue(WarehouseMatchUtils.batchMatchesDeletedWarehouse(batchByLegacyName, northWh))
        assertFalse(WarehouseMatchUtils.batchMatchesDeletedWarehouse(batchOtherWh, northWh))
    }

    @Test
    fun zeroWarehouses_handledSafelyAcrossAllMatchAndAggregateHelpers() {
        val items = listOf(
            InventoryItem(id = "i1", warehouseId = "wh_missing", warehouseName = "Ghost Depot", inStockQty = 15.0),
            InventoryItem(id = "i2", warehouseId = "", warehouseName = "", inStockQty = 5.0),
        )
        assertNull(WarehouseMatchUtils.resolveWarehouseForItem(items[0], emptyList()))
        assertEquals(items, WarehouseMatchUtils.enrichItemsWarehouseDisplayNames(items, emptyList()))
        val agg = WarehouseMatchUtils.computeWarehouseAggregates(items, emptyList())
        assertTrue(agg.itemCountByWarehouse.isEmpty())
        assertEquals(2, agg.unassignedItemsCount)
        assertFalse(WarehouseMatchUtils.itemMatchesWarehouseFilter(items[0], "wh_any", emptyList()))
        assertEquals("Unassigned Warehouse", WarehouseMatchUtils.dashboardBucketKey("", "", emptyList()).third)
    }
}
