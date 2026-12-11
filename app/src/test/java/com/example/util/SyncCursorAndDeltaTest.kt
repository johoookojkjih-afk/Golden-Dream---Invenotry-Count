package com.example.util

import android.content.SharedPreferences
import com.example.data.model.InventoryItem
import com.example.data.model.StockBatch
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class SyncCursorAndDeltaTest {

    private fun createInMemoryPrefs(): SharedPreferences {
        val backing = linkedMapOf<String, Any?>()

        lateinit var editorProxy: SharedPreferences.Editor
        editorProxy = Proxy.newProxyInstance(
            SharedPreferences.Editor::class.java.classLoader,
            arrayOf(SharedPreferences.Editor::class.java),
        ) { _, method, args ->
            when (method.name) {
                "putLong" -> {
                    backing[args[0] as String] = args[1] as Long
                    editorProxy
                }
                "putInt" -> {
                    backing[args[0] as String] = args[1] as Int
                    editorProxy
                }
                "putBoolean" -> {
                    backing[args[0] as String] = args[1] as Boolean
                    editorProxy
                }
                "putString" -> {
                    backing[args[0] as String] = args[1] as? String
                    editorProxy
                }
                "remove" -> {
                    backing.remove(args[0] as String)
                    editorProxy
                }
                "clear" -> {
                    backing.clear()
                    editorProxy
                }
                "apply" -> null
                "commit" -> true
                else -> null
            }
        } as SharedPreferences.Editor

        return Proxy.newProxyInstance(
            SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java),
        ) { _, method, args ->
            when (method.name) {
                "contains" -> backing.containsKey(args[0] as String)
                "getLong" -> (backing[args[0] as String] as? Long) ?: (args[1] as Long)
                "getInt" -> (backing[args[0] as String] as? Int) ?: (args[1] as Int)
                "getBoolean" -> (backing[args[0] as String] as? Boolean) ?: (args[1] as Boolean)
                "getString" -> (backing[args[0] as String] as? String) ?: (args[1] as? String)
                "getAll" -> backing.toMap()
                "edit" -> editorProxy
                else -> null
            }
        } as SharedPreferences
    }

    @Test
    fun inMemoryCursorStore_tracksMonotonicTimestampsAndInitialFlags() {
        val store = InMemorySyncCursorStore()
        assertNull(store.getCursorTimestamp("u1", "ws1", SyncCollectionCursor.ITEMS))
        assertFalse(store.isInitialLoadComplete("u1", "ws1", SyncCollectionCursor.ITEMS))

        val older = Timestamp(1_700_000_000L, 100)
        val newer = Timestamp(1_700_000_500L, 250)

        store.saveCursorTimestamp("u1", "ws1", SyncCollectionCursor.ITEMS, newer)
        // Saving an older timestamp must not rewind the cursor
        store.saveCursorTimestamp("u1", "ws1", SyncCollectionCursor.ITEMS, older)
        assertEquals(newer, store.getCursorTimestamp("u1", "ws1", SyncCollectionCursor.ITEMS))

        store.setInitialLoadComplete("u1", "ws1", SyncCollectionCursor.ITEMS, true)
        store.saveLastSyncWallTimeMs("u1", "ws1", 1_700_000_500_000L)
        assertTrue(store.isInitialLoadComplete("u1", "ws1", SyncCollectionCursor.ITEMS))
        assertEquals(1_700_000_500_000L, store.getLastSyncWallTimeMs("u1", "ws1"))

        // Other workspace remains isolated
        assertNull(store.getCursorTimestamp("u1", "ws2", SyncCollectionCursor.ITEMS))

        store.clearWorkspaceCursors("u1", "ws1")
        assertNull(store.getCursorTimestamp("u1", "ws1", SyncCollectionCursor.ITEMS))
        assertFalse(store.isInitialLoadComplete("u1", "ws1", SyncCollectionCursor.ITEMS))
        assertNull(store.getLastSyncWallTimeMs("u1", "ws1"))
    }

    @Test
    fun sharedPrefsCursorStore_persistsSecondsNanosAndClearsCleanly() {
        val prefs = createInMemoryPrefs()
        val store = SharedPrefsSyncCursorStore(prefs)

        val ts1 = Timestamp(1_710_123_456L, 789_000_123)
        store.saveCursorTimestamp("userA", "wsA", SyncCollectionCursor.BATCHES, ts1)
        store.setInitialLoadComplete("userA", "wsA", SyncCollectionCursor.BATCHES, true)
        store.saveLastSyncWallTimeMs("userA", "wsA", 99_888_777L)

        // Recreate store instance backed by same SharedPreferences
        val reloaded = SharedPrefsSyncCursorStore(prefs)
        assertEquals(ts1, reloaded.getCursorTimestamp("userA", "wsA", SyncCollectionCursor.BATCHES))
        assertTrue(reloaded.isInitialLoadComplete("userA", "wsA", SyncCollectionCursor.BATCHES))
        assertEquals(99_888_777L, reloaded.getLastSyncWallTimeMs("userA", "wsA"))

        reloaded.clearWorkspaceCursors("userA", "wsA")
        assertNull(reloaded.getCursorTimestamp("userA", "wsA", SyncCollectionCursor.BATCHES))
        assertFalse(reloaded.isInitialLoadComplete("userA", "wsA", SyncCollectionCursor.BATCHES))
    }

    @Test
    fun deltaMergeItems_updatesChangedSkuInside140ItemCatalogWithoutDroppingRest() {
        val existing140 = (1..140).map { idx ->
            InventoryItem(
                id = "doc_$idx",
                workspaceId = "ws1",
                sku = "SKU-${idx.toString().padStart(3, '0')}",
                name = "Chemical Item $idx",
                inStockQty = idx.toDouble(),
                updatedAt = Timestamp(1_700_000_000L + idx, 0),
            )
        }

        val changedDoc = existing140[41].copy(
            inStockQty = 999.25,
            updatedAt = Timestamp(1_700_005_000L, 500),
        )
        val merged = DeltaSyncMergeUtils.mergeItemsById(existing140, listOf(changedDoc))

        assertEquals(140, merged.size)
        assertEquals(999.25, merged.first { it.id == "doc_42" }.inStockQty, 0.0001)
        assertEquals(1.0, merged.first { it.id == "doc_1" }.inStockQty, 0.0001)
        assertEquals(140.0, merged.first { it.id == "doc_140" }.inStockQty, 0.0001)

        val newMax = DeltaSyncMergeUtils.maxTimestamp(
            current = Timestamp(1_700_000_200L, 0),
            candidates = merged.asSequence().map { it.updatedAt },
        )
        assertEquals(Timestamp(1_700_005_000L, 500), newMax)
    }

    @Test
    fun deltaMergeBatches_preservesExistingAndSortsFefo() {
        val lotLater = StockBatch(
            id = "b_later",
            itemId = "item_1",
            batchNumber = "LOT-LATER",
            expiryDate = "2028-12-01",
            quantity = 10.0,
        )
        val lotSooner = StockBatch(
            id = "b_sooner",
            itemId = "item_1",
            batchNumber = "LOT-SOON",
            expiryDate = "2026-06-01",
            quantity = 25.0,
        )
        val merged = DeltaSyncMergeUtils.mergeBatchesById(
            existing = listOf(lotLater),
            incoming = listOf(lotSooner),
        )
        assertEquals(listOf("b_sooner", "b_later"), merged.map { it.id })
    }

    @Test
    fun deltaMerge_preservesRecordsWithPendingWritesUntilCommitted() {
        val localUnsynced = InventoryItem(
            id = "doc_pending",
            sku = "CHM-10",
            name = "Caustic Soda",
            physicalCountQty = 75.25,
            hasPendingWrites = true,
        )
        val staleServer = InventoryItem(
            id = "doc_pending",
            sku = "CHM-10",
            name = "Caustic Soda",
            physicalCountQty = 40.0,
            hasPendingWrites = false,
        )
        val mergedPendingKept = DeltaSyncMergeUtils.mergeItemsById(
            existing = listOf(localUnsynced),
            incoming = listOf(staleServer),
        )
        assertEquals(75.25, mergedPendingKept.single().physicalCountQty ?: 0.0, 0.0001)
        assertTrue(mergedPendingKept.single().hasPendingWrites)

        // Once committed server write mirrors latest count (or pending cleared), normal server merge updates
        val committedLocal = localUnsynced.copy(hasPendingWrites = false)
        val mergedAfterCommit = DeltaSyncMergeUtils.mergeItemsById(
            existing = listOf(committedLocal),
            incoming = listOf(staleServer.copy(physicalCountQty = 80.0)),
        )
        assertEquals(80.0, mergedAfterCommit.single().physicalCountQty ?: 0.0, 0.0001)
    }
}
