package com.example.util

import android.content.Context
import com.example.data.model.CountHistory
import com.example.data.model.CountSession
import com.example.data.model.InventoryItem
import com.example.data.model.StockActivity
import com.example.data.model.StockBatch
import com.example.data.model.Warehouse
import com.example.util.QuantityAndSortUtils.naturalSkuComparator
import com.google.firebase.Timestamp

enum class SyncCollectionCursor(val key: String) {
    ITEMS("items"),
    BATCHES("batches"),
    WAREHOUSES("warehouses"),
    COUNT_HISTORY("countHistory"),
    ACTIVITY("activity"),
    COUNT_SESSIONS("countSessions"),
}

interface SyncCursorStore {
    fun getCursorTimestamp(userId: String, workspaceId: String, collection: SyncCollectionCursor): Timestamp?
    fun saveCursorTimestamp(userId: String, workspaceId: String, collection: SyncCollectionCursor, timestamp: Timestamp)
    fun isInitialLoadComplete(userId: String, workspaceId: String, collection: SyncCollectionCursor): Boolean
    fun setInitialLoadComplete(userId: String, workspaceId: String, collection: SyncCollectionCursor, complete: Boolean)
    fun getLastSyncWallTimeMs(userId: String, workspaceId: String): Long?
    fun saveLastSyncWallTimeMs(userId: String, workspaceId: String, epochMillis: Long)
    fun clearWorkspaceCursors(userId: String, workspaceId: String)
}

class InMemorySyncCursorStore : SyncCursorStore {
    private val cursors = mutableMapOf<String, Timestamp>()
    private val initialFlags = mutableMapOf<String, Boolean>()
    private val wallTimes = mutableMapOf<String, Long>()

    private fun cursorKey(userId: String, workspaceId: String, collection: SyncCollectionCursor) =
        "${userId}_${workspaceId}_${collection.key}"

    private fun wallKey(userId: String, workspaceId: String) = "${userId}_${workspaceId}"

    override fun getCursorTimestamp(
        userId: String,
        workspaceId: String,
        collection: SyncCollectionCursor,
    ): Timestamp? = cursors[cursorKey(userId, workspaceId, collection)]

    override fun saveCursorTimestamp(
        userId: String,
        workspaceId: String,
        collection: SyncCollectionCursor,
        timestamp: Timestamp,
    ) {
        val key = cursorKey(userId, workspaceId, collection)
        cursors[key] = DeltaSyncMergeUtils.maxTimestamp(cursors[key], sequenceOf(timestamp)) ?: timestamp
    }

    override fun isInitialLoadComplete(
        userId: String,
        workspaceId: String,
        collection: SyncCollectionCursor,
    ): Boolean = initialFlags[cursorKey(userId, workspaceId, collection)] == true

    override fun setInitialLoadComplete(
        userId: String,
        workspaceId: String,
        collection: SyncCollectionCursor,
        complete: Boolean,
    ) {
        initialFlags[cursorKey(userId, workspaceId, collection)] = complete
    }

    override fun getLastSyncWallTimeMs(userId: String, workspaceId: String): Long? =
        wallTimes[wallKey(userId, workspaceId)]

    override fun saveLastSyncWallTimeMs(userId: String, workspaceId: String, epochMillis: Long) {
        wallTimes[wallKey(userId, workspaceId)] = epochMillis
    }

    override fun clearWorkspaceCursors(userId: String, workspaceId: String) {
        val prefix = "${userId}_${workspaceId}_"
        cursors.keys.removeAll { it.startsWith(prefix) }
        initialFlags.keys.removeAll { it.startsWith(prefix) }
        wallTimes.remove(wallKey(userId, workspaceId))
    }
}

