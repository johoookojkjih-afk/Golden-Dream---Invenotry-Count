package com.example.data.repository

import com.example.data.model.InventoryItem
import com.example.data.model.StockBatch
import com.example.data.model.Warehouse
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WarehouseDeletionPlanTest {

    private val deletedWh = Warehouse(
        id = "wh_north",
        code = "WH-N",
        name = "North Depot",
    )

    @Test
    fun executeDeleteWarehouse_reassignsUnloadedQueriedItemsAndBatchesInChunksBeforeDeletingWarehouse() = runBlocking {
        val serverItems = listOf(
            InventoryItem(id = "item_1", warehouseId = "wh_north", warehouseName = "North Depot"),
            InventoryItem(id = "item_2", warehouseId = "", warehouseName = "north depot"),
            InventoryItem(id = "item_3", warehouseId = "WH-N", warehouseName = ""),
            InventoryItem(id = "item_4", warehouseId = "wh_main", warehouseName = "Main Warehouse"),
        )
        val serverBatches = listOf(
            StockBatch(id = "batch_1", itemId = "item_1", warehouseId = "wh_north", warehouseName = "North Depot"),
            StockBatch(id = "batch_2", itemId = "item_2", warehouseId = "", warehouseName = "North Depot"),
            StockBatch(id = "batch_other", itemId = "item_4", warehouseId = "wh_main", warehouseName = "Main Warehouse"),
        )

        val committedChunks = mutableListOf<Triple<List<String>, List<String>, Boolean>>()
        var warehouseDeleted = false

        InventoryRepository.executeDeleteWarehouse(
            warehouse = deletedWh,
            linkedItemsHint = emptyList(),
            linkedBatchesHint = emptyList(),
            chunkSize = 2,
            fetchLinkedItems = { serverItems },
            fetchLinkedBatches = { serverBatches },
            commitReassignChunk = { itemChunk, batchChunk, deleteHere ->
                assertFalse("Warehouse must not be deleted before final chunk", warehouseDeleted)
                committedChunks += Triple(
                    itemChunk.map { it.id },
                    batchChunk.map { it.id },
                    deleteHere,
                )
                if (deleteHere) {
                    warehouseDeleted = true
                }
            },
        )

        assertTrue(warehouseDeleted)
        // 3 matching items chunked at 2 -> [item_1, item_2], [item_3] (not deleted yet because batches remain)
        // 2 matching batches chunked at 2 -> [batch_1, batch_2] (warehouse deleted here)
        assertEquals(
            listOf(
                Triple(listOf("item_1", "item_2"), emptyList<String>(), false),
                Triple(listOf("item_3"), emptyList<String>(), false),
                Triple(emptyList<String>(), listOf("batch_1", "batch_2"), true),
            ),
            committedChunks,
        )
    }

    @Test
    fun executeDeleteWarehouse_keepsWarehouseAndReportsReassignedSkuCountWhenChunkFails() = runBlocking {
        val serverItems = (1..5).map { idx ->
            InventoryItem(id = "item_$idx", warehouseId = "wh_north", warehouseName = "North Depot")
        }
        var warehouseDeleted = false
        var chunkIndex = 0

        val error = runCatching {
            InventoryRepository.executeDeleteWarehouse(
                warehouse = deletedWh,
                linkedItemsHint = emptyList(),
                linkedBatchesHint = emptyList(),
                chunkSize = 2,
                fetchLinkedItems = { serverItems },
                fetchLinkedBatches = { emptyList() },
                commitReassignChunk = { _, _, deleteHere ->
                    chunkIndex += 1
                    if (chunkIndex == 2) {
                        throw RuntimeException("Simulated network timeout")
                    }
                    if (deleteHere) {
                        warehouseDeleted = true
                    }
                },
            )
        }.exceptionOrNull()

        assertFalse("Warehouse must remain intact on partial failure", warehouseDeleted)
        val msg = error?.message.orEmpty()
        assertTrue("Expected partial SKU count in error message, got: $msg", msg.contains("Reassigned 2 of 5 SKU(s)"))
        assertTrue("Expected warehouse kept notice in error message, got: $msg", msg.contains("warehouse was kept"))
    }

    @Test
    fun createDefaultWarehouseWithRetry_retriesOnceAndSucceedsOnSecondAttempt() = runBlocking {
        var attempts = 0
        InventoryRepository.createDefaultWarehouseWithRetry(retryDelayMs = 0L) {
            attempts += 1
            if (attempts == 1) {
                throw RuntimeException("Transient write failure")
            }
        }
        assertEquals(2, attempts)
    }

    @Test
    fun createDefaultWarehouseWithRetry_propagatesOnlyAfterSecondFailure() = runBlocking {
        var attempts = 0
        val err = runCatching {
            InventoryRepository.createDefaultWarehouseWithRetry(retryDelayMs = 0L) {
                attempts += 1
                throw RuntimeException("Persistent write failure #$attempts")
            }
        }.exceptionOrNull()
        assertEquals(2, attempts)
        assertTrue(err?.message.orEmpty().contains("#2"))
    }

    @Test
    fun executeDeleteWarehouse_refusesAndChangesNothingWhenSessionIsLocked() = runBlocking {
        var fetchItemsCalled = false
        var fetchBatchesCalled = false
        var commitCalled = false

        val err = runCatching {
            InventoryRepository.executeDeleteWarehouse(
                warehouse = deletedWh,
                linkedItemsHint = listOf(
                    InventoryItem(id = "item_1", warehouseId = "wh_north", warehouseName = "North Depot"),
                ),
                linkedBatchesHint = listOf(
                    StockBatch(id = "batch_1", itemId = "item_1", warehouseId = "wh_north", warehouseName = "North Depot"),
                ),
                isSessionLocked = { true },
                fetchLinkedItems = {
                    fetchItemsCalled = true
                    emptyList()
                },
                fetchLinkedBatches = {
                    fetchBatchesCalled = true
                    emptyList()
                },
                commitReassignChunk = { _, _, _ ->
                    commitCalled = true
                },
            )
        }.exceptionOrNull()

        assertTrue(err is IllegalStateException)
        assertEquals("Unlock the count session before deleting a warehouse.", err?.message)
        assertFalse("Must not query items when locked", fetchItemsCalled)
        assertFalse("Must not query batches when locked", fetchBatchesCalled)
        assertFalse("Must not commit any item, batch, or warehouse changes when locked", commitCalled)
    }

    @Test
    fun deleteWarehouseBlockReason_blocksLockedSessionWithExpectedMessage() {
        assertEquals(
            "Unlock the count session before deleting a warehouse.",
            com.example.ui.inventory.deleteWarehouseBlockReason(
                isSupervisorOrOwner = true,
                isSessionLocked = true,
            ),
        )
        assertEquals(
            null,
            com.example.ui.inventory.deleteWarehouseBlockReason(
                isSupervisorOrOwner = true,
                isSessionLocked = false,
            ),
        )
    }
}
