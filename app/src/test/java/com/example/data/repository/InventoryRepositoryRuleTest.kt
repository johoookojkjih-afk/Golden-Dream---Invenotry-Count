package com.example.data.repository

import com.example.base.FirestoreEmulatorTestBase
import com.example.data.model.BatchExpiryStatus
import com.example.data.model.InventoryItem
import com.example.data.model.LocationCountBreakdown
import com.example.data.model.MessageTagPriority
import com.example.data.model.StockBatch
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.UUID

class InventoryRepositoryRuleTest : FirestoreEmulatorTestBase() {

    /**
     * Simulates the external MS Access Python sync script (Admin SDK) writing master SKU records
     * directly to `/workspaces/{workspaceId}/items/{itemId}`.
     */
    private fun seedAccessItem(
        workspaceId: String,
        documentId: String = "acc_${UUID.randomUUID().toString().take(8)}",
        name: String,
        sku: String,
        warehouseId: String = "",
        warehouseName: String = "",
        category: String = "General",
        subCategory: String = "",
        specifications: String = "",
        location: String = "",
        uom: String = "pcs",
        qtyOfPkg: Double = 1.0,
        inStockQty: Double = 0.0,
        notes: String = "",
        updatedByUid: String = auth.currentUser?.uid.orEmpty().ifBlank { "access_sync" },
        updatedByName: String = "AccessBridge",
    ): String {
        fun esc(raw: String): String = raw
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")

        val docUrl = URL(
            "http://127.0.0.1:8085/v1/projects/demo-no-project/databases/$databaseId/documents/workspaces/$workspaceId/items?documentId=$documentId"
        )
        val createJson = """
            {
              "fields": {
                "workspaceId": {"stringValue": "${esc(workspaceId)}"},
                "warehouseId": {"stringValue": "${esc(warehouseId)}"},
                "warehouseName": {"stringValue": "${esc(warehouseName)}"},
                "name": {"stringValue": "${esc(name)}"},
                "sku": {"stringValue": "${esc(sku)}"},
                "category": {"stringValue": "${esc(category)}"},
                "subCategory": {"stringValue": "${esc(subCategory)}"},
                "specifications": {"stringValue": "${esc(specifications)}"},
                "location": {"stringValue": "${esc(location)}"},
                "uom": {"stringValue": "${esc(uom)}"},
                "qtyOfPkg": {"doubleValue": $qtyOfPkg},
                "inStockQty": {"doubleValue": $inStockQty},
                "notes": {"stringValue": "${esc(notes)}"},
                "updatedByUid": {"stringValue": "${esc(updatedByUid)}"},
                "updatedByName": {"stringValue": "${esc(updatedByName)}"}
              }
            }
        """.trimIndent()

        val conn = (docUrl.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            setRequestProperty("Authorization", "Bearer owner")
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            doOutput = true
            outputStream.use { it.write(createJson.toByteArray(Charsets.UTF_8)) }
        }
        assertTrue(
            "Expected 200 creating Access-synced doc, got ${conn.responseCode}",
            conn.responseCode in 200..299,
        )
        return documentId
    }

    @Test
    fun clientItemCreationAndMasterMutation_rejectedByFirestoreRules() = runBlocking {
        signInTestUser("rule_owner_${UUID.randomUUID()}@test.com")
        val repository = InventoryRepository(firestore, auth)
        val workspace = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.createWorkspace("Read Only Master").getOrThrow()
        }

        // Mobile client CANNOT create items directly (must come from sync.py)
        val createAttempt = runCatching {
            firestore.collection("workspaces")
                .document(workspace.id)
                .collection("items")
                .add(
                    mapOf(
                        "workspaceId" to workspace.id,
                        "name" to "Illegal Client Item",
                        "sku" to "CLI-001",
                        "inStockQty" to 10L,
                    )
                )
                .await()
        }.exceptionOrNull()
        assertNotNull(createAttempt)
        assertEquals(
            FirebaseFirestoreException.Code.PERMISSION_DENIED,
            createAttempt?.unwrapFirestoreException()?.code,
        )

        // Seed an item via Access Admin API
        val itemId = seedAccessItem(
            workspaceId = workspace.id,
            name = "Servo Motor 24V",
            sku = "MTR-240",
            uom = "pcs",
            inStockQty = 50.0,
        )

        // Client CANNOT alter read-only master fields (inStockQty or name)
        val alterStockAttempt = runCatching {
            firestore.collection("workspaces")
                .document(workspace.id)
                .collection("items")
                .document(itemId)
                .update("inStockQty", 999L)
                .await()
        }.exceptionOrNull()
        assertNotNull(alterStockAttempt)
        assertEquals(
            FirebaseFirestoreException.Code.PERMISSION_DENIED,
            alterStockAttempt?.unwrapFirestoreException()?.code,
        )