class SharedPrefsSyncCursorStore internal constructor(
    private val prefs: android.content.SharedPreferences,
) : SyncCursorStore {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
    )

    private fun secKey(userId: String, workspaceId: String, collection: SyncCollectionCursor) =
        "cursor_sec_${userId}_${workspaceId}_${collection.key}"

    private fun nanoKey(userId: String, workspaceId: String, collection: SyncCollectionCursor) =
        "cursor_nano_${userId}_${workspaceId}_${collection.key}"

    private fun initKey(userId: String, workspaceId: String, collection: SyncCollectionCursor) =
        "init_done_${userId}_${workspaceId}_${collection.key}"

    private fun wallKey(userId: String, workspaceId: String) =
        "wall_ms_${userId}_${workspaceId}"

    override fun getCursorTimestamp(
        userId: String,
        workspaceId: String,
        collection: SyncCollectionCursor,
    ): Timestamp? {
        if (userId.isBlank() || workspaceId.isBlank()) return null
        val sKey = secKey(userId, workspaceId, collection)
        if (!prefs.contains(sKey)) return null
        val seconds = prefs.getLong(sKey, -1L)
        if (seconds < 0L) return null
        val nanos = prefs.getInt(nanoKey(userId, workspaceId, collection), 0).coerceIn(0, 999_999_999)
        return Timestamp(seconds, nanos)
    }

    override fun saveCursorTimestamp(
        userId: String,
        workspaceId: String,
        collection: SyncCollectionCursor,
        timestamp: Timestamp,
    ) {
        if (userId.isBlank() || workspaceId.isBlank()) return
        val existing = getCursorTimestamp(userId, workspaceId, collection)
        val newest = DeltaSyncMergeUtils.maxTimestamp(existing, sequenceOf(timestamp)) ?: timestamp
        prefs.edit()
            .putLong(secKey(userId, workspaceId, collection), newest.seconds)
            .putInt(nanoKey(userId, workspaceId, collection), newest.nanoseconds)
            .apply()
    }

    override fun isInitialLoadComplete(
        userId: String,
        workspaceId: String,
        collection: SyncCollectionCursor,
    ): Boolean {
        if (userId.isBlank() || workspaceId.isBlank()) return false
        return prefs.getBoolean(initKey(userId, workspaceId, collection), false)
    }

    override fun setInitialLoadComplete(
        userId: String,
        workspaceId: String,
        collection: SyncCollectionCursor,
        complete: Boolean,
    ) {
        if (userId.isBlank() || workspaceId.isBlank()) return
        prefs.edit()
            .putBoolean(initKey(userId, workspaceId, collection), complete)
            .apply()
    }

    override fun getLastSyncWallTimeMs(userId: String, workspaceId: String): Long? {
        if (userId.isBlank() || workspaceId.isBlank()) return null
        val key = wallKey(userId, workspaceId)
        if (!prefs.contains(key)) return null
        return prefs.getLong(key, 0L).takeIf { it > 0L }
    }

    override fun saveLastSyncWallTimeMs(userId: String, workspaceId: String, epochMillis: Long) {
        if (userId.isBlank() || workspaceId.isBlank()) return
        prefs.edit()
            .putLong(wallKey(userId, workspaceId), epochMillis)
            .apply()
    }

    override fun clearWorkspaceCursors(userId: String, workspaceId: String) {
        if (userId.isBlank() || workspaceId.isBlank()) return
        val editor = prefs.edit()
        SyncCollectionCursor.entries.forEach { col ->
            editor.remove(secKey(userId, workspaceId, col))
            editor.remove(nanoKey(userId, workspaceId, col))
            editor.remove(initKey(userId, workspaceId, col))
        }
        editor.remove(wallKey(userId, workspaceId))
        editor.apply()
    }

    companion object {
        private const val PREFS_NAME = "markhor_sync_cursors"
    }
}

object DeltaSyncMergeUtils {

    fun compareTimestamps(a: Timestamp?, b: Timestamp?): Int {
        if (a == null && b == null) return 0
        if (a == null) return -1
        if (b == null) return 1
        val secCmp = a.seconds.compareTo(b.seconds)
        return if (secCmp != 0) secCmp else a.nanoseconds.compareTo(b.nanoseconds)
    }

    fun maxTimestamp(current: Timestamp?, candidates: Sequence<Timestamp?>): Timestamp? {
        var best = current
        candidates.forEach { ts ->
            if (ts != null && (best == null || compareTimestamps(ts, best) > 0)) {
                best = ts
            }
        }
        return best
    }

    fun mergeItemsById(
        existing: List<InventoryItem>,
        incoming: List<InventoryItem>,
        preservePendingWrites: Boolean = true,
    ): List<InventoryItem> {
        if (incoming.isEmpty()) return existing
        val map = LinkedHashMap<String, InventoryItem>(existing.size + incoming.size)
        existing.forEach { item ->
            if (item.id.isNotBlank()) map[item.id] = item
        }
        incoming.forEach { item ->
            if (item.id.isNotBlank()) {
                val cur = map[item.id]
                if (!preservePendingWrites || cur == null || !cur.hasPendingWrites || item.hasPendingWrites) {
                    map[item.id] = item
                }
            }
        }
        return map.values.sortedWith(
            naturalSkuComparator(
                skuSelector = { it.sku },
                nameSelector = { it.name },
            ),
        )
    }

    fun mergeBatchesById(
        existing: List<StockBatch>,
        incoming: List<StockBatch>,
        preservePendingWrites: Boolean = true,
    ): List<StockBatch> {
        if (incoming.isEmpty()) return existing
        val map = LinkedHashMap<String, StockBatch>(existing.size + incoming.size)
        existing.forEach { batch ->
            if (batch.id.isNotBlank()) map[batch.id] = batch
        }
        incoming.forEach { batch ->
            if (batch.id.isNotBlank()) {
                val cur = map[batch.id]
                if (!preservePendingWrites || cur == null || !cur.hasPendingWrites || batch.hasPendingWrites) {
                    map[batch.id] = batch
                }
            }
        }
        return AuditAndMergeUtils.sortBatchesFefo(map.values.toList())
    }

    fun mergeWarehousesById(
        existing: List<Warehouse>,
        incoming: List<Warehouse>,
        preservePendingWrites: Boolean = true,
    ): List<Warehouse> {
        if (incoming.isEmpty()) return existing
        val map = LinkedHashMap<String, Warehouse>(existing.size + incoming.size)
        existing.forEach { wh ->
            if (wh.id.isNotBlank()) map[wh.id] = wh
        }
        incoming.forEach { wh ->
            if (wh.id.isNotBlank()) {
                val cur = map[wh.id]
                if (!preservePendingWrites || cur == null || !cur.hasPendingWrites || wh.hasPendingWrites) {
                    map[wh.id] = wh
                }
            }
        }
        return map.values.sortedWith(
            compareByDescending<Warehouse> { it.isDefault }
                .thenBy { it.name.lowercase() },
        )
    }

    fun mergeHistoryById(
        existing: List<CountHistory>,
        incoming: List<CountHistory>,
        preservePendingWrites: Boolean = true,
    ): List<CountHistory> {
        if (incoming.isEmpty()) return existing
        val map = LinkedHashMap<String, CountHistory>(existing.size + incoming.size)
        existing.forEach { rec ->
            if (rec.id.isNotBlank()) map[rec.id] = rec
        }
        incoming.forEach { rec ->
            if (rec.id.isNotBlank()) {
                val cur = map[rec.id]
                if (!preservePendingWrites || cur == null || !cur.hasPendingWrites || rec.hasPendingWrites) {
                    map[rec.id] = rec
                }
            }
        }
        return map.values.sortedWith { a, b ->
            compareTimestamps(b.countedAt, a.countedAt)
        }
    }

    fun mergeActivityById(
        existing: List<StockActivity>,
        incoming: List<StockActivity>,
        preservePendingWrites: Boolean = true,
    ): List<StockActivity> {
        if (incoming.isEmpty()) return existing
        val map = LinkedHashMap<String, StockActivity>(existing.size + incoming.size)
        existing.forEach { act ->
            if (act.id.isNotBlank()) map[act.id] = act
        }
        incoming.forEach { act ->
            if (act.id.isNotBlank()) {
                val cur = map[act.id]
                if (!preservePendingWrites || cur == null || !cur.hasPendingWrites || act.hasPendingWrites) {
                    map[act.id] = act
                }
            }
        }
        return map.values.sortedWith { a, b ->
            compareTimestamps(b.createdAt, a.createdAt)
        }
    }

    fun mergeSessionsById(
        existing: List<CountSession>,
        incoming: List<CountSession>,
        preservePendingWrites: Boolean = true,
    ): List<CountSession> {
        if (incoming.isEmpty()) return existing
        val map = LinkedHashMap<String, CountSession>(existing.size + incoming.size)
        existing.forEach { s ->
            if (s.id.isNotBlank()) map[s.id] = s
        }
        incoming.forEach { s ->
            if (s.id.isNotBlank()) {
                val cur = map[s.id]
                if (!preservePendingWrites || cur == null || !cur.hasPendingWrites || s.hasPendingWrites) {
                    map[s.id] = s
                }
            }
        }
        return map.values.sortedWith { a, b ->
            compareTimestamps(b.startedAt, a.startedAt)
        }
    }
}