        val alterNameAttempt = runCatching {
            firestore.collection("workspaces")
                .document(workspace.id)
                .collection("items")
                .document(itemId)
                .update("name", "Tampered SKU Name")
                .await()
        }.exceptionOrNull()
        assertNotNull(alterNameAttempt)
        assertEquals(
            FirebaseFirestoreException.Code.PERMISSION_DENIED,
            alterNameAttempt?.unwrapFirestoreException()?.code,
        )
    }

    @Test
    fun warehouseCrudAndItemSync_authenticatedOwner_succeeds() = runBlocking {
        signInTestUser("wh_alice_${UUID.randomUUID()}@test.com")
        val repository = InventoryRepository(firestore, auth)

        val workspace = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.createWorkspace("Markhor Supply").getOrThrow()
        }

        val initialWarehouses = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceWarehouses(workspace.id).first { it.data.isNotEmpty() }.data
        }
        assertEquals("WH-01", initialWarehouses.first().code)

        val rawWhId = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.addWarehouse(
                workspaceId = workspace.id,
                code = "WH-RAW",
                name = "Raw Material Depot",
                location = "North Gate B",
                managerName = "Usman",
                isDefault = false,
                notes = "Incoming materials",
                existingWarehouses = initialWarehouses,
            ).getOrThrow()
        }

        val warehousesAfterAdd = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceWarehouses(workspace.id).first { it.data.size == 2 }.data
        }
        val rawWh = warehousesAfterAdd.first { it.id == rawWhId }

        val itemId = seedAccessItem(
            workspaceId = workspace.id,
            warehouseId = rawWh.id,
            warehouseName = rawWh.name,
            name = "Servo Motor 24V",
            sku = "MTR-240",
            category = "Motors",
            subCategory = "Brushless DC",
            specifications = "24V 400W 3000RPM IP65",
            location = "Bay 2",
            uom = "pcs",
            qtyOfPkg = 4.0,
            inStockQty = 12.0,
            notes = "Calibrated",
        )

        // Modify warehouse name and check denormalized sync onto items
        withTimeout(DEFAULT_TIMEOUT_MS) {
            val currentItems = repository.observeWorkspaceItems(workspace.id).first { it.data.isNotEmpty() }.data
            repository.updateWarehouse(
                warehouse = rawWh.copy(name = "Raw Store West"),
                existingWarehouses = warehousesAfterAdd,
                linkedItems = currentItems,
            ).getOrThrow()
        }

        val syncedItemSnap = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceItems(workspace.id)
                .first { snap -> snap.data.firstOrNull { it.id == itemId }?.warehouseName == "Raw Store West" }
        }
        val item = syncedItemSnap.data.first { it.id == itemId }
        assertEquals("Brushless DC", item.subCategory)
        assertEquals(4.0, item.qtyOfPkg, 0.0001)
        assertEquals("Calibrated", item.notes)

        // Delete raw warehouse & fallback-reassign item to Main Warehouse
        val fallbackWh = warehousesAfterAdd.first { it.id != rawWhId }
        withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.deleteWarehouse(
                workspaceId = workspace.id,
                warehouse = rawWh,
                linkedItems = syncedItemSnap.data,
                fallbackWarehouse = fallbackWh,
            ).getOrThrow()
        }

        val afterWhDelete = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceWarehouses(workspace.id).first { it.data.size == 1 }.data
        }
        assertFalse(afterWhDelete.any { it.id == rawWhId })
    }

    @Test
    fun joinWorkspaceByCode_secondUser_collaboratesInRealtime() = runBlocking {
        signInTestUser("owner_${UUID.randomUUID()}@test.com")
        val aliceRepo = InventoryRepository(firestore, auth)
        val workspace = withTimeout(DEFAULT_TIMEOUT_MS) {
            aliceRepo.createWorkspace("Shared Hub").getOrThrow()
        }
        val itemId = seedAccessItem(
            workspaceId = workspace.id,
            name = "Packing Tape",
            sku = "TAPE-48",
            category = "Packaging",
            subCategory = "Tapes",
            specifications = "48mm x 100m BOPP Acrylic",
            location = "Bin 1",
            uom = "rolls",
            qtyOfPkg = 36.0,
            inStockQty = 30.0,
        )

        signInTestUser("teammate_${UUID.randomUUID()}@test.com")
        val bobRepo = InventoryRepository(firestore, auth)
        val joined = withTimeout(DEFAULT_TIMEOUT_MS) {
            bobRepo.joinWorkspaceByCode(workspace.joinCode).getOrThrow()
        }
        assertEquals(workspace.id, joined.id)

        val bobItems = withTimeout(FLOW_TIMEOUT_MS) {
            bobRepo.observeWorkspaceItems(workspace.id)
                .first { snap -> snap.data.any { it.id == itemId } }
        }
        val item = bobItems.data.first { it.id == itemId }

        // Teammate saves physical count (keeps ERP Closing Balance 30 intact and persists countNotes)
        withTimeout(DEFAULT_TIMEOUT_MS) {
            bobRepo.savePhysicalCount(workspace.id, item, 35.0, notes = "Verified floor bin").getOrThrow()
        }

        val afterCount = withTimeout(FLOW_TIMEOUT_MS) {
            bobRepo.observeWorkspaceItems(workspace.id)
                .first { snap -> snap.data.any { it.id == itemId && it.physicalCountQty == 35.0 } }
        }
        val updated = afterCount.data.first { it.id == itemId }
        assertEquals(30.0, updated.inStockQty, 0.0001)
        assertEquals(35.0, updated.physicalCountQty ?: -1.0, 0.0001)
        assertEquals(5.0, updated.countVariance ?: -1.0, 0.0001)
        assertEquals("Verified floor bin", updated.countNotes)
    }

    @Test
    fun observeWorkspaceItems_nonMember_failsWithPermissionDenied() = runBlocking {
        signInTestUser("owner2_${UUID.randomUUID()}@test.com")
        val aliceRepo = InventoryRepository(firestore, auth)
        val workspace = withTimeout(DEFAULT_TIMEOUT_MS) {
            aliceRepo.createWorkspace("Private Vault").getOrThrow()
        }

        signInTestUser("outsider_${UUID.randomUUID()}@test.com")
        val charlieRepo = InventoryRepository(firestore, auth)
        val thrown = runCatching {
            withTimeout(FLOW_TIMEOUT_MS) {
                charlieRepo.observeWorkspaceItems(workspace.id).first()
            }
        }.exceptionOrNull()

        assertNotNull(thrown)
        val firestoreException = checkNotNull(thrown?.unwrapFirestoreException()) {
            "Expected nested FirebaseFirestoreException, got $thrown"
        }
        assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, firestoreException.code)
    }

    @Test
    fun observeWorkspaces_unauthenticatedUser_failsWithPermissionDenied() = runBlocking {
        auth.signOut()
        val repository = InventoryRepository(firestore, auth)

        val thrown = runCatching {
            withTimeout(FLOW_TIMEOUT_MS) {
                repository.observeWorkspaces("unauth_uid").first()
            }
        }.exceptionOrNull()

        assertNotNull(thrown)
        val firestoreException = checkNotNull(thrown?.unwrapFirestoreException()) {
            "Expected nested FirebaseFirestoreException, got $thrown"
        }
        assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, firestoreException.code)
    }

    @Test
    fun accessSyncAndMultiWarehouseCountHistory_recordsImmutableSnapshots() = runBlocking {
        signInTestUser("erp_owner_${UUID.randomUUID()}@test.com")
        val repository = InventoryRepository(firestore, auth)
        val workspace = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.createWorkspace("Markhor Factory").getOrThrow()
        }

        val initialWarehouses = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceWarehouses(workspace.id).first { it.data.isNotEmpty() }.data
        }
        val coldWhId = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.addWarehouse(
                workspaceId = workspace.id,
                code = "WH-COLD",
                name = "Cold Room",
                location = "B2",
                managerName = "Ali",
                isDefault = false,
                notes = "Chilled storage",
                existingWarehouses = initialWarehouses,
            ).getOrThrow()
        }
        val mainWh = initialWarehouses.first()

        seedAccessItem(
            workspaceId = workspace.id,
            name = "Titanium Pigment",
            sku = "CHM-TIO2",
            warehouseId = mainWh.id,
            warehouseName = mainWh.name,
            category = "Chemicals",
            subCategory = "Pigments",
            specifications = "Rutile grade",
            location = "Bay 1",
            uom = "kg",
            qtyOfPkg = 25.0,
            inStockQty = 100.0,
        )
        seedAccessItem(
            workspaceId = workspace.id,
            name = "Cardboard Carton",
            sku = "CTN-02",
            warehouseId = mainWh.id,
            warehouseName = mainWh.name,
            category = "Packaging",
            subCategory = "Boxes",
            specifications = "Double wall export",
            location = "Bay 2",
            uom = "pcs",
            qtyOfPkg = 25.0,
            inStockQty = 80.0,
        )

        val itemsSnap = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceItems(workspace.id).first { it.data.size >= 2 }
        }
        val pigment = itemsSnap.data.first { it.sku == "CHM-TIO2" }

        val lot1Id = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.addBatch(
                workspaceId = workspace.id,
                item = pigment,
                batchNumber = "LOT-M1",
                manufactureDate = "2026-01-10",
                expiryDate = "2028-01-10",
                quantity = 60.0,
                uom = "kg",
                notes = "Rack A",
                warehouseId = mainWh.id,
                warehouseName = mainWh.name,
                existingBatchesForItem = emptyList(),
                syncItemPhysicalCount = true,
            ).getOrThrow()
        }
        val lotsAfter1 = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceBatches(workspace.id)
                .first { snap -> snap.data.any { it.id == lot1Id } }
                .data.filter { it.itemId == pigment.id }
        }

        withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.addBatch(
                workspaceId = workspace.id,
                item = pigment,
                batchNumber = "LOT-C2",
                manufactureDate = "2026-02-10",
                expiryDate = "2028-02-10",
                quantity = 45.0,
                uom = "kg",
                notes = "Cold bay",
                warehouseId = coldWhId,
                warehouseName = "Cold Room",
                existingBatchesForItem = lotsAfter1,
                syncItemPhysicalCount = true,
            ).getOrThrow()
        }

        val historySnap = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceCountHistory(workspace.id)
                .first { snap -> snap.data.any { it.itemId == pigment.id && it.physicalCountQty == 105.0 } }
                .data
        }
        val latest = historySnap.first { it.itemId == pigment.id && it.physicalCountQty == 105.0 }
        assertEquals(100.0, latest.erpClosingBalance, 0.0001)
        assertEquals(105.0, latest.physicalCountQty, 0.0001)
        assertEquals(5.0, latest.variance, 0.0001)
        assertEquals("EXTRA", latest.status)
        assertEquals(2, latest.warehouseBreakdown.size)
        assertEquals(60.0, latest.warehouseBreakdown.first { it.warehouseName == mainWh.name }.quantity, 0.0001)
        assertEquals(45.0, latest.warehouseBreakdown.first { it.warehouseName == "Cold Room" }.quantity, 0.0001)
        assertEquals(2, latest.batchBreakdown.size)

        // Verify immutability: member cannot update or delete a countHistory snapshot
        val historyDocRef = firestore.collection("workspaces").document(workspace.id)
            .collection("countHistory").document(latest.id)
        val updateErr = runCatching {
            historyDocRef.update("physicalCountQty", 999L).await()
        }.exceptionOrNull()
        assertNotNull(updateErr)
        assertEquals(
            FirebaseFirestoreException.Code.PERMISSION_DENIED,
            updateErr?.unwrapFirestoreException()?.code,
        )
        val deleteErr = runCatching {
            historyDocRef.delete().await()
        }.exceptionOrNull()
        assertNotNull(deleteErr)
        assertEquals(
            FirebaseFirestoreException.Code.PERMISSION_DENIED,
            deleteErr?.unwrapFirestoreException()?.code,
        )
    }

    @Test
    fun chineseItemNamesAndWarehouse_persistAndSyncCleanly() = runBlocking {
        signInTestUser("cn_owner_${UUID.randomUUID()}@test.com")
        val repository = InventoryRepository(firestore, auth)
        val workspace = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.createWorkspace("深圳主仓库").getOrThrow()
        }

        val initialWarehouses = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceWarehouses(workspace.id).first { it.data.isNotEmpty() }.data
        }
        val whId = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.addWarehouse(
                workspaceId = workspace.id,
                code = "WH-SZ",
                name = "华南原料仓",
                location = "B栋2层",
                managerName = "张伟",
                isDefault = false,
                notes = "电子元器件存储",
                existingWarehouses = initialWarehouses,
            ).getOrThrow()
        }

        val itemId = seedAccessItem(
            workspaceId = workspace.id,
            warehouseId = whId,
            warehouseName = "华南原料仓",
            name = "不锈钢六角螺栓 M8×30",
            sku = "CN-M8-30",
            category = "五金紧固件",
            subCategory = "外六角螺栓",
            specifications = "SUS304 表面钝化处理",
            location = "A区03架",
            uom = "盒",
            qtyOfPkg = 100.0,
            inStockQty = 50.0,
            notes = "产线B常用料",
        )

        val observed = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceItems(workspace.id)
                .first { snap -> snap.data.any { it.id == itemId } }
        }
        val savedItem = observed.data.first { it.id == itemId }
        assertEquals("不锈钢六角螺栓 M8×30", savedItem.name)
        assertEquals("华南原料仓", savedItem.warehouseName)
        assertEquals("盒", savedItem.uom)
        assertEquals("五金紧固件", savedItem.category)
        assertEquals("外六角螺栓", savedItem.subCategory)
        assertEquals("SUS304 表面钝化处理", savedItem.specifications)
    }

    @Test
    fun chemicalBatchesAndMultiDelete_trackExpiryUomsAndCleanUpOrphanedLots() = runBlocking {
        signInTestUser("chem_owner_${UUID.randomUUID()}@test.com")
        val repository = InventoryRepository(firestore, auth)
        val workspace = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.createWorkspace("Chem Depot").getOrThrow()
        }

        val itemAId = seedAccessItem(
            workspaceId = workspace.id,
            name = "Citric Acid Anhydrous",
            sku = "CHM-CIT-01",
            category = "Chemicals",
            uom = "kg",
            inStockQty = 120.0,
        )
        val itemBId = seedAccessItem(
            workspaceId = workspace.id,
            name = "HDPE Packaging Bags",
            sku = "PKG-BAG-02",
            category = "Packaging",
            uom = "bags",
            inStockQty = 50.0,
        )

        val itemsSnap = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceItems(workspace.id).first { it.data.size >= 2 }
        }
        val itemA = itemsSnap.data.first { it.id == itemAId }
        val itemB = itemsSnap.data.first { it.id == itemBId }

        withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.addBatch(
                workspaceId = workspace.id,
                item = itemA,
                batchNumber = "LOT-2026-A",
                manufactureDate = "2026-01-15",
                expiryDate = "2027-06-30",
                quantity = 40.0,
                uom = "kg",
                notes = "40 kg fiber drum",
            ).getOrThrow()
        }
        val drumBatchId = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.addBatch(
                workspaceId = workspace.id,
                item = itemA,
                batchNumber = "LOT-2026-B",
                manufactureDate = "2026-02-01",
                expiryDate = "2027-06-30",
                quantity = 4.0,
                uom = "drum",
                notes = "4 drums",
            ).getOrThrow()
        }
        withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.addBatch(
                workspaceId = workspace.id,
                item = itemB,
                batchNumber = "LOT-BAG-99",
                manufactureDate = "2026-03-01",
                expiryDate = "2028-01-31",
                quantity = 20.0,
                uom = "bags",
                notes = "20 woven bags",
            ).getOrThrow()
        }

        val batchesSnap = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceBatches(workspace.id).first { it.data.size == 3 }
        }
        val drumLot = batchesSnap.data.first { it.id == drumBatchId }
        assertEquals("drum", drumLot.uom)

        withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.updateBatch(drumLot.copy(quantity = 6.0)).getOrThrow()
        }
        val updatedBatches = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceBatches(workspace.id)
                .first { snap -> snap.data.firstOrNull { it.id == drumBatchId }?.quantity == 6.0 }
                .data
        }
        assertEquals(6.0, updatedBatches.first { it.id == drumBatchId }.quantity, 0.0001)

        val deletedCount = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.deleteItems(
                workspaceId = workspace.id,
                items = listOf(itemA, itemB),
                linkedBatches = updatedBatches,
            ).getOrThrow()
        }
        assertEquals(2, deletedCount)

        val remainingBatches = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceBatches(workspace.id).first { it.data.isEmpty() }.data
        }
        assertTrue(remainingBatches.isEmpty())
    }

    @Test
    fun bulkDeleteItems_removesBatchesNotPassedInMemory() = runBlocking {
        signInTestUser("bulk_del_owner_${UUID.randomUUID()}@test.com")
        val repository = InventoryRepository(firestore, auth)
        val workspace = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.createWorkspace("Bulk Delete Cleanup").getOrThrow()
        }

        val itemAId = seedAccessItem(
            workspaceId = workspace.id,
            name = "Solvent Alpha",
            sku = "SOL-A-01",
            uom = "kg",
            inStockQty = 50.0,
        )
        val itemBId = seedAccessItem(
            workspaceId = workspace.id,
            name = "Solvent Beta",
            sku = "SOL-B-02",
            uom = "kg",
            inStockQty = 75.0,
        )
        val itemsSnap = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceItems(workspace.id).first { it.data.size >= 2 }
        }
        val itemA = itemsSnap.data.first { it.id == itemAId }
        val itemB = itemsSnap.data.first { it.id == itemBId }

        withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.addBatch(
                workspaceId = workspace.id,
                item = itemA,
                batchNumber = "LOT-SOL-1",
                expiryDate = "2027-06-30",
                quantity = 20.0,
                uom = "kg",
                notes = "First batch",
            ).getOrThrow()
            repository.addBatch(
                workspaceId = workspace.id,
                item = itemB,
                batchNumber = "LOT-SOL-2",
                expiryDate = "2027-07-31",
                quantity = 30.0,
                uom = "kg",
                notes = "Unpassed batch",
            ).getOrThrow()
        }

        withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceBatches(workspace.id).first { it.data.size == 2 }
        }

        val deletedCount = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.deleteItems(
                workspaceId = workspace.id,
                items = listOf(itemA, itemB),
                linkedBatches = emptyList(),
            ).getOrThrow()
        }
        assertEquals(2, deletedCount)

        val batchesSnapshot = withTimeout(DEFAULT_TIMEOUT_MS) {
            firestore.collection("workspaces")
                .document(workspace.id)
                .collection("batches")
                .get()
                .await()
        }
        assertTrue(
            "Expected all batches to be deleted even when linkedBatches is empty",
            batchesSnapshot.isEmpty,
        )
    }

    @Test
    fun physicalCountAndBatchAutoSum_updatesCountWithoutOverwritingClosingBalance() = runBlocking {
        signInTestUser("count_owner_${UUID.randomUUID()}@test.com")
        val repository = InventoryRepository(firestore, auth)
        val workspace = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.createWorkspace("Audit Warehouse").getOrThrow()
        }

        val itemId = seedAccessItem(
            workspaceId = workspace.id,
            name = "Titanium Dioxide",
            sku = "CHM-TIO2",
            uom = "kg",
            warehouseName = "Main Warehouse",
            inStockQty = 100.0,
        )

        val createdItem = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceItems(workspace.id)
                .first { snap -> snap.data.any { it.id == itemId } }
                .data.first { it.id == itemId }
        }
        assertEquals(null, createdItem.physicalCountQty)

        withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.savePhysicalCount(workspace.id, createdItem, 95.0).getOrThrow()
        }
        val afterManual = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceItems(workspace.id)
                .first { snap -> snap.data.firstOrNull { it.id == itemId }?.physicalCountQty == 95.0 }
                .data.first { it.id == itemId }
        }
        assertEquals(100.0, afterManual.inStockQty, 0.0001)
        assertEquals(95.0, afterManual.physicalCountQty ?: -1.0, 0.0001)
        assertEquals(-5.0, afterManual.countVariance ?: -1.0, 0.0001)

        val batch1Id = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.addBatch(
                workspaceId = workspace.id,
                item = afterManual,
                batchNumber = "LOT-T1",
                manufactureDate = "2026-01-01",
                expiryDate = "2028-01-01",
                quantity = 40.0,
                uom = "kg",
                notes = "Bay 1",
                warehouseName = "Bay 1",
                existingBatchesForItem = emptyList(),
                syncItemPhysicalCount = true,
            ).getOrThrow()
        }
        val afterLot1 = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceItems(workspace.id)
                .first { snap -> snap.data.firstOrNull { it.id == itemId }?.physicalCountQty == 40.0 }
                .data.first { it.id == itemId }
        }
        assertEquals(100.0, afterLot1.inStockQty, 0.0001)

        val lotsAfter1 = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceBatches(workspace.id)
                .first { snap -> snap.data.any { it.id == batch1Id } }
                .data.filter { it.itemId == itemId }
        }

        val batch2Id = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.addBatch(
                workspaceId = workspace.id,
                item = afterLot1,
                batchNumber = "LOT-T2",
                manufactureDate = "2026-02-01",
                expiryDate = "2028-02-01",
                quantity = 65.0,
                uom = "kg",
                notes = "Bay 2",
                warehouseName = "Bay 2",
                existingBatchesForItem = lotsAfter1,
                syncItemPhysicalCount = true,
            ).getOrThrow()
        }
        val afterLot2 = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceItems(workspace.id)
                .first { snap -> snap.data.firstOrNull { it.id == itemId }?.physicalCountQty == 105.0 }
                .data.first { it.id == itemId }
        }
        assertEquals(100.0, afterLot2.inStockQty, 0.0001)
        assertEquals(5.0, afterLot2.countVariance ?: -1.0, 0.0001)

        val lotsAfter2 = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceBatches(workspace.id)
                .first { snap -> snap.data.count { it.itemId == itemId } == 2 }
                .data.filter { it.itemId == itemId }
        }
        val lot2 = lotsAfter2.first { it.id == batch2Id }
        val lot1 = lotsAfter2.first { it.id == batch1Id }

        withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.updateBatch(
                batch = lot2.copy(quantity = 60.0),
                existingBatchesForItem = lotsAfter2,
                syncItemPhysicalCount = true,
            ).getOrThrow()
        }
        val afterEditLot = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceItems(workspace.id)
                .first { snap -> snap.data.firstOrNull { it.id == itemId }?.physicalCountQty == 100.0 }
                .data.first { it.id == itemId }
        }
        assertEquals(0.0, afterEditLot.countVariance ?: -1.0, 0.0001)
        assertEquals(100.0, afterEditLot.inStockQty, 0.0001)

        val lotsBeforeDelete = listOf(lot1, lot2.copy(quantity = 60.0))
        withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.deleteBatch(
                workspaceId = workspace.id,
                batch = lot1,
                existingBatchesForItem = lotsBeforeDelete,
                syncItemPhysicalCount = true,
            ).getOrThrow()
        }
        val afterDeleteLot = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceItems(workspace.id)
                .first { snap -> snap.data.firstOrNull { it.id == itemId }?.physicalCountQty == 60.0 }
                .data.first { it.id == itemId }
        }
        assertEquals(-40.0, afterDeleteLot.countVariance ?: -1.0, 0.0001)
        assertEquals(100.0, afterDeleteLot.inStockQty, 0.0001)

        val historyLogs = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceCountHistory(workspace.id)
                .first { snap -> snap.data.count { it.itemId == itemId } >= 5 }
                .data.filter { it.itemId == itemId }
        }
        assertTrue(historyLogs.any { it.physicalCountQty == 95.0 && it.status == "SHORT" && it.variance == -5.0 })
        assertTrue(historyLogs.any { it.physicalCountQty == 100.0 && it.status == "MATCH" && it.variance == 0.0 })

        withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.savePhysicalCount(workspace.id, afterDeleteLot, null).getOrThrow()
        }
        val afterClear = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceItems(workspace.id)
                .first { snap -> snap.data.firstOrNull { it.id == itemId }?.physicalCountQty == null }
                .data.first { it.id == itemId }
        }
        assertEquals(100.0, afterClear.inStockQty, 0.0001)
        assertEquals(false, afterClear.isCounted)
    }

    @Test
    fun externalSyncItemWithEmptyWarehouseAndMissingCreatedAt_loadsAndSupportsPhysicalCount() = runBlocking {
        signInTestUser("sync_owner_${UUID.randomUUID()}@test.com")
        val repository = InventoryRepository(firestore, auth)
        val workspace = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.createWorkspace("Access Bridge").getOrThrow()
        }

        val itemId = seedAccessItem(
            workspaceId = workspace.id,
            documentId = "access_item_801",
            name = "Access Synced Solvent 甲苯",
            sku = "ACC-801",
            category = "Solvents",
            location = "B-12",
            uom = "drum",
            qtyOfPkg = 1.0,
            inStockQty = 80.0,
        )

        val observed = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceItems(workspace.id)
                .first { snap -> snap.data.any { it.id == itemId } }
                .data.first { it.id == itemId }
        }
        assertEquals("", observed.warehouseId)
        assertEquals(80.0, observed.inStockQty, 0.0001)
        assertEquals("Access Synced Solvent 甲苯", observed.name)

        withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.savePhysicalCount(workspace.id, observed, 75.0).getOrThrow()
        }

        val afterCount = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceItems(workspace.id)
                .first { snap -> snap.data.firstOrNull { it.id == itemId }?.physicalCountQty == 75.0 }
                .data.first { it.id == itemId }
        }
        assertEquals(80.0, afterCount.inStockQty, 0.0001)
        assertEquals(75.0, afterCount.physicalCountQty ?: -1.0, 0.0001)
        assertEquals(-5.0, afterCount.countVariance ?: -1.0, 0.0001)

        // Simulate external Access tool updating inStockQty (80 -> 95) without overwriting physicalCountQty (75)
        val patchUri = URI.create(
            "http://127.0.0.1:8085/v1/projects/demo-no-project/databases/$databaseId/documents/workspaces/${workspace.id}/items/$itemId?updateMask.fieldPaths=inStockQty"
        )
        val patchJson = """{"fields":{"inStockQty":{"doubleValue":95.0}}}"""
        val httpClient = HttpClient.newHttpClient()
        val patchRequest = HttpRequest.newBuilder(patchUri)
            .header("Authorization", "Bearer owner")
            .header("Content-Type", "application/json; charset=UTF-8")
            .method("PATCH", HttpRequest.BodyPublishers.ofString(patchJson, Charsets.UTF_8))
            .build()
        val patchResponse = httpClient.send(patchRequest, HttpResponse.BodyHandlers.ofString())
        assertTrue(
            "Expected 200 patching external doc, got ${patchResponse.statusCode()}: ${patchResponse.body()}",
            patchResponse.statusCode() in 200..299,
        )

        val afterExternalSync = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceItems(workspace.id)
                .first { snap -> snap.data.firstOrNull { it.id == itemId }?.inStockQty == 95.0 }
                .data.first { it.id == itemId }
        }
        assertEquals(95.0, afterExternalSync.inStockQty, 0.0001)
        assertEquals(75.0, afterExternalSync.physicalCountQty ?: -1.0, 0.0001)
        assertEquals(-20.0, afterExternalSync.countVariance ?: -1.0, 0.0001)

        val extHistory = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceCountHistory(workspace.id)
                .first { snap -> snap.data.any { it.itemId == itemId } }
                .data.first { it.itemId == itemId }
        }
        assertEquals(80.0, extHistory.erpClosingBalance, 0.0001)
        assertEquals(75.0, extHistory.physicalCountQty, 0.0001)
        assertEquals(-5.0, extHistory.variance, 0.0001)
        assertEquals("SHORT", extHistory.status)
    }

    @Test
    fun receivedDateOnlyBatch_multiLocationCount_andWarehouseAssignmentPreservedAcrossAccessSync() = runBlocking {
        signInTestUser("upgrade_owner_${UUID.randomUUID()}@test.com")
        val repository = InventoryRepository(firestore, auth)
        val workspace = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.createWorkspace("Markhor V2 Hub").getOrThrow()
        }

        val initialWarehouses = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceWarehouses(workspace.id).first { it.data.isNotEmpty() }.data
        }
        val northDepotId = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.addWarehouse(
                workspaceId = workspace.id,
                code = "WH-N1",
                name = "North Depot",
                location = "Block N · Gate 3",
                managerName = "Bilal",
                isDefault = false,
                notes = "Custom depot for bulk resins",
                existingWarehouses = initialWarehouses,
            ).getOrThrow()
        }
        val warehouses = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceWarehouses(workspace.id).first { it.data.size == 2 }.data
        }
        val northDepot = warehouses.first { it.id == northDepotId }

        // 1. Seed unassigned synced item (warehouseId = "") from Access sync
        val itemId = seedAccessItem(
            workspaceId = workspace.id,
            documentId = "sync_resin_01",
            name = "Epoxy Resin E44",
            sku = "RES-E44",
            warehouseId = "",
            warehouseName = "",
            category = "Resins",
            uom = "pcs",
            inStockQty = 850.0,
        )
        val syncedItem = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceItems(workspace.id)
                .first { snap -> snap.data.any { it.id == itemId } }
                .data.first { it.id == itemId }
        }
        assertEquals("", syncedItem.warehouseId)

        // 2. Assign unassigned item to custom North Depot warehouse
        val assignedCount = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.assignItemsWarehouse(
                workspaceId = workspace.id,
                items = listOf(syncedItem),
                warehouse = northDepot,
            ).getOrThrow()
        }
        assertEquals(1, assignedCount)

        val assignedItem = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceItems(workspace.id)
                .first { snap -> snap.data.firstOrNull { it.id == itemId }?.warehouseId == northDepot.id }
                .data.first { it.id == itemId }
        }
        assertEquals("North Depot", assignedItem.warehouseName)
        assertEquals(850.0, assignedItem.inStockQty, 0.0001)

        // 3. Add a batch with receivedDate ONLY (blank manufactureDate & expiryDate)
        val noExpBatchId = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.addBatch(
                workspaceId = workspace.id,
                item = assignedItem,
                batchNumber = "LOT-RCV-2026",
                receivedDate = "2026-04-12",
                manufactureDate = "",
                expiryDate = "",
                quantity = 300.0,
                uom = "pcs",
                notes = "No expiry resin drums",
                warehouseId = northDepot.id,
                warehouseName = northDepot.name,
            ).getOrThrow()
        }
        val noExpBatch = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceBatches(workspace.id)
                .first { snap -> snap.data.any { it.id == noExpBatchId } }
                .data.first { it.id == noExpBatchId }
        }
        assertEquals("2026-04-12", noExpBatch.receivedDate)
        assertEquals("", noExpBatch.manufactureDate)
        assertEquals("", noExpBatch.expiryDate)
        assertEquals(BatchExpiryStatus.NO_EXPIRY, noExpBatch.expiryStatus)

        // 4. Record multi-location physical count (500 + 400 = 900 vs ERP Closing Balance 850 -> +50 EXTRA)
        val multiLocations = listOf(
            LocationCountBreakdown(
                locationName = "Location A",
                warehouseId = northDepot.id,
                warehouseName = northDepot.name,
                quantity = 500.0,
                uom = "pcs",
            ),
            LocationCountBreakdown(
                locationName = "Location B",
                warehouseId = northDepot.id,
                warehouseName = northDepot.name,
                quantity = 400.0,
                uom = "pcs",
            ),
        )
        withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.savePhysicalCount(
                workspaceId = workspace.id,
                item = assignedItem,
                countedQty = 900.0,
                batchesForItem = listOf(noExpBatch),
                locationCounts = multiLocations,
                notes = "Counted across Rack A and Rack B",
            ).getOrThrow()
        }

        val countedItem = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceItems(workspace.id)
                .first { snap -> snap.data.firstOrNull { it.id == itemId }?.physicalCountQty == 900.0 }
                .data.first { it.id == itemId }
        }
        assertEquals(850.0, countedItem.inStockQty, 0.0001)
        assertEquals(900.0, countedItem.physicalCountQty ?: -1.0, 0.0001)
        assertEquals(50.0, countedItem.countVariance ?: -1.0, 0.0001)
        assertEquals(2, countedItem.locationCounts.size)
        assertEquals(500.0, countedItem.locationCounts.first { it.locationName == "Location A" }.quantity, 0.0001)
        assertEquals(400.0, countedItem.locationCounts.first { it.locationName == "Location B" }.quantity, 0.0001)

        val historySnapshot = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceCountHistory(workspace.id)
                .first { snap -> snap.data.any { it.itemId == itemId && it.physicalCountQty == 900.0 } }
                .data.first { it.itemId == itemId && it.physicalCountQty == 900.0 }
        }
        assertEquals(850.0, historySnapshot.erpClosingBalance, 0.0001)
        assertEquals(900.0, historySnapshot.physicalCountQty, 0.0001)
        assertEquals(50.0, historySnapshot.variance, 0.0001)
        assertEquals("EXTRA", historySnapshot.status)
        assertEquals(2, historySnapshot.locationBreakdown.size)
        assertEquals(1, historySnapshot.batchBreakdown.size)
        assertEquals("2026-04-12", historySnapshot.batchBreakdown.first().receivedDate)
        assertEquals(BatchExpiryStatus.NO_EXPIRY, historySnapshot.batchBreakdown.first().expiryStatusEnum)

        // 5. Simulate external Access sync.py REST PATCH updating only inStockQty (850 -> 900);
        // verify app-assigned warehouseId, warehouseName, locationCounts, and physicalCountQty survive intact.
        val patchUri = URI.create(
            "http://127.0.0.1:8085/v1/projects/demo-no-project/databases/$databaseId/documents/workspaces/${workspace.id}/items/$itemId?updateMask.fieldPaths=inStockQty"
        )
        val patchJson = """{"fields":{"inStockQty":{"doubleValue":900.0}}}"""
        val httpClient = HttpClient.newHttpClient()
        val patchRequest = HttpRequest.newBuilder(patchUri)
            .header("Authorization", "Bearer owner")
            .header("Content-Type", "application/json; charset=UTF-8")
            .method("PATCH", HttpRequest.BodyPublishers.ofString(patchJson, Charsets.UTF_8))
            .build()
        val patchResponse = httpClient.send(patchRequest, HttpResponse.BodyHandlers.ofString())
        assertTrue(
            "Expected 200 patching external doc, got ${patchResponse.statusCode()}: ${patchResponse.body()}",
            patchResponse.statusCode() in 200..299,
        )

        val postSyncItem = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceItems(workspace.id)
                .first { snap -> snap.data.firstOrNull { it.id == itemId }?.inStockQty == 900.0 }
                .data.first { it.id == itemId }
        }
        assertEquals(900.0, postSyncItem.inStockQty, 0.0001)
        assertEquals(northDepot.id, postSyncItem.warehouseId)
        assertEquals("North Depot", postSyncItem.warehouseName)
        assertEquals(900.0, postSyncItem.physicalCountQty ?: -1.0, 0.0001)
        assertEquals(0.0, postSyncItem.countVariance ?: -1.0, 0.0001)
        assertEquals(2, postSyncItem.locationCounts.size)
    }

    @Test
    fun naturalSkuOrder_threeDecimalCounts_andRealtimeTeamChat_persistCleanly() = runBlocking {
        signInTestUser("v3_owner_${UUID.randomUUID()}@test.com")
        val repository = InventoryRepository(firestore, auth)
        val workspace = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.createWorkspace("Markhor V3 Hub").getOrThrow()
        }

        // 1. Seed SKUs out of order (AER00010, AER00002, AER00001) and verify natural SKU ordering
        seedAccessItem(
            workspaceId = workspace.id,
            documentId = "sku_10",
            name = "Aerosol Valve 10",
            sku = "AER00010",
            uom = "pcs",
            inStockQty = 100.0,
        )
        seedAccessItem(
            workspaceId = workspace.id,
            documentId = "sku_2",
            name = "Aerosol Valve 2",
            sku = "AER00002",
            uom = "kg",
            inStockQty = 40.0,
        )
        seedAccessItem(
            workspaceId = workspace.id,
            documentId = "sku_1",
            name = "Aerosol Additive 1",
            sku = "AER00001",
            uom = "kg",
            inStockQty = 15.25,
        )

        val sortedItems = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceItems(workspace.id)
                .first { snap -> snap.data.size == 3 }
                .data
        }
        assertEquals(listOf("AER00001", "AER00002", "AER00010"), sortedItems.map { it.sku })

        // 2. Record 3-decimal physical count via batches + external Access PATCH doubleValue
        val item2 = sortedItems.first { it.sku == "AER00002" }
        withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.addBatch(
                workspaceId = workspace.id,
                item = item2,
                batchNumber = "LOT-DEC-01",
                receivedDate = "2026-04-15",
                manufactureDate = "",
                expiryDate = "",
                quantity = 33.175,
                uom = "kg",
                notes = "Scale 1",
                existingBatchesForItem = emptyList(),
                syncItemPhysicalCount = false,
            ).getOrThrow()
        }
        val item2Batches = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceBatches(workspace.id)
                .first { snap -> snap.data.any { it.itemId == item2.id } }
                .data.filter { it.itemId == item2.id }
        }
        withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.addBatch(
                workspaceId = workspace.id,
                item = item2,
                batchNumber = "LOT-DEC-02",
                receivedDate = "2026-04-15",
                manufactureDate = "",
                expiryDate = "",
                quantity = 12.375,
                uom = "kg",
                notes = "Scale 2",
                existingBatchesForItem = item2Batches,
                syncItemPhysicalCount = true,
            ).getOrThrow()
        }

        val countedItem2 = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceItems(workspace.id)
                .first { snap -> snap.data.firstOrNull { it.id == item2.id }?.physicalCountQty == 45.55 }
                .data.first { it.id == item2.id }
        }
        assertEquals(40.0, countedItem2.inStockQty, 0.0001)
        assertEquals(45.55, countedItem2.physicalCountQty ?: -1.0, 0.0001)
        assertEquals(5.55, countedItem2.countVariance ?: -1.0, 0.0001)

        val decimalHistory = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceCountHistory(workspace.id)
                .first { snap -> snap.data.any { it.itemId == item2.id && it.physicalCountQty == 45.55 } }
                .data.first { it.itemId == item2.id && it.physicalCountQty == 45.55 }
        }
        assertEquals(5.55, decimalHistory.variance, 0.0001)
        assertEquals("EXTRA", decimalHistory.status)

        // Simulate Access doubleValue sync PATCH updating inStockQty (40.0 -> 42.125)
        val patchUri = URI.create(
            "http://127.0.0.1:8085/v1/projects/demo-no-project/databases/$databaseId/documents/workspaces/${workspace.id}/items/${item2.id}?updateMask.fieldPaths=inStockQty"
        )
        val patchJson = """{"fields":{"inStockQty":{"doubleValue":42.125}}}"""
        val httpClient = HttpClient.newHttpClient()
        val patchRequest = HttpRequest.newBuilder(patchUri)
            .header("Authorization", "Bearer owner")
            .header("Content-Type", "application/json; charset=UTF-8")
            .method("PATCH", HttpRequest.BodyPublishers.ofString(patchJson, Charsets.UTF_8))
            .build()
        val patchResponse = httpClient.send(patchRequest, HttpResponse.BodyHandlers.ofString())
        assertTrue(patchResponse.statusCode() in 200..299)

        val postAccessItem2 = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceItems(workspace.id)
                .first { snap -> snap.data.firstOrNull { it.id == item2.id }?.inStockQty == 42.125 }
                .data.first { it.id == item2.id }
        }
        assertEquals(42.125, postAccessItem2.inStockQty, 0.0001)
        assertEquals(45.55, postAccessItem2.physicalCountQty ?: -1.0, 0.0001)
        assertEquals(3.425, postAccessItem2.countVariance ?: -1.0, 0.0001)

        // 3. Real-time Team Chat with Priority Tag & Tagged SKU + Immutability Check
        val messageId = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.sendTeamMessage(
                workspaceId = workspace.id,
                text = "@Supervisor please inspect weight variance on ${postAccessItem2.sku}",
                tag = MessageTagPriority.SHORTAGE_ALERT,
                taggedItems = listOf(postAccessItem2),
            ).getOrThrow()
        }

        val messages = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceMessages(workspace.id)
                .first { snap -> snap.data.any { it.id == messageId } }
                .data
        }
        val sentMsg = messages.first { it.id == messageId }
        assertEquals(MessageTagPriority.SHORTAGE_ALERT, sentMsg.tagEnum)
        assertEquals("Shortage Alert", sentMsg.tag)
        assertEquals(1, sentMsg.taggedItems.size)
        assertEquals("AER00002", sentMsg.taggedItems.first().sku)
        assertEquals(42.125, sentMsg.taggedItems.first().erpClosingBalance, 0.0001)
        assertEquals(45.55, sentMsg.taggedItems.first().physicalCountQty ?: -1.0, 0.0001)

        // Verify team messages are immutable
        val msgRef = firestore.collection("workspaces").document(workspace.id)
            .collection("messages").document(messageId)
        val editErr = runCatching { msgRef.update("text", "Tampered").await() }.exceptionOrNull()
        assertNotNull(editErr)
        assertEquals(
            FirebaseFirestoreException.Code.PERMISSION_DENIED,
            editErr?.unwrapFirestoreException()?.code,
        )
    }

    @Test
    fun packageCalculatorBreakdowns_persistAcrossLocationsBatchesAndCountHistory() = runBlocking {
        signInTestUser("pkg_owner_${UUID.randomUUID()}@test.com")
        val repository = InventoryRepository(firestore, auth)
        val workspace = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.createWorkspace("Pkg Calc Hub").getOrThrow()
        }

        val itemId = seedAccessItem(
            workspaceId = workspace.id,
            documentId = "pkg_item_01",
            name = "Carton Box E44",
            sku = "PKG-001",
            uom = "pcs",
            qtyOfPkg = 300.0,
            inStockQty = 600.0,
        )
        val item = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceItems(workspace.id)
                .first { snap -> snap.data.any { it.id == itemId } }
                .data.first { it.id == itemId }
        }

        // 1. Multi-location count with per-location package breakdowns aggregates cleanly onto item + CountHistory
        val locations = listOf(
            LocationCountBreakdown(
                locationName = "Rack A1",
                quantity = 600.0,
                uom = "pcs",
                packageSummary = "2 Ctn × 300 = 600 pcs",
            ),
            LocationCountBreakdown(
                locationName = "Rack B2",
                quantity = 160.0,
                uom = "pcs",
                packageSummary = "0.5 Ctn × 300 + 10 = 160 pcs",
            ),
        )
        withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.savePhysicalCount(
                workspaceId = workspace.id,
                item = item,
                countedQty = 760.0,
                locationCounts = locations,
                notes = "Package calculator audit",
            ).getOrThrow()
        }

        val countedItem = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceItems(workspace.id)
                .first { snap -> snap.data.firstOrNull { it.id == itemId }?.physicalCountQty == 760.0 }
                .data.first { it.id == itemId }
        }
        assertTrue(countedItem.packageSummary.contains("Rack A1: 2 Ctn × 300 = 600 pcs"))
        assertTrue(countedItem.packageSummary.contains("Rack B2: 0.5 Ctn × 300 + 10 = 160 pcs"))
        assertEquals("2 Ctn × 300 = 600 pcs", countedItem.locationCounts.first { it.locationName == "Rack A1" }.packageSummary)

        val locHistory = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceCountHistory(workspace.id)
                .first { snap -> snap.data.any { it.itemId == itemId && it.physicalCountQty == 760.0 } }
                .data.first { it.itemId == itemId && it.physicalCountQty == 760.0 }
        }
        assertEquals(countedItem.packageSummary, locHistory.packageSummary)
        assertEquals("0.5 Ctn × 300 + 10 = 160 pcs", locHistory.locationBreakdown.first { it.locationName == "Rack B2" }.packageSummary)

        // 2. Batch with packageSummary + auto-sum writes batch packageSummary to item + CountHistory
        val batchId = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.addBatch(
                workspaceId = workspace.id,
                item = countedItem,
                batchNumber = "LOT-DRM-1",
                receivedDate = "2026-05-01",
                quantity = 112.0,
                uom = "kg",
                packageSummary = "4 Drum × 25.5 + 10 = 112 kg",
                notes = "Drums checked",
                existingBatchesForItem = emptyList(),
                syncItemPhysicalCount = true,
            ).getOrThrow()
        }
        val savedBatch = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceBatches(workspace.id)
                .first { snap -> snap.data.any { it.id == batchId } }
                .data.first { it.id == batchId }
        }
        assertEquals("4 Drum × 25.5 + 10 = 112 kg", savedBatch.packageSummary)

        val afterBatchAutoSum = withTimeout(FLOW_TIMEOUT_MS) {
            repository.observeWorkspaceItems(workspace.id)
                .first { snap -> snap.data.firstOrNull { it.id == itemId }?.physicalCountQty == 112.0 }
                .data.first { it.id == itemId }
        }
        assertTrue(afterBatchAutoSum.packageSummary.contains("LOT-DRM-1: 4 Drum × 25.5 + 10 = 112 kg"))
    }

    @Test
    fun paginationAndDeltaSync_fetchesTwentyPerPageAndOnlyChangedDocuments() = runBlocking {
        signInTestUser("delta_owner_${UUID.randomUUID()}@test.com")
        val repository = InventoryRepository(firestore, auth)
        val workspace = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.createWorkspace("Delta Sync Hub").getOrThrow()
        }

        // Seed 25 items via Access Admin REST API with explicit updatedAt/lastUpdated timestamps
        val httpClient = HttpClient.newHttpClient()
        for (i in 1..25) {
            val docId = "acc_page_${i.toString().padStart(2, '0')}"
            val sku = "PAG-${i.toString().padStart(3, '0')}"
            val docUrl = URI.create(
                "http://127.0.0.1:8085/v1/projects/demo-no-project/databases/$databaseId/documents/workspaces/${workspace.id}/items?documentId=$docId"
            )
            val json = """
                {
                  "fields": {
                    "workspaceId": {"stringValue": "${workspace.id}"},
                    "name": {"stringValue": "Paginated SKU $i"},
                    "sku": {"stringValue": "$sku"},
                    "uom": {"stringValue": "kg"},
                    "inStockQty": {"doubleValue": ${i * 10.0}},
                    "updatedAt": {"timestampValue": "2026-01-01T00:00:${i.toString().padStart(2, '0')}Z"},
                    "lastUpdated": {"timestampValue": "2026-01-01T00:00:${i.toString().padStart(2, '0')}Z"}
                  }
                }
            """.trimIndent()
            val req = HttpRequest.newBuilder(docUrl)
                .header("Authorization", "Bearer owner")
                .header("Content-Type", "application/json; charset=UTF-8")
                .POST(HttpRequest.BodyPublishers.ofString(json, Charsets.UTF_8))
                .build()
            val resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString())
            assertTrue("Expected 2xx creating $docId, got ${resp.statusCode()}", resp.statusCode() in 200..299)
        }

        // 1. Page 1 returns 20 items with hasMore = true
        val page1 = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.fetchWorkspaceItemsPage(
                workspaceId = workspace.id,
                pageSize = 20L,
            )
        }
        assertEquals(20, page1.items.size)
        assertTrue(page1.hasMore)
        assertNotNull(page1.lastSnapshot)

        // 2. Page 2 using startAfterSnapshot returns remaining 5 items with hasMore = false
        val page2 = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.fetchWorkspaceItemsPage(
                workspaceId = workspace.id,
                pageSize = 20L,
                startAfterSnapshot = page1.lastSnapshot,
            )
        }
        assertEquals(5, page2.items.size)
        assertFalse(page2.hasMore)
        val combinedIds = (page1.items + page2.items).map { it.id }.toSet()
        assertEquals(25, combinedIds.size)

        // 3. Delta sync since maxTimestamp returns 0 items before any new changes
        val sinceCursor = checkNotNull(page2.maxTimestamp ?: page1.maxTimestamp)
        val emptyDelta = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.fetchWorkspaceItemsDelta(workspace.id, sinceCursor)
        }
        assertTrue(emptyDelta.changedItems.isEmpty())

        // 4. Simulate PC updating ONLY 1 item (lastUpdated only, testing fallback too)
        val patchUri = URI.create(
            "http://127.0.0.1:8085/v1/projects/demo-no-project/databases/$databaseId/documents/workspaces/${workspace.id}/items/acc_page_07?updateMask.fieldPaths=inStockQty&updateMask.fieldPaths=lastUpdated"
        )
        val patchJson = """
            {
              "fields": {
                "inStockQty": {"doubleValue": 777.5},
                "lastUpdated": {"timestampValue": "2026-01-02T00:00:00Z"}
              }
            }
        """.trimIndent()
        val patchReq = HttpRequest.newBuilder(patchUri)
            .header("Authorization", "Bearer owner")
            .header("Content-Type", "application/json; charset=UTF-8")
            .method("PATCH", HttpRequest.BodyPublishers.ofString(patchJson, Charsets.UTF_8))
            .build()
        val patchResp = httpClient.send(patchReq, HttpResponse.BodyHandlers.ofString())
        assertTrue("Expected 2xx patching acc_page_07, got ${patchResp.statusCode()}", patchResp.statusCode() in 200..299)

        val deltaResult = withTimeout(DEFAULT_TIMEOUT_MS) {
            repository.fetchWorkspaceItemsDelta(workspace.id, sinceCursor)
        }
        assertEquals(1, deltaResult.changedItems.size)
        assertEquals("acc_page_07", deltaResult.changedItems.first().id)
        assertEquals(777.5, deltaResult.changedItems.first().inStockQty, 0.0001)
    }

    private companion object {
        const val DEFAULT_TIMEOUT_MS = 5000L
        const val FLOW_TIMEOUT_MS = 4000L
    }
}
