package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.model.AbcPriorityClass
import com.example.data.model.ActivityAction
import com.example.data.model.BatchCountBreakdown
import com.example.data.model.BatchExpiryStatus
import com.example.data.model.CountHistory
import com.example.data.model.CountSession
import com.example.data.model.CountSessionStatus
import com.example.data.model.InventoryItem
import com.example.data.model.LocationCountBreakdown
import com.example.data.model.MessageTagPriority
import com.example.data.model.SharedScanItemRef
import com.example.data.model.SharedScanPage
import com.example.data.model.StockActivity
import com.example.data.model.StockBatch
import com.example.data.model.SyncSnapshot
import com.example.data.model.TaggedItemRef
import com.example.data.model.TeamMessage
import com.example.data.model.UserProfile
import com.example.data.model.VarianceReasonCode
import com.example.data.model.Warehouse
import com.example.data.model.WarehouseCountBreakdown
import com.example.data.model.Workspace
import com.example.data.model.WorkspaceInvite
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.util.AuditAndMergeUtils.exceedsTolerancePct
import com.example.util.AuditAndMergeUtils.mergeLocationCountsConcurrent
import com.example.util.AuditAndMergeUtils.sortBatchesFefo
import com.example.util.QuantityAndSortUtils.isZeroQty
import com.example.util.QuantityAndSortUtils.naturalSkuComparator
import com.example.util.QuantityAndSortUtils.roundQty3
import com.example.util.CompressedScanPage
import com.example.util.SharedScanUtils
import com.example.util.WarehouseMatchUtils
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.Transaction
import com.google.firebase.firestore.WriteBatch
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom
import java.util.Date
import java.util.concurrent.TimeUnit

data class PagedFirestoreResult<T>(
    val items: List<T>,
    val lastSnapshot: DocumentSnapshot?,
    val hasMore: Boolean,
    val isFromCache: Boolean,
    val hasPendingWrites: Boolean,
    val maxTimestamp: Timestamp? = null,
    val secondaryLastSnapshot: DocumentSnapshot? = null,
    val hasMoreSecondary: Boolean = false,
    val hasMorePrimary: Boolean = hasMore,
)

data class DeltaSyncResult<T>(
    val changedItems: List<T>,
    val maxTimestamp: Timestamp?,
    val queriedServer: Boolean = true,
)

class InventoryRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        configurePersistentFirestore(context.applicationContext),
        Firebase.auth,
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun currentActorName(): String {
        val user = auth.currentUser
        val raw = user?.displayName?.takeIf { it.isNotBlank() }
            ?: user?.email?.substringBefore("@")?.takeIf { it.isNotBlank() }
            ?: "Teammate"
        return raw.take(60)
    }

    private fun unwrapAndLogError(error: Throwable, op: OperationType, path: String, expectedUid: String? = null) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: error
        if (expectedUid == null || auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(exceptionToLog, op, path)
        }
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    unwrapAndLogError(error, OperationType.GET, path, userId)
                    throw error
                }
        )
    }

    fun observeWorkspaces(userId: String): Flow<List<Workspace>> = flow {
        val path = "workspaces"
        emitAll(
            db.collection("workspaces")
                .whereArrayContains("memberUids", userId)
                .snapshots(MetadataChanges.INCLUDE)
                .map { snapshot ->
                    snapshot.documents.mapNotNull { doc ->
                        doc.toObject(
                            Workspace::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                        )?.copy(hasPendingWrites = doc.metadata.hasPendingWrites())
                    }.sortedBy { it.name.lowercase() }
                }
                .catch { error ->
                    unwrapAndLogError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeWorkspaceWarehouses(workspaceId: String): Flow<SyncSnapshot<List<Warehouse>>> = flow {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/warehouses"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection("warehouses")
                .snapshots(MetadataChanges.INCLUDE)
                .map { snapshot ->
                    val warehouses = snapshot.documents.mapNotNull { doc ->
                        doc.toObject(
                            Warehouse::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                        )?.copy(hasPendingWrites = doc.metadata.hasPendingWrites())
                    }.sortedWith(
                        compareByDescending<Warehouse> { it.isDefault }
                            .thenBy { it.name.lowercase() }
                    )
                    SyncSnapshot(
                        data = warehouses,
                        isFromCache = snapshot.metadata.isFromCache,
                        hasPendingWrites = snapshot.metadata.hasPendingWrites(),
                    )
                }
                .catch { error ->
                    unwrapAndLogError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeWorkspaceItems(workspaceId: String): Flow<SyncSnapshot<List<InventoryItem>>> = flow {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/items"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection("items")
                .snapshots(MetadataChanges.INCLUDE)
                .map { snapshot ->
                    val items = snapshot.documents.mapNotNull { doc ->
                        documentToInventoryItem(doc)
                    }.sortedWith(
                        naturalSkuComparator(
                            skuSelector = { it.sku },
                            nameSelector = { it.name },
                        )
                    )
                    SyncSnapshot(
                        data = items,
                        isFromCache = snapshot.metadata.isFromCache,
                        hasPendingWrites = snapshot.metadata.hasPendingWrites(),
                    )
                }
                .catch { error ->
                    unwrapAndLogError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeWorkspaceBatches(workspaceId: String): Flow<SyncSnapshot<List<StockBatch>>> = flow {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/batches"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection("batches")
                .snapshots(MetadataChanges.INCLUDE)
                .map { snapshot ->
                    val batches = sortBatchesFefo(
                        snapshot.documents.mapNotNull { doc ->
                            documentToStockBatch(doc)
                        },
                    )
                    SyncSnapshot(
                        data = batches,
                        isFromCache = snapshot.metadata.isFromCache,
                        hasPendingWrites = snapshot.metadata.hasPendingWrites(),
                    )
                }
                .catch { error ->
                    unwrapAndLogError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeWorkspaceActivity(workspaceId: String): Flow<SyncSnapshot<List<StockActivity>>> = flow {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/activity"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection("activity")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(60)
                .snapshots(MetadataChanges.INCLUDE)
                .map { snapshot ->
                    val activities = snapshot.documents.mapNotNull { doc ->
                        doc.toObject(
                            StockActivity::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                        )?.copy(hasPendingWrites = doc.metadata.hasPendingWrites())
                    }
                    SyncSnapshot(
                        data = activities,
                        isFromCache = snapshot.metadata.isFromCache,
                        hasPendingWrites = snapshot.metadata.hasPendingWrites(),
                    )
                }
                .catch { error ->
                    unwrapAndLogError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeWorkspaceCountHistory(workspaceId: String): Flow<SyncSnapshot<List<CountHistory>>> = flow {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/countHistory"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection("countHistory")
                .orderBy("countedAt", Query.Direction.DESCENDING)
                .limit(80)
                .snapshots(MetadataChanges.INCLUDE)
                .map { snapshot ->
                    val history = snapshot.documents.mapNotNull { doc ->
                        documentToCountHistory(doc)
                    }
                    SyncSnapshot(
                        data = history,
                        isFromCache = snapshot.metadata.isFromCache,
                        hasPendingWrites = snapshot.metadata.hasPendingWrites(),
                    )
                }
                .catch { error ->
                    unwrapAndLogError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun fetchWorkspaceCountHistoryOnce(workspaceId: String): List<CountHistory> {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/countHistory"
        return try {
            fetchAllWorkspaceCountHistoryServer(workspaceId).items
        } catch (error: Throwable) {
            unwrapAndLogError(error, OperationType.LIST, path, uid)
            runCatching {
                db.collection("workspaces").document(workspaceId).collection("countHistory")
                    .orderBy("countedAt", Query.Direction.DESCENDING)
                    .get(Source.CACHE)
                    .await()
                    .documents
                    .mapNotNull { doc -> documentToCountHistory(doc) }
            }.getOrDefault(emptyList())
        }
    }

    fun observeWorkspaceMessages(workspaceId: String): Flow<SyncSnapshot<List<TeamMessage>>> = flow {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/messages"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection("messages")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(DEFAULT_PAGE_SIZE)
                .snapshots(MetadataChanges.INCLUDE)
                .map { snapshot ->
                    val messages = snapshot.documents.mapNotNull { doc ->
                        documentToTeamMessage(doc)
                    }.reversed()
                    SyncSnapshot(
                        data = messages,
                        isFromCache = snapshot.metadata.isFromCache,
                        hasPendingWrites = snapshot.metadata.hasPendingWrites(),
                    )
                }
                .catch { error ->
                    unwrapAndLogError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeWorkspaceCountSessions(workspaceId: String): Flow<SyncSnapshot<List<CountSession>>> = flow {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/countSessions"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection("countSessions")
                .orderBy("startedAt", Query.Direction.DESCENDING)
                .limit(30)
                .snapshots(MetadataChanges.INCLUDE)
                .map { snapshot ->
                    val sessions = snapshot.documents.mapNotNull { doc ->
                        documentToCountSession(doc)
                    }
                    SyncSnapshot(
                        data = sessions,
                        isFromCache = snapshot.metadata.isFromCache,
                        hasPendingWrites = snapshot.metadata.hasPendingWrites(),
                    )
                }
                .catch { error ->
                    unwrapAndLogError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    // --- Cache-First Reads (0 Firestore network reads) ---

    suspend fun fetchWorkspaceItemsFromCache(workspaceId: String): PagedFirestoreResult<InventoryItem> {
        requireUserId()
        return try {
            val snap = db.collection("workspaces").document(workspaceId).collection("items")
                .orderBy(FieldPath.documentId())
                .get(Source.CACHE)
                .await()
            val docs = snap.documents
            val items = docs.mapNotNull { documentToInventoryItem(it) }
                .distinctBy { it.id }
                .sortedWith(naturalSkuComparator(skuSelector = { it.sku }, nameSelector = { it.name }))
            PagedFirestoreResult(
                items = items,
                lastSnapshot = docs.lastOrNull(),
                hasMore = false,
                isFromCache = true,
                hasPendingWrites = snap.metadata.hasPendingWrites(),
                maxTimestamp = maxTimestampOf(items.asSequence().map { it.updatedAt }),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "fetchWorkspaceItemsFromCache failed for $workspaceId", e)
            PagedFirestoreResult(emptyList(), null, hasMore = false, isFromCache = true, hasPendingWrites = false)
        }
    }

    suspend fun fetchWorkspaceBatchesFromCache(workspaceId: String): PagedFirestoreResult<StockBatch> {
        requireUserId()
        return try {
            val snap = db.collection("workspaces").document(workspaceId).collection("batches")
                .orderBy(FieldPath.documentId())
                .get(Source.CACHE)
                .await()
            val docs = snap.documents
            val batches = sortBatchesFefo(
                docs.mapNotNull { documentToStockBatch(it) }.distinctBy { it.id },
            )
            PagedFirestoreResult(
                items = batches,
                lastSnapshot = docs.lastOrNull(),
                hasMore = false,
                isFromCache = true,
                hasPendingWrites = snap.metadata.hasPendingWrites(),
                maxTimestamp = maxTimestampOf(batches.asSequence().map { it.updatedAt }),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "fetchWorkspaceBatchesFromCache failed for $workspaceId", e)
            PagedFirestoreResult(emptyList(), null, hasMore = false, isFromCache = true, hasPendingWrites = false)
        }
    }

    suspend fun fetchWorkspaceWarehousesFromCache(workspaceId: String): PagedFirestoreResult<Warehouse> {
        requireUserId()
        return try {
            val snap = db.collection("workspaces").document(workspaceId).collection("warehouses")
                .get(Source.CACHE)
                .await()
            val warehouses = snap.documents.mapNotNull { documentToWarehouse(it) }
                .distinctBy { it.id }
                .sortedWith(compareByDescending<Warehouse> { it.isDefault }.thenBy { it.name.lowercase() })
            PagedFirestoreResult(
                items = warehouses,
                lastSnapshot = snap.documents.lastOrNull(),
                hasMore = false,
                isFromCache = true,
                hasPendingWrites = snap.metadata.hasPendingWrites(),
                maxTimestamp = maxTimestampOf(warehouses.asSequence().map { it.updatedAt }),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "fetchWorkspaceWarehousesFromCache failed for $workspaceId", e)
            PagedFirestoreResult(emptyList(), null, hasMore = false, isFromCache = true, hasPendingWrites = false)
        }
    }

    suspend fun fetchWorkspaceCountHistoryFromCache(workspaceId: String): PagedFirestoreResult<CountHistory> {
        requireUserId()
        return try {
            val snap = db.collection("workspaces").document(workspaceId).collection("countHistory")
                .orderBy("countedAt", Query.Direction.DESCENDING)
                .get(Source.CACHE)
                .await()
            val docs = snap.documents
            val records = docs.mapNotNull { documentToCountHistory(it) }.distinctBy { it.id }
            PagedFirestoreResult(
                items = records,
                lastSnapshot = docs.lastOrNull(),
                hasMore = false,
                isFromCache = true,
                hasPendingWrites = snap.metadata.hasPendingWrites(),
                maxTimestamp = maxTimestampOf(records.asSequence().map { it.countedAt }),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "fetchWorkspaceCountHistoryFromCache failed for $workspaceId", e)
            PagedFirestoreResult(emptyList(), null, hasMore = false, isFromCache = true, hasPendingWrites = false)
        }
    }

    suspend fun fetchWorkspaceActivityFromCache(workspaceId: String): PagedFirestoreResult<StockActivity> {
        requireUserId()
        return try {
            val snap = db.collection("workspaces").document(workspaceId).collection("activity")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .get(Source.CACHE)
                .await()
            val docs = snap.documents
            val activities = docs.mapNotNull { documentToStockActivity(it) }.distinctBy { it.id }
            PagedFirestoreResult(
                items = activities,
                lastSnapshot = docs.lastOrNull(),
                hasMore = false,
                isFromCache = true,
                hasPendingWrites = snap.metadata.hasPendingWrites(),
                maxTimestamp = maxTimestampOf(activities.asSequence().map { it.createdAt }),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "fetchWorkspaceActivityFromCache failed for $workspaceId", e)
            PagedFirestoreResult(emptyList(), null, hasMore = false, isFromCache = true, hasPendingWrites = false)
        }
    }

    suspend fun fetchWorkspaceCountSessionsFromCache(workspaceId: String): PagedFirestoreResult<CountSession> {
        requireUserId()
        return try {
            val snap = db.collection("workspaces").document(workspaceId).collection("countSessions")
                .orderBy("startedAt", Query.Direction.DESCENDING)
                .get(Source.CACHE)
                .await()
            val sessions = snap.documents.mapNotNull { documentToCountSession(it) }.distinctBy { it.id }
            PagedFirestoreResult(
                items = sessions,
                lastSnapshot = snap.documents.lastOrNull(),
                hasMore = false,
                isFromCache = true,
                hasPendingWrites = snap.metadata.hasPendingWrites(),
                maxTimestamp = maxTimestampOf(sessions.asSequence().map { it.updatedAt ?: it.startedAt }),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "fetchWorkspaceCountSessionsFromCache failed for $workspaceId", e)
            PagedFirestoreResult(emptyList(), null, hasMore = false, isFromCache = true, hasPendingWrites = false)
        }
    }

    // --- Paginated Server Reads (limit 20 + startAfter) ---

    suspend fun fetchWorkspaceItemsPage(
        workspaceId: String,
        pageSize: Long = DEFAULT_PAGE_SIZE,
        startAfterSnapshot: DocumentSnapshot? = null,
        startAfterId: String? = null,
        source: Source = Source.SERVER,
    ): PagedFirestoreResult<InventoryItem> {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/items"
        return try {
            var query: Query = db.collection("workspaces").document(workspaceId).collection("items")
                .orderBy(FieldPath.documentId())
                .limit(pageSize)
            if (startAfterSnapshot != null) {
                query = query.startAfter(startAfterSnapshot)
            } else if (!startAfterId.isNullOrBlank()) {
                query = query.startAfter(startAfterId)
            }
            val snap = query.get(source).await()
            val docs = snap.documents
            val items = docs.mapNotNull { documentToInventoryItem(it) }
            PagedFirestoreResult(
                items = items,
                lastSnapshot = docs.lastOrNull(),
                hasMore = docs.size.toLong() >= pageSize,
                isFromCache = snap.metadata.isFromCache,
                hasPendingWrites = snap.metadata.hasPendingWrites(),
                maxTimestamp = maxTimestampOf(items.asSequence().map { it.updatedAt }),
            )
        } catch (error: Throwable) {
            unwrapAndLogError(error, OperationType.LIST, path, uid)
            throw error
        }
    }

    suspend fun fetchItemById(
        workspaceId: String,
        itemId: String,
    ): InventoryItem? {
        val uid = requireUserId()
        val cleanWsId = workspaceId.trim()
        val cleanItemId = itemId.trim()
        if (cleanWsId.isBlank() || cleanItemId.isBlank()) return null
        val path = "workspaces/$cleanWsId/items/$cleanItemId"
        return try {
            val docRef = db.collection("workspaces").document(cleanWsId)
                .collection("items").document(cleanItemId)
            val cachedSnap = runCatching { docRef.get(Source.CACHE).await() }.getOrNull()
            if (cachedSnap != null && cachedSnap.exists()) {
                return documentToInventoryItem(cachedSnap)
            }
            val serverSnap = docRef.get(Source.SERVER).await()
            if (serverSnap.exists()) documentToInventoryItem(serverSnap) else null
        } catch (error: Throwable) {
            unwrapAndLogError(error, OperationType.GET, path, uid)
            throw error
        }
    }

    suspend fun fetchAllWorkspaceItemsServer(
        workspaceId: String,
        pageSize: Long = 250L,
    ): PagedFirestoreResult<InventoryItem> {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/items"
        return try {
            val itemsRef = db.collection("workspaces").document(workspaceId).collection("items")
            val allDocs = mutableListOf<DocumentSnapshot>()
            var lastDoc: DocumentSnapshot? = null
            do {
                var query: Query = itemsRef
                    .orderBy(FieldPath.documentId())
                    .limit(pageSize)
                if (lastDoc != null) {
                    query = query.startAfter(lastDoc)
                }
                val snap = query.get(Source.SERVER).await()
                val docs = snap.documents
                allDocs.addAll(docs)
                lastDoc = docs.lastOrNull()
            } while (docs.size.toLong() >= pageSize && lastDoc != null)

            val items = allDocs.mapNotNull { documentToInventoryItem(it) }
                .distinctBy { it.id }
                .sortedWith(naturalSkuComparator(skuSelector = { it.sku }, nameSelector = { it.name }))
            PagedFirestoreResult(
                items = items,
                lastSnapshot = lastDoc,
                hasMore = false,
                isFromCache = false,
                hasPendingWrites = allDocs.any { it.metadata.hasPendingWrites() },
                maxTimestamp = maxTimestampOf(items.asSequence().map { it.updatedAt }),
            )
        } catch (error: Throwable) {
            unwrapAndLogError(error, OperationType.LIST, path, uid)
            throw error
        }
    }

    suspend fun fetchAllWorkspaceBatchesServer(
        workspaceId: String,
        pageSize: Long = 250L,
    ): PagedFirestoreResult<StockBatch> {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/batches"
        return try {
            val batchesRef = db.collection("workspaces").document(workspaceId).collection("batches")
            val allDocs = mutableListOf<DocumentSnapshot>()
            var lastDoc: DocumentSnapshot? = null
            do {
                var query: Query = batchesRef
                    .orderBy(FieldPath.documentId())
                    .limit(pageSize)
                if (lastDoc != null) {
                    query = query.startAfter(lastDoc)
                }
                val snap = query.get(Source.SERVER).await()
                val docs = snap.documents
                allDocs.addAll(docs)
                lastDoc = docs.lastOrNull()
            } while (docs.size.toLong() >= pageSize && lastDoc != null)

            val batches = sortBatchesFefo(
                allDocs.mapNotNull { documentToStockBatch(it) }.distinctBy { it.id },
            )
            PagedFirestoreResult(
                items = batches,
                lastSnapshot = lastDoc,
                hasMore = false,
                isFromCache = false,
                hasPendingWrites = allDocs.any { it.metadata.hasPendingWrites() },
                maxTimestamp = maxTimestampOf(batches.asSequence().map { it.updatedAt }),
            )
        } catch (error: Throwable) {
            unwrapAndLogError(error, OperationType.LIST, path, uid)
            throw error
        }
    }

    suspend fun fetchAllWorkspaceCountHistoryServer(
        workspaceId: String,
        pageSize: Long = 250L,
    ): PagedFirestoreResult<CountHistory> {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/countHistory"
        return try {
            val historyRef = db.collection("workspaces").document(workspaceId).collection("countHistory")
            val allDocs = mutableListOf<DocumentSnapshot>()
            var lastDoc: DocumentSnapshot? = null
            do {
                var query: Query = historyRef
                    .orderBy("countedAt", Query.Direction.DESCENDING)
                    .limit(pageSize)
                if (lastDoc != null) {
                    query = query.startAfter(lastDoc)
                }
                val snap = query.get(Source.SERVER).await()
                val docs = snap.documents
                allDocs.addAll(docs)
                lastDoc = docs.lastOrNull()
            } while (docs.size.toLong() >= pageSize && lastDoc != null)

            val records = allDocs.mapNotNull { documentToCountHistory(it) }.distinctBy { it.id }
            PagedFirestoreResult(
                items = records,
                lastSnapshot = lastDoc,
                hasMore = false,
                isFromCache = false,
                hasPendingWrites = allDocs.any { it.metadata.hasPendingWrites() },
                maxTimestamp = maxTimestampOf(records.asSequence().map { it.countedAt }),
            )
        } catch (error: Throwable) {
            unwrapAndLogError(error, OperationType.LIST, path, uid)
            throw error
        }
    }

    /**
     * Targeted 20-item paginated query for a specific warehouse so separate depots load
     * immediately without forcing a full scan of earlier Main Warehouse pages.
     * Supports paginating legacy warehouseName-only docs across pages 2+ once warehouseId docs finish.
     */
    suspend fun fetchWorkspaceItemsByWarehousePage(
        workspaceId: String,
        warehouseId: String,
        warehouseName: String = "",
        pageSize: Long = DEFAULT_PAGE_SIZE,
        startAfterSnapshot: DocumentSnapshot? = null,
        startAfterNameSnapshot: DocumentSnapshot? = null,
        warehouseIdDone: Boolean = false,
        source: Source = Source.SERVER,
    ): PagedFirestoreResult<InventoryItem> {
        val uid = requireUserId()
        val cleanWhId = warehouseId.trim()
        val cleanWhName = warehouseName.trim()
        if (cleanWhId.isBlank() && cleanWhName.isBlank()) {
            return PagedFirestoreResult(emptyList(), null, hasMore = false, isFromCache = false, hasPendingWrites = false)
        }
        val path = "workspaces/$workspaceId/items"
        return try {
            val itemsRef = db.collection("workspaces").document(workspaceId).collection("items")
            var hasPending = false
            var fromCache = false
            var docs: List<DocumentSnapshot> = emptyList()

            if (cleanWhId.isNotBlank() && !warehouseIdDone) {
                var queryById: Query = itemsRef
                    .whereEqualTo("warehouseId", cleanWhId)
                    .limit(pageSize)
                if (startAfterSnapshot != null) {
                    queryById = queryById.startAfter(startAfterSnapshot)
                }
                val snapById = queryById.get(source).await()
                docs = snapById.documents
                hasPending = snapById.metadata.hasPendingWrites()
                fromCache = snapById.metadata.isFromCache
            }

            val itemsById = docs.mapNotNull { documentToInventoryItem(it) }
            val mergedMap = LinkedHashMap<String, InventoryItem>()
            itemsById.forEach { if (it.id.isNotBlank()) mergedMap[it.id] = it }

            val hasMorePrimary = cleanWhId.isNotBlank() && !warehouseIdDone && docs.size.toLong() >= pageSize
            var nextNameSnapshot: DocumentSnapshot? = startAfterNameSnapshot
            var hasMoreSecondary = false

            // Once warehouseId query has < pageSize results (or is done), paginate legacy warehouseName-only docs across all pages
            if (!hasMorePrimary && cleanWhName.isNotBlank()) {
                var queryByName: Query = itemsRef
                    .whereEqualTo("warehouseName", cleanWhName)
                    .limit(pageSize)
                if (startAfterNameSnapshot != null) {
                    queryByName = queryByName.startAfter(startAfterNameSnapshot)
                }
                val snapByName = runCatching { queryByName.get(source).await() }.getOrNull()
                if (snapByName != null) {
                    val nameDocs = snapByName.documents
                    hasPending = hasPending || snapByName.metadata.hasPendingWrites()
                    nextNameSnapshot = nameDocs.lastOrNull() ?: startAfterNameSnapshot
                    hasMoreSecondary = nameDocs.size.toLong() >= pageSize
                    nameDocs.mapNotNull { documentToInventoryItem(it) }
                        .forEach { item ->
                            if (item.id.isNotBlank()) {
                                mergedMap.putIfAbsent(item.id, item)
                            }
                        }
                }
            }

            val merged = mergedMap.values.toList()
            PagedFirestoreResult(
                items = merged,
                lastSnapshot = docs.lastOrNull() ?: startAfterSnapshot,
                hasMore = hasMorePrimary || hasMoreSecondary,
                isFromCache = fromCache,
                hasPendingWrites = hasPending,
                maxTimestamp = maxTimestampOf(merged.asSequence().map { it.updatedAt }),
                secondaryLastSnapshot = nextNameSnapshot,
                hasMoreSecondary = hasMoreSecondary,
                hasMorePrimary = hasMorePrimary,
            )
        } catch (error: Throwable) {
            unwrapAndLogError(error, OperationType.LIST, path, uid)
            throw error
        }
    }

    suspend fun fetchWorkspaceBatchesPage(
        workspaceId: String,
        pageSize: Long = DEFAULT_PAGE_SIZE,
        startAfterSnapshot: DocumentSnapshot? = null,
        startAfterId: String? = null,
        source: Source = Source.SERVER,
    ): PagedFirestoreResult<StockBatch> {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/batches"
        return try {
            var query: Query = db.collection("workspaces").document(workspaceId).collection("batches")
                .orderBy(FieldPath.documentId())
                .limit(pageSize)
            if (startAfterSnapshot != null) {
                query = query.startAfter(startAfterSnapshot)
            } else if (!startAfterId.isNullOrBlank()) {
                query = query.startAfter(startAfterId)
            }
            val snap = query.get(source).await()
            val docs = snap.documents
            val batches = docs.mapNotNull { documentToStockBatch(it) }
            PagedFirestoreResult(
                items = batches,
                lastSnapshot = docs.lastOrNull(),
                hasMore = docs.size.toLong() >= pageSize,
                isFromCache = snap.metadata.isFromCache,
                hasPendingWrites = snap.metadata.hasPendingWrites(),
                maxTimestamp = maxTimestampOf(batches.asSequence().map { it.updatedAt }),
            )
        } catch (error: Throwable) {
            unwrapAndLogError(error, OperationType.LIST, path, uid)
            throw error
        }
    }

    suspend fun fetchWorkspaceWarehousesServer(
        workspaceId: String,
        pageSize: Long = 100L,
    ): PagedFirestoreResult<Warehouse> {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/warehouses"
        return try {
            val snap = db.collection("workspaces").document(workspaceId).collection("warehouses")
                .limit(pageSize)
                .get(Source.SERVER)
                .await()
            val docs = snap.documents
            val warehouses = docs.mapNotNull { documentToWarehouse(it) }
                .sortedWith(compareByDescending<Warehouse> { it.isDefault }.thenBy { it.name.lowercase() })
            PagedFirestoreResult(
                items = warehouses,
                lastSnapshot = docs.lastOrNull(),
                hasMore = docs.size.toLong() >= pageSize,
                isFromCache = snap.metadata.isFromCache,
                hasPendingWrites = snap.metadata.hasPendingWrites(),
                maxTimestamp = maxTimestampOf(warehouses.asSequence().map { it.updatedAt }),
            )
        } catch (error: Throwable) {
            unwrapAndLogError(error, OperationType.LIST, path, uid)
            throw error
        }
    }

    suspend fun fetchWorkspaceCountHistoryPage(
        workspaceId: String,
        pageSize: Long = DEFAULT_PAGE_SIZE,
        startAfterSnapshot: DocumentSnapshot? = null,
        source: Source = Source.SERVER,
    ): PagedFirestoreResult<CountHistory> {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/countHistory"
        return try {
            var query: Query = db.collection("workspaces").document(workspaceId).collection("countHistory")
                .orderBy("countedAt", Query.Direction.DESCENDING)
                .limit(pageSize)
            if (startAfterSnapshot != null) {
                query = query.startAfter(startAfterSnapshot)
            }
            val snap = query.get(source).await()
            val docs = snap.documents
            val records = docs.mapNotNull { documentToCountHistory(it) }
            PagedFirestoreResult(
                items = records,
                lastSnapshot = docs.lastOrNull(),
                hasMore = docs.size.toLong() >= pageSize,
                isFromCache = snap.metadata.isFromCache,
                hasPendingWrites = snap.metadata.hasPendingWrites(),
                maxTimestamp = maxTimestampOf(records.asSequence().map { it.countedAt }),
            )
        } catch (error: Throwable) {
            unwrapAndLogError(error, OperationType.LIST, path, uid)
            throw error
        }
    }

    suspend fun fetchWorkspaceActivityPage(
        workspaceId: String,
        pageSize: Long = DEFAULT_PAGE_SIZE,
        startAfterSnapshot: DocumentSnapshot? = null,
        source: Source = Source.SERVER,
    ): PagedFirestoreResult<StockActivity> {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/activity"
        return try {
            var query: Query = db.collection("workspaces").document(workspaceId).collection("activity")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(pageSize)
            if (startAfterSnapshot != null) {
                query = query.startAfter(startAfterSnapshot)
            }
            val snap = query.get(source).await()
            val docs = snap.documents
            val activities = docs.mapNotNull { documentToStockActivity(it) }
            PagedFirestoreResult(
                items = activities,
                lastSnapshot = docs.lastOrNull(),
                hasMore = docs.size.toLong() >= pageSize,
                isFromCache = snap.metadata.isFromCache,
                hasPendingWrites = snap.metadata.hasPendingWrites(),
                maxTimestamp = maxTimestampOf(activities.asSequence().map { it.createdAt }),
            )
        } catch (error: Throwable) {
            unwrapAndLogError(error, OperationType.LIST, path, uid)
            throw error
        }
    }

    suspend fun fetchWorkspaceCountSessionsServer(
        workspaceId: String,
        pageSize: Long = DEFAULT_PAGE_SIZE,
    ): PagedFirestoreResult<CountSession> {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/countSessions"
        return try {
            val snap = db.collection("workspaces").document(workspaceId).collection("countSessions")
                .orderBy("startedAt", Query.Direction.DESCENDING)
                .limit(pageSize)
                .get(Source.SERVER)
                .await()
            val docs = snap.documents
            val sessions = docs.mapNotNull { documentToCountSession(it) }
            PagedFirestoreResult(
                items = sessions,
                lastSnapshot = docs.lastOrNull(),
                hasMore = docs.size.toLong() >= pageSize,
                isFromCache = snap.metadata.isFromCache,
                hasPendingWrites = snap.metadata.hasPendingWrites(),
                maxTimestamp = maxTimestampOf(sessions.asSequence().map { it.updatedAt ?: it.startedAt }),
            )
        } catch (error: Throwable) {
            unwrapAndLogError(error, OperationType.LIST, path, uid)
            throw error
        }
    }

    // --- Delta Sync Queries (whereGreaterThan lastSyncTime) ---

    suspend fun fetchWorkspaceItemsDelta(
        workspaceId: String,
        since: Timestamp,
    ): DeltaSyncResult<InventoryItem> {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/items"
        return try {
            val itemsRef = db.collection("workspaces").document(workspaceId).collection("items")
            val byUpdatedAt = itemsRef
                .whereGreaterThan("updatedAt", since)
                .orderBy("updatedAt", Query.Direction.ASCENDING)
                .get(Source.SERVER)
                .await()
                .documents
                .mapNotNull { documentToInventoryItem(it) }

            val mergedById = LinkedHashMap<String, InventoryItem>()
            byUpdatedAt.forEach { if (it.id.isNotBlank()) mergedById[it.id] = it }

            val byLastUpdated = runCatching {
                itemsRef
                    .whereGreaterThan("lastUpdated", since)
                    .orderBy("lastUpdated", Query.Direction.ASCENDING)
                    .get(Source.SERVER)
                    .await()
                    .documents
                    .mapNotNull { documentToInventoryItem(it) }
            }.getOrDefault(emptyList())
            byLastUpdated.forEach { if (it.id.isNotBlank()) mergedById.putIfAbsent(it.id, it) }

            val changed = mergedById.values.toList()
            DeltaSyncResult(
                changedItems = changed,
                maxTimestamp = maxTimestampOf(changed.asSequence().map { it.updatedAt }, since),
            )
        } catch (error: Throwable) {
            unwrapAndLogError(error, OperationType.LIST, path, uid)
            throw error
        }
    }

    suspend fun fetchWorkspaceBatchesDelta(
        workspaceId: String,
        since: Timestamp,
    ): DeltaSyncResult<StockBatch> {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/batches"
        return try {
            val batchesRef = db.collection("workspaces").document(workspaceId).collection("batches")
            val byUpdatedAt = batchesRef
                .whereGreaterThan("updatedAt", since)
                .orderBy("updatedAt", Query.Direction.ASCENDING)
                .get(Source.SERVER)
                .await()
                .documents
                .mapNotNull { documentToStockBatch(it) }

            val mergedById = LinkedHashMap<String, StockBatch>()
            byUpdatedAt.forEach { if (it.id.isNotBlank()) mergedById[it.id] = it }

            val byLastUpdated = runCatching {
                batchesRef
                    .whereGreaterThan("lastUpdated", since)
                    .orderBy("lastUpdated", Query.Direction.ASCENDING)
                    .get(Source.SERVER)
                    .await()
                    .documents
                    .mapNotNull { documentToStockBatch(it) }
            }.getOrDefault(emptyList())
            byLastUpdated.forEach { if (it.id.isNotBlank()) mergedById.putIfAbsent(it.id, it) }

            val changed = mergedById.values.toList()
            DeltaSyncResult(
                changedItems = changed,
                maxTimestamp = maxTimestampOf(changed.asSequence().map { it.updatedAt }, since),
            )
        } catch (error: Throwable) {
            unwrapAndLogError(error, OperationType.LIST, path, uid)
            throw error
        }
    }

    suspend fun fetchWorkspaceWarehousesDelta(
        workspaceId: String,
        since: Timestamp,
    ): DeltaSyncResult<Warehouse> {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/warehouses"
        return try {
            val changed = db.collection("workspaces").document(workspaceId).collection("warehouses")
                .whereGreaterThan("updatedAt", since)
                .orderBy("updatedAt", Query.Direction.ASCENDING)
                .get(Source.SERVER)
                .await()
                .documents
                .mapNotNull { documentToWarehouse(it) }
            DeltaSyncResult(
                changedItems = changed,
                maxTimestamp = maxTimestampOf(changed.asSequence().map { it.updatedAt }, since),
            )
        } catch (error: Throwable) {
            unwrapAndLogError(error, OperationType.LIST, path, uid)
            throw error
        }
    }

    suspend fun fetchWorkspaceCountHistoryDelta(
        workspaceId: String,
        since: Timestamp,
    ): DeltaSyncResult<CountHistory> {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/countHistory"
        val deltaPageSize = 100L
        return try {
            val historyRef = db.collection("workspaces").document(workspaceId).collection("countHistory")
            val mergedById = LinkedHashMap<String, CountHistory>()
            var lastDoc: DocumentSnapshot? = null
            do {
                var query: Query = historyRef
                    .whereGreaterThan("countedAt", since)
                    .orderBy("countedAt", Query.Direction.ASCENDING)
                    .limit(deltaPageSize)
                if (lastDoc != null) {
                    query = query.startAfter(lastDoc)
                }
                val docs = query.get(Source.SERVER).await().documents
                docs.mapNotNull { documentToCountHistory(it) }.forEach { rec ->
                    if (rec.id.isNotBlank()) mergedById[rec.id] = rec
                }
                lastDoc = docs.lastOrNull()
            } while (docs.size.toLong() >= deltaPageSize && lastDoc != null)

            val changed = mergedById.values.toList()
            DeltaSyncResult(
                changedItems = changed,
                maxTimestamp = maxTimestampOf(changed.asSequence().map { it.countedAt }, since),
            )
        } catch (error: Throwable) {
            unwrapAndLogError(error, OperationType.LIST, path, uid)
            throw error
        }
    }

    suspend fun fetchWorkspaceActivityDelta(
        workspaceId: String,
        since: Timestamp,
    ): DeltaSyncResult<StockActivity> {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/activity"
        val deltaPageSize = 100L
        return try {
            val activityRef = db.collection("workspaces").document(workspaceId).collection("activity")
            val mergedById = LinkedHashMap<String, StockActivity>()
            var lastDoc: DocumentSnapshot? = null
            do {
                var query: Query = activityRef
                    .whereGreaterThan("createdAt", since)
                    .orderBy("createdAt", Query.Direction.ASCENDING)
                    .limit(deltaPageSize)
                if (lastDoc != null) {
                    query = query.startAfter(lastDoc)
                }
                val docs = query.get(Source.SERVER).await().documents
                docs.mapNotNull { documentToStockActivity(it) }.forEach { act ->
                    if (act.id.isNotBlank()) mergedById[act.id] = act
                }
                lastDoc = docs.lastOrNull()
            } while (docs.size.toLong() >= deltaPageSize && lastDoc != null)

            val changed = mergedById.values.toList()
            DeltaSyncResult(
                changedItems = changed,
                maxTimestamp = maxTimestampOf(changed.asSequence().map { it.createdAt }, since),
            )
        } catch (error: Throwable) {
            unwrapAndLogError(error, OperationType.LIST, path, uid)
            throw error
        }
    }

    suspend fun fetchWorkspaceCountSessionsDelta(
        workspaceId: String,
        since: Timestamp,
    ): DeltaSyncResult<CountSession> {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/countSessions"
        return try {
            val changed = db.collection("workspaces").document(workspaceId).collection("countSessions")
                .whereGreaterThan("updatedAt", since)
                .orderBy("updatedAt", Query.Direction.ASCENDING)
                .get(Source.SERVER)
                .await()
                .documents
                .mapNotNull { documentToCountSession(it) }
            DeltaSyncResult(
                changedItems = changed,
                maxTimestamp = maxTimestampOf(changed.asSequence().map { it.updatedAt ?: it.startedAt }, since),
            )
        } catch (error: Throwable) {
            unwrapAndLogError(error, OperationType.LIST, path, uid)
            throw error
        }
    }

    private fun maxTimestampOf(
        candidates: Sequence<Timestamp?>,
        baseline: Timestamp? = null,
    ): Timestamp? {
        var best = baseline
        candidates.forEach { ts ->
            if (ts != null) {
                val cur = best
                if (cur == null) {
                    best = ts
                } else {
                    val cmp = ts.seconds.compareTo(cur.seconds).let {
                        if (it != 0) it else ts.nanoseconds.compareTo(cur.nanoseconds)
                    }
                    if (cmp > 0) best = ts
                }
            }
        }
        return best
    }

    suspend fun ensureInitialWorkspace(): Result<String> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        return try {
            val profileRef = db.collection("users").document(uid)
            val existingWorkspaces = db.collection("workspaces")
                .whereArrayContains("memberUids", uid)
                .get()
                .await()

            val existingFirst = existingWorkspaces.documents.firstOrNull()
            if (existingFirst != null) {
                val profileSnap = profileRef.get().await()
                val activeId = profileSnap.getString("activeWorkspaceId").orEmpty()
                val validActive = activeId.takeIf { id ->
                    existingWorkspaces.documents.any { it.id == id }
                } ?: existingFirst.id

                if (!profileSnap.exists()) {
                    val profilePayload = mapOf(
                        "userId" to uid,
                        "displayName" to currentActorName(),
                        "activeWorkspaceId" to validActive,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                    profileRef.set(profilePayload).await()
                }
                return Result.success(validActive)
            }

            val created = createWorkspaceInternal(
                uid = uid,
                name = "Markhor Operations",
            )
            Result.success(created.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$uid")
            Result.failure(e)
        }
    }

    suspend fun createWorkspace(name: String): Result<Workspace> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanName = name.trim().take(60)
        if (cleanName.length < 2) {
            return Result.failure(IllegalArgumentException("Workspace name must be at least 2 characters."))
        }
        return try {
            val workspace = createWorkspaceInternal(uid = uid, name = cleanName)
            Result.success(workspace)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "workspaces")
            Result.failure(e)
        }
    }

    private suspend fun createWorkspaceInternal(
        uid: String,
        name: String,
    ): Workspace {
        val wsRef = db.collection("workspaces").document()
        val joinCode = generateJoinCode()
        val inviteRef = db.collection("workspaceInvites").document(joinCode)
        val profileRef = db.collection("users").document(uid)
        val profileSnap = profileRef.get().await()
        val actorName = currentActorName()

        val batch = db.batch()
        batch.set(
            wsRef,
            mapOf(
                "name" to name,
                "ownerId" to uid,
                "joinCode" to joinCode,
                "memberUids" to listOf(uid),
                "memberNames" to mapOf(uid to actorName),
                "blockedMemberUids" to emptyList<String>(),
                "teamAllowedModules" to Workspace.DEFAULT_TEAM_ALLOWED_MODULES,
                "memberCount" to 1L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        )
        batch.set(
            inviteRef,
            mapOf(
                "workspaceId" to wsRef.id,
                "workspaceName" to name,
                "ownerId" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
        if (profileSnap.exists()) {
            batch.update(
                profileRef,
                mapOf(
                    "activeWorkspaceId" to wsRef.id,
                    "displayName" to actorName,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
        } else {
            batch.set(
                profileRef,
                mapOf(
                    "userId" to uid,
                    "displayName" to actorName,
                    "activeWorkspaceId" to wsRef.id,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
        }
        batch.commit().await()

        val defaultWhRef = wsRef.collection("warehouses").document()
        val defaultWhPayload = mapOf(
            "workspaceId" to wsRef.id,
            "code" to "WH-01",
            "name" to "Main Warehouse",
            "location" to "Central Facility · Zone A",
            "managerName" to actorName,
            "isDefault" to true,
            "notes" to "Primary dispatch and receiving hub",
            "updatedByUid" to uid,
            "updatedByName" to actorName,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        var defaultWarehouseCreated = true
        try {
            createDefaultWarehouseWithRetry {
                defaultWhRef.set(defaultWhPayload).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            defaultWarehouseCreated = false
            Log.w(TAG, "Default warehouse WH-01 creation failed after retry for workspace ${wsRef.id}", e)
        }
        return Workspace(
            id = wsRef.id,
            name = name,
            ownerId = uid,
            joinCode = joinCode,
            memberUids = listOf(uid),
            memberNames = mapOf(uid to actorName),
            blockedMemberUids = emptyList(),
            teamAllowedModules = Workspace.DEFAULT_TEAM_ALLOWED_MODULES,
            memberCount = 1L,
            defaultWarehouseCreated = defaultWarehouseCreated,
        )
    }

    suspend fun joinWorkspaceByCode(rawCode: String): Result<Workspace> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val code = rawCode.trim().uppercase()
        if (!Regex("^[A-Z0-9]{6}$").matches(code)) {
            return Result.failure(IllegalArgumentException("Enter a valid 6-character invite code (letters & digits)."))
        }

        val invitePath = "workspaceInvites/$code"
        return try {
            val inviteSnap = db.collection("workspaceInvites").document(code).get().await()
            if (!inviteSnap.exists()) {
                return Result.failure(IllegalArgumentException("No team workspace found for code $code."))
            }
            val invite = inviteSnap.toObject(WorkspaceInvite::class.java)
                ?: return Result.failure(IllegalStateException("Invalid workspace invite data."))

            val wsRef = db.collection("workspaces").document(invite.workspaceId)
            val actorName = currentActorName()

            val existingCheck = db.collection("workspaces")
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
                .documents
                .firstOrNull { it.id == invite.workspaceId }

            if (existingCheck == null) {
                wsRef.update(
                    mapOf(
                        "memberUids" to FieldValue.arrayUnion(uid),
                        "memberCount" to FieldValue.increment(1L),
                        "memberNames.$uid" to actorName,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            } else {
                val existingNames = existingCheck.get("memberNames") as? Map<*, *>
                val existingName = existingNames?.get(uid) as? String
                if (existingName != actorName) {
                    try {
                        wsRef.update(
                            mapOf(
                                "memberNames.$uid" to actorName,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        ).await()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("InventoryRepository", "Could not sync member display name on join for $uid", e)
                    }
                }
            }

            val profileRef = db.collection("users").document(uid)
            val profileSnap = profileRef.get().await()
            val batch = db.batch()
            if (profileSnap.exists()) {
                batch.update(
                    profileRef,
                    mapOf(
                        "activeWorkspaceId" to invite.workspaceId,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            } else {
                batch.set(
                    profileRef,
                    mapOf(
                        "userId" to uid,
                        "displayName" to actorName,
                        "activeWorkspaceId" to invite.workspaceId,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }
            if (existingCheck == null) {
                val actRef = wsRef.collection("activity").document()
                batch.set(
                    actRef,
                    mapOf(
                        "workspaceId" to invite.workspaceId,
                        "itemId" to invite.workspaceId,
                        "itemName" to invite.workspaceName,
                        "action" to ActivityAction.MEMBER_JOINED.value,
                        "delta" to 0L,
                        "resultingQty" to 0L,
                        "actorUid" to uid,
                        "actorName" to actorName,
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }
            batch.commit().await()

            val joinedWs = wsRef.get().await().toObject(
                Workspace::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            ) ?: Workspace(id = invite.workspaceId, name = invite.workspaceName, joinCode = code)
            Result.success(joinedWs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, invitePath)
            val mappedError = if (
                e is FirebaseFirestoreException &&
                e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
            ) {
                IllegalAccessException("Unable to join workspace — your account was removed or blocked by the workspace Admin.")
            } else {
                e
            }
            Result.failure(mappedError)
        }
    }

    suspend fun switchActiveWorkspace(workspaceId: String): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val path = "users/$uid"
        return try {
            db.collection("users").document(uid).update(
                mapOf(
                    "activeWorkspaceId" to workspaceId,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun renameWorkspace(workspaceId: String, joinCode: String, newName: String): Result<Unit> {
        try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanName = newName.trim().take(60)
        if (cleanName.length < 2) {
            return Result.failure(IllegalArgumentException("Workspace name must be at least 2 characters."))
        }
        val wsRef = db.collection("workspaces").document(workspaceId)
        val inviteRef = db.collection("workspaceInvites").document(joinCode)
        return try {
            val batch = db.batch()
            batch.update(
                wsRef,
                mapOf(
                    "name" to cleanName,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.update(
                inviteRef,
                mapOf("workspaceName" to cleanName),
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, wsRef.path)
            Result.failure(e)
        }
    }

    suspend fun syncOwnMemberName(workspace: Workspace): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (uid !in workspace.memberUids) return Result.success(Unit)
        val actorName = currentActorName()
        if (workspace.memberNames[uid] == actorName) return Result.success(Unit)
        val wsRef = db.collection("workspaces").document(workspace.id)
        return try {
            wsRef.update(
                mapOf(
                    "memberNames.$uid" to actorName,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Unable to sync member display name", e)
            Result.failure(e)
        }
    }

    suspend fun setMemberBlocked(
        workspace: Workspace,
        targetUid: String,
        blocked: Boolean,
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (!workspace.isOwner(uid)) {
            return Result.failure(IllegalAccessException("Only workspace Admin can manage member access."))
        }
        if (targetUid.isBlank() || targetUid == workspace.ownerId) {
            return Result.failure(IllegalArgumentException("Cannot block workspace Admin."))
        }
        val wsRef = db.collection("workspaces").document(workspace.id)
        return try {
            wsRef.update(
                mapOf(
                    "blockedMemberUids" to if (blocked) {
                        FieldValue.arrayUnion(targetUid)
                    } else {
                        FieldValue.arrayRemove(targetUid)
                    },
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, wsRef.path)
            Result.failure(e)
        }
    }

    suspend fun setAllNonOwnerMembersBlocked(
        workspace: Workspace,
        blocked: Boolean,
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (!workspace.isOwner(uid)) {
            return Result.failure(IllegalAccessException("Only workspace Admin can manage team access."))
        }
        val wsRef = db.collection("workspaces").document(workspace.id)
        val removedBlocked = workspace.blockedMemberUids.filter {
            it.isNotBlank() && it !in workspace.memberUids && it != workspace.ownerId
        }
        val nextBlocked = if (blocked) {
            (workspace.nonOwnerMemberUids() + removedBlocked).distinct()
        } else {
            removedBlocked
        }
        return try {
            wsRef.update(
                mapOf(
                    "blockedMemberUids" to nextBlocked,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, wsRef.path)
            Result.failure(e)
        }
    }

    suspend fun removeMemberFromWorkspace(
        workspace: Workspace,
        targetUid: String,
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (!workspace.isOwner(uid)) {
            return Result.failure(IllegalAccessException("Only workspace Admin can remove team members."))
        }
        if (targetUid.isBlank() || targetUid == workspace.ownerId) {
            return Result.failure(IllegalArgumentException("Cannot remove workspace Admin."))
        }
        val wsRef = db.collection("workspaces").document(workspace.id)
        return try {
            val payload = mutableMapOf<String, Any>(
                "memberUids" to FieldValue.arrayRemove(targetUid),
                "blockedMemberUids" to FieldValue.arrayUnion(targetUid),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (targetUid in workspace.supervisorUids) {
                payload["supervisorUids"] = FieldValue.arrayRemove(targetUid)
            }
            if (targetUid in workspace.memberUids) {
                payload["memberCount"] = FieldValue.increment(-1L)
            }
            if (workspace.memberNames.containsKey(targetUid)) {
                payload["memberNames.$targetUid"] = FieldValue.delete()
            }
            wsRef.update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, wsRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateMemberSupervisorRole(
        workspace: Workspace,
        targetUid: String,
        isSupervisor: Boolean,
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (!workspace.isOwner(uid)) {
            return Result.failure(IllegalAccessException("Only workspace Owner can manage Supervisor roles."))
        }
        if (targetUid.isBlank() || targetUid == workspace.ownerId || targetUid !in workspace.memberUids) {
            return Result.failure(IllegalArgumentException("Select an active non-owner workspace member."))
        }
        val wsRef = db.collection("workspaces").document(workspace.id)
        return try {
            wsRef.update(
                mapOf(
                    "supervisorUids" to if (isSupervisor) {
                        FieldValue.arrayUnion(targetUid)
                    } else {
                        FieldValue.arrayRemove(targetUid)
                    },
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, wsRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateTeamAllowedModules(
        workspace: Workspace,
        modules: List<String>,
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (!workspace.isOwner(uid)) {
            return Result.failure(IllegalAccessException("Only workspace Admin can update module permissions."))
        }
        val sanitized = modules
            .distinct()
            .filter { it in Workspace.CONFIGURABLE_TEAM_MODULES }
        val wsRef = db.collection("workspaces").document(workspace.id)
        return try {
            wsRef.update(
                mapOf(
                    "teamAllowedModules" to sanitized,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, wsRef.path)
            Result.failure(e)
        }
    }

    suspend fun leaveWorkspace(workspace: Workspace): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (workspace.isOwner(uid)) {
            return Result.failure(IllegalArgumentException("Workspace Admin cannot leave their own workspace."))
        }
        val wsRef = db.collection("workspaces").document(workspace.id)
        return try {
            val payload = mutableMapOf<String, Any>(
                "memberUids" to FieldValue.arrayRemove(uid),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (uid in workspace.supervisorUids) {
                payload["supervisorUids"] = FieldValue.arrayRemove(uid)
            }
            if (uid in workspace.memberUids) {
                payload["memberCount"] = FieldValue.increment(-1L)
            }
            if (workspace.memberNames.containsKey(uid)) {
                payload["memberNames.$uid"] = FieldValue.delete()
            }
            wsRef.update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, wsRef.path)
            Result.failure(e)
        }
    }

    // --- Supervisor Audit Controls: Blind Count Mode & Count Sessions (Start / Reset / Lock) ---

    suspend fun setBlindCountMode(workspaceId: String, enabled: Boolean): Result<Unit> {
        try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val wsRef = db.collection("workspaces").document(workspaceId)
        return try {
            wsRef.update(
                mapOf(
                    "blindCountMode" to enabled,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, wsRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateWorkspaceVarianceTolerance(
        workspace: Workspace,
        tolerancePct: Double,
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (!workspace.isSupervisorOrOwner(uid)) {
            return Result.failure(IllegalAccessException("Only Supervisors or Owners can change Variance Tolerance %."))
        }
        val clamped = kotlin.math.round(
            tolerancePct.coerceIn(
                Workspace.MIN_VARIANCE_TOLERANCE_PCT,
                Workspace.MAX_VARIANCE_TOLERANCE_PCT,
            ) * 10.0,
        ) / 10.0
        val wsRef = db.collection("workspaces").document(workspace.id)
        return try {
            wsRef.update(
                mapOf(
                    "varianceTolerancePct" to clamped,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, wsRef.path)
            Result.failure(e)
        }
    }

    suspend fun startNewCountSession(
        workspaceId: String,
        title: String,
        scopeWarehouse: Warehouse?,
        scopeCategory: String?,
        scopeAbcClass: AbcPriorityClass? = null,
        allItems: List<InventoryItem>,
        previousSessionId: String = "",
    ): Result<CountSession> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanTitle = title.trim().take(80)
        if (cleanTitle.length < 2) {
            return Result.failure(IllegalArgumentException("Session title must be at least 2 characters."))
        }
        val actorName = currentActorName()
        val wsRef = db.collection("workspaces").document(workspaceId)
        val newSessionRef = wsRef.collection("countSessions").document()
        val scopeWhId = scopeWarehouse?.id?.trim().orEmpty().take(128)
        val scopeWhName = scopeWarehouse?.name?.trim().orEmpty().take(60)
        val cleanCategory = scopeCategory?.trim().orEmpty().take(60)
        val cleanAbcClass = scopeAbcClass?.code.orEmpty()

        val scopedItems = allItems.filter { item ->
            val matchesWh = scopeWhId.isBlank() ||
                item.warehouseId.trim() == scopeWhId ||
                (scopeWhName.isNotBlank() && item.warehouseName.trim().equals(scopeWhName, ignoreCase = true)) ||
                item.locationCounts.any {
                    it.warehouseId.trim() == scopeWhId ||
                        (scopeWhName.isNotBlank() && it.warehouseName.trim().equals(scopeWhName, ignoreCase = true))
                }
            val matchesCat = cleanCategory.isBlank() ||
                item.category.equals(cleanCategory, ignoreCase = true)
            val matchesAbc = cleanAbcClass.isBlank() ||
                item.resolvedAbcClass.code.equals(cleanAbcClass, ignoreCase = true)
            matchesWh && matchesCat && matchesAbc && item.id.isNotBlank()
        }

        return try {
            val prevSnap = if (previousSessionId.isNotBlank() && previousSessionId != newSessionRef.id) {
                try {
                    wsRef.collection("countSessions").document(previousSessionId).get().await()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("InventoryRepository", "Could not load previous session $previousSessionId", e)
                    null
                }
            } else {
                null
            }

            // Batch 1: Create new ACTIVE session + unlock/activate workspace first so rules allow item resets
            val setupBatch = db.batch()
            if (prevSnap != null && prevSnap.exists() &&
                !prevSnap.getString("status").equals(CountSessionStatus.LOCKED.label, ignoreCase = true)
            ) {
                setupBatch.update(
                    prevSnap.reference,
                    mapOf(
                        "status" to CountSessionStatus.LOCKED.label,
                        "lockedByUid" to uid,
                        "lockedByName" to actorName,
                        "lockedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }
            setupBatch.set(
                newSessionRef,
                mapOf(
                    "workspaceId" to workspaceId,
                    "title" to cleanTitle,
                    "status" to CountSessionStatus.ACTIVE.label,
                    "scopeWarehouseId" to scopeWhId,
                    "scopeWarehouseName" to scopeWhName,
                    "scopeCategory" to cleanCategory,
                    "scopeAbcClass" to cleanAbcClass,
                    "totalTargetSkus" to scopedItems.size.toLong(),
                    "startedByUid" to uid,
                    "startedByName" to actorName,
                    "lockedByUid" to "",
                    "lockedByName" to "",
                    "lockedAt" to null,
                    "startedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            setupBatch.update(
                wsRef,
                mapOf(
                    "activeSessionId" to newSessionRef.id,
                    "activeSessionTitle" to cleanTitle,
                    "activeSessionStatus" to CountSessionStatus.ACTIVE.label,
                    "activeSessionScopeWarehouseId" to scopeWhId,
                    "activeSessionScopeWarehouseName" to scopeWhName,
                    "activeSessionScopeCategory" to cleanCategory,
                    "activeSessionScopeAbcClass" to cleanAbcClass,
                    "activeSessionStartedAt" to FieldValue.serverTimestamp(),
                    "activeSessionLockedAt" to null,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            setupBatch.commit().await()

            // Batch 2 (chunked): Reset scoped items to Pending (0%) while preserving ERP inStockQty & past CountHistory
            var resetCommitted = 0
            try {
                scopedItems.chunked(400).forEach { chunk ->
                    val resetBatch = db.batch()
                    chunk.forEach { item ->
                        resetBatch.update(
                            wsRef.collection("items").document(item.id),
                            mapOf(
                                "physicalCountQty" to null,
                                "goodCountQty" to null,
                                "damagedCountQty" to null,
                                "countSessionId" to newSessionRef.id,
                                "countSessionTitle" to cleanTitle,
                                "packageSummary" to "",
                                "locationCounts" to emptyList<Map<String, Any>>(),
                                "varianceReason" to "",
                                "recountRequired" to false,
                                "recountVerifiedByUid" to "",
                                "recountVerifiedByName" to "",
                                "recountVerifiedAt" to null,
                                "countedByUid" to "",
                                "countedByName" to "",
                                "lastCountedAt" to null,
                                "updatedByUid" to uid,
                                "updatedByName" to actorName,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                    }
                    resetBatch.commit().await()
                    resetCommitted += chunk.size
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                throw IllegalStateException(
                    "Session \"$cleanTitle\" was created, but item reset failed after $resetCommitted of ${scopedItems.size} item(s): ${e.localizedMessage ?: "Write failed"}",
                    e,
                )
            }

            Result.success(
                CountSession(
                    id = newSessionRef.id,
                    workspaceId = workspaceId,
                    title = cleanTitle,
                    status = CountSessionStatus.ACTIVE.label,
                    scopeWarehouseId = scopeWhId,
                    scopeWarehouseName = scopeWhName,
                    scopeCategory = cleanCategory,
                    scopeAbcClass = cleanAbcClass,
                    totalTargetSkus = scopedItems.size.toLong(),
                    startedByUid = uid,
                    startedByName = actorName,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, newSessionRef.path)
            Result.failure(e)
        }
    }

    suspend fun setCountSessionLocked(
        workspaceId: String,
        sessionId: String,
        locked: Boolean,
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val actorName = currentActorName()
        val wsRef = db.collection("workspaces").document(workspaceId)
        val newStatus = if (locked) CountSessionStatus.LOCKED.label else CountSessionStatus.ACTIVE.label

        return try {
            val sessionSnap = if (sessionId.isNotBlank()) {
                try {
                    wsRef.collection("countSessions").document(sessionId).get().await()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("InventoryRepository", "Could not load session $sessionId for lock toggle", e)
                    null
                }
            } else {
                null
            }
            val batch = db.batch()
            batch.update(
                wsRef,
                mapOf(
                    "activeSessionStatus" to newStatus,
                    "activeSessionLockedAt" to if (locked) FieldValue.serverTimestamp() else null,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            if (sessionSnap != null && sessionSnap.exists()) {
                batch.update(
                    sessionSnap.reference,
                    mapOf(
                        "status" to newStatus,
                        "lockedByUid" to if (locked) uid else "",
                        "lockedByName" to if (locked) actorName else "",
                        "lockedAt" to if (locked) FieldValue.serverTimestamp() else null,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, wsRef.path)
            Result.failure(e)
        }
    }

    // --- Warehouse CRUD ---

    suspend fun addWarehouse(
        workspaceId: String,
        code: String,
        name: String,
        location: String,
        managerName: String,
        isDefault: Boolean,
        notes: String,
        existingWarehouses: List<Warehouse> = emptyList(),
    ): Result<String> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanName = name.trim().take(60)
        val cleanCode = code.trim().uppercase().take(24).ifBlank {
            "WH-${(existingWarehouses.size + 1).toString().padStart(2, '0')}"
        }
        if (cleanName.length < 2) {
            return Result.failure(IllegalArgumentException("Warehouse name must be at least 2 characters."))
        }

        val actorName = currentActorName()
        val wsRef = db.collection("workspaces").document(workspaceId)
        val whRef = wsRef.collection("warehouses").document()
        val effectiveDefault = isDefault || existingWarehouses.isEmpty()

        return try {
            val batch = db.batch()
            if (effectiveDefault) {
                existingWarehouses.filter { it.isDefault }.forEach { other ->
                    batch.update(
                        wsRef.collection("warehouses").document(other.id),
                        mapOf(
                            "isDefault" to false,
                            "updatedByUid" to uid,
                            "updatedByName" to actorName,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
            }
            batch.set(
                whRef,
                mapOf(
                    "workspaceId" to workspaceId,
                    "code" to cleanCode,
                    "name" to cleanName,
                    "location" to location.trim().take(100),
                    "managerName" to managerName.trim().take(60),
                    "isDefault" to effectiveDefault,
                    "notes" to notes.trim().take(300),
                    "updatedByUid" to uid,
                    "updatedByName" to actorName,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.commit().await()
            Result.success(whRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, whRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateWarehouse(
        warehouse: Warehouse,
        existingWarehouses: List<Warehouse> = emptyList(),
        linkedItems: List<InventoryItem> = emptyList(),
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        require(warehouse.id.isNotBlank()) { "Warehouse ID must not be blank for update" }
        val cleanName = warehouse.name.trim().take(60)
        val cleanCode = warehouse.code.trim().uppercase().take(24)
        if (cleanName.length < 2 || cleanCode.isBlank()) {
            return Result.failure(IllegalArgumentException("Warehouse code and name are required."))
        }
        val actorName = currentActorName()
        val wsRef = db.collection("workspaces").document(warehouse.workspaceId)
        val whRef = wsRef.collection("warehouses").document(warehouse.id)

        return try {
            val defaultClearTargets = if (warehouse.isDefault) {
                existingWarehouses.filter { it.id != warehouse.id && it.isDefault }
            } else {
                emptyList()
            }
            val itemsToRename = linkedItems.filter {
                it.id.isNotBlank() && it.warehouseId == warehouse.id && it.warehouseName != cleanName
            }
            val headerOpCount = defaultClearTargets.size + 1
            val firstBatchItemCapacity = (450 - headerOpCount).coerceAtLeast(0)
            val firstBatchItems = itemsToRename.take(firstBatchItemCapacity)
            val remainingItems = itemsToRename.drop(firstBatchItems.size)

            val batch = db.batch()
            defaultClearTargets.forEach { other ->
                batch.update(
                    wsRef.collection("warehouses").document(other.id),
                    mapOf(
                        "isDefault" to false,
                        "updatedByUid" to uid,
                        "updatedByName" to actorName,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }
            batch.update(
                whRef,
                mapOf(
                    "code" to cleanCode,
                    "name" to cleanName,
                    "location" to warehouse.location.trim().take(100),
                    "managerName" to warehouse.managerName.trim().take(60),
                    "isDefault" to warehouse.isDefault,
                    "notes" to warehouse.notes.trim().take(300),
                    "updatedByUid" to uid,
                    "updatedByName" to actorName,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            firstBatchItems.forEach { linkedItem ->
                batch.update(
                    wsRef.collection("items").document(linkedItem.id),
                    mapOf(
                        "warehouseName" to cleanName,
                        "updatedByUid" to uid,
                        "updatedByName" to actorName,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }
            batch.commit().await()

            var syncedItems = firstBatchItems.size
            try {
                remainingItems.chunked(400).forEach { chunk ->
                    val itemBatch = db.batch()
                    chunk.forEach { linkedItem ->
                        itemBatch.update(
                            wsRef.collection("items").document(linkedItem.id),
                            mapOf(
                                "warehouseName" to cleanName,
                                "updatedByUid" to uid,
                                "updatedByName" to actorName,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                    }
                    itemBatch.commit().await()
                    syncedItems += chunk.size
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                throw IllegalStateException(
                    "Warehouse saved, but item name sync failed after $syncedItems of ${itemsToRename.size} SKU(s): ${e.localizedMessage ?: "Write failed"}",
                    e,
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, whRef.path)
            Result.failure(e)
        }
    }

    private suspend fun fetchLinkedItemsForWarehouse(
        wsRef: com.google.firebase.firestore.DocumentReference,
        warehouse: Warehouse,
    ): List<InventoryItem> {
        val itemsRef = wsRef.collection("items")
        val byId = LinkedHashMap<String, InventoryItem>()

        suspend fun collect(query: Query) {
            query.get().await().documents.forEach { doc ->
                documentToInventoryItem(doc)?.let { item ->
                    if (item.id.isNotBlank()) byId[item.id] = item
                }
            }
        }

        val cleanId = warehouse.id.trim()
        val cleanCode = warehouse.code.trim()
        val cleanName = warehouse.name.trim()

        if (cleanId.isNotBlank()) {
            collect(itemsRef.whereEqualTo("warehouseId", cleanId))
        }
        if (cleanCode.isNotBlank() && cleanCode != cleanId) {
            collect(itemsRef.whereEqualTo("warehouseId", cleanCode))
        }
        collect(itemsRef.whereEqualTo("warehouseId", ""))
        if (cleanName.isNotBlank()) {
            collect(itemsRef.whereEqualTo("warehouseName", cleanName))
        }

        return byId.values.filter { WarehouseMatchUtils.itemMatchesDeletedWarehouse(it, warehouse) }
    }

    private suspend fun fetchLinkedBatchesForWarehouse(
        wsRef: com.google.firebase.firestore.DocumentReference,
        warehouse: Warehouse,
    ): List<StockBatch> {
        val batchesRef = wsRef.collection("batches")
        val byId = LinkedHashMap<String, StockBatch>()

        suspend fun collect(query: Query) {
            query.get().await().documents.forEach { doc ->
                documentToStockBatch(doc)?.let { lot ->
                    if (lot.id.isNotBlank()) byId[lot.id] = lot
                }
            }
        }

        val cleanId = warehouse.id.trim()
        val cleanCode = warehouse.code.trim()
        val cleanName = warehouse.name.trim()

        if (cleanId.isNotBlank()) {
            collect(batchesRef.whereEqualTo("warehouseId", cleanId))
        }
        if (cleanCode.isNotBlank() && cleanCode != cleanId) {
            collect(batchesRef.whereEqualTo("warehouseId", cleanCode))
        }
        collect(batchesRef.whereEqualTo("warehouseId", ""))
        if (cleanName.isNotBlank()) {
            collect(batchesRef.whereEqualTo("warehouseName", cleanName))
        }

        return byId.values.filter { WarehouseMatchUtils.batchMatchesDeletedWarehouse(it, warehouse) }
    }

    suspend fun deleteWarehouse(
        workspaceId: String,
        warehouse: Warehouse,
        linkedItems: List<InventoryItem> = emptyList(),
        fallbackWarehouse: Warehouse? = null,
        linkedBatches: List<StockBatch> = emptyList(),
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val actorName = currentActorName()
        val wsRef = db.collection("workspaces").document(workspaceId)
        val whRef = wsRef.collection("warehouses").document(warehouse.id)

        return try {
            val fallbackId = fallbackWarehouse?.id?.trim().orEmpty().take(128)
            val fallbackName = fallbackWarehouse?.name?.trim().orEmpty().take(60)
            executeDeleteWarehouse(
                warehouse = warehouse,
                linkedItemsHint = linkedItems,
                linkedBatchesHint = linkedBatches,
                isSessionLocked = {
                    val wsSnap = runCatching { wsRef.get().await() }.getOrNull()
                    wsSnap?.getString("activeSessionStatus")
                        .equals(CountSessionStatus.LOCKED.label, ignoreCase = true)
                },
                fetchLinkedItems = { fetchLinkedItemsForWarehouse(wsRef, warehouse) },
                fetchLinkedBatches = { fetchLinkedBatchesForWarehouse(wsRef, warehouse) },
                commitReassignChunk = { itemChunk, batchChunk, deleteWarehouseDoc ->
                    val batch = db.batch()
                    itemChunk.forEach { item ->
                        batch.update(
                            wsRef.collection("items").document(item.id),
                            mapOf(
                                "warehouseId" to fallbackId,
                                "warehouseName" to fallbackName,
                                "updatedByUid" to uid,
                                "updatedByName" to actorName,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                    }
                    batchChunk.forEach { lot ->
                        batch.update(
                            wsRef.collection("batches").document(lot.id),
                            mapOf(
                                "warehouseId" to fallbackId,
                                "warehouseName" to fallbackName,
                                "updatedByUid" to uid,
                                "updatedByName" to actorName,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                    }
                    if (deleteWarehouseDoc) {
                        batch.delete(whRef)
                    }
                    batch.commit().await()
                },
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, whRef.path)
            Result.failure(e)
        }
    }

    // --- Link / Assign Synced Items to Any Custom Warehouse / Depot (Preserves inStockQty) ---

    suspend fun assignItemsWarehouse(
        workspaceId: String,
        items: List<InventoryItem>,
        warehouse: Warehouse?,
    ): Result<Int> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val validItems = items.filter { it.id.isNotBlank() }
        if (validItems.isEmpty()) return Result.success(0)

        val actorName = currentActorName()
        val targetId = warehouse?.id?.trim().orEmpty().take(128)
        val targetName = warehouse?.name?.trim().orEmpty().take(60)
        val wsRef = db.collection("workspaces").document(workspaceId)

        return try {
            var committed = 0
            validItems.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { item ->
                    batch.update(
                        wsRef.collection("items").document(item.id),
                        mapOf(
                            "warehouseId" to targetId,
                            "warehouseName" to targetName,
                            "updatedByUid" to uid,
                            "updatedByName" to actorName,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
                try {
                    batch.commit().await()
                    committed += chunk.size
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (committed > 0) {
                        throw IllegalStateException(
                            "Assigned $committed of ${validItems.size} item(s) before error: ${e.localizedMessage ?: "Write failed"}",
                            e,
                        )
                    }
                    throw e
                }
            }
            Result.success(validItems.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "workspaces/$workspaceId/items")
            Result.failure(e)
        }
    }

    suspend fun assignItemsAbcClass(
        workspaceId: String,
        items: List<InventoryItem>,
        abcClass: AbcPriorityClass,
    ): Result<Int> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val validItems = items.filter { it.id.isNotBlank() }
        if (validItems.isEmpty()) return Result.success(0)

        val actorName = currentActorName()
        val wsRef = db.collection("workspaces").document(workspaceId)

        return try {
            var committed = 0
            validItems.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { item ->
                    batch.update(
                        wsRef.collection("items").document(item.id),
                        mapOf(
                            "abcClass" to abcClass.code,
                            "updatedByUid" to uid,
                            "updatedByName" to actorName,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
                try {
                    batch.commit().await()
                    committed += chunk.size
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (committed > 0) {
                        throw IllegalStateException(
                            "Updated ABC class on $committed of ${validItems.size} item(s) before error: ${e.localizedMessage ?: "Write failed"}",
                            e,
                        )
                    }
                    throw e
                }
            }
            Result.success(validItems.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "workspaces/$workspaceId/items")
            Result.failure(e)
        }
    }

    suspend fun assignItemsMinOrderQty(
        workspaceId: String,
        items: List<InventoryItem>,
        minOrderQty: Double,
    ): Result<Int> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val validItems = items.filter { it.id.isNotBlank() }
        if (validItems.isEmpty()) return Result.success(0)

        val safeMinQty = roundQty3(minOrderQty.coerceIn(0.0, 100_000_000.0))
        val actorName = currentActorName()
        val wsRef = db.collection("workspaces").document(workspaceId)

        return try {
            var committed = 0
            validItems.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { item ->
                    batch.update(
                        wsRef.collection("items").document(item.id),
                        mapOf(
                            "minOrderQty" to safeMinQty,
                            "updatedByUid" to uid,
                            "updatedByName" to actorName,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
                try {
                    batch.commit().await()
                    committed += chunk.size
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (committed > 0) {
                        throw IllegalStateException(
                            "Updated reorder level on $committed of ${validItems.size} item(s) before error: ${e.localizedMessage ?: "Write failed"}",
                            e,
                        )
                    }
                    throw e
                }
            }
            Result.success(validItems.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "workspaces/$workspaceId/items")
            Result.failure(e)
        }
    }

    // --- Read-Only Synced Inventory Item Cleanup (Items created strictly by Access sync.py) ---

    suspend fun deleteItem(
        workspaceId: String,
        item: InventoryItem,
        linkedBatches: List<StockBatch> = emptyList(),
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val actorName = currentActorName()
        val wsRef = db.collection("workspaces").document(workspaceId)
        val itemRef = wsRef.collection("items").document(item.id)
        val activityRef = wsRef.collection("activity").document()

        return try {
            val batchIds = fetchKnownBatchIdsForItem(
                wsRef = wsRef,
                itemId = item.id,
                localExisting = linkedBatches.filter { it.itemId == item.id },
            )
            if (2 + batchIds.size <= 450) {
                val batch = db.batch()
                batch.delete(itemRef)
                batch.set(
                    activityRef,
                    mapOf(
                        "workspaceId" to workspaceId,
                        "itemId" to item.id,
                        "itemName" to item.name,
                        "action" to ActivityAction.DELETED.value,
                        "delta" to roundQty3(-item.inStockQty),
                        "resultingQty" to 0.0,
                        "actorUid" to uid,
                        "actorName" to actorName,
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
                batchIds.forEach { batchId ->
                    batch.delete(wsRef.collection("batches").document(batchId))
                }
                batch.commit().await()
            } else {
                var deletedBatches = 0
                try {
                    batchIds.chunked(400).forEach { chunk ->
                        val chunkBatch = db.batch()
                        chunk.forEach { batchId ->
                            chunkBatch.delete(wsRef.collection("batches").document(batchId))
                        }
                        chunkBatch.commit().await()
                        deletedBatches += chunk.size
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    throw IllegalStateException(
                        "Failed while removing linked batches ($deletedBatches of ${batchIds.size} deleted): ${e.localizedMessage ?: "Write failed"}",
                        e,
                    )
                }
                val batch = db.batch()
                batch.delete(itemRef)
                batch.set(
                    activityRef,
                    mapOf(
                        "workspaceId" to workspaceId,
                        "itemId" to item.id,
                        "itemName" to item.name,
                        "action" to ActivityAction.DELETED.value,
                        "delta" to roundQty3(-item.inStockQty),
                        "resultingQty" to 0.0,
                        "actorUid" to uid,
                        "actorName" to actorName,
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, itemRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteItems(
        workspaceId: String,
        items: List<InventoryItem>,
        linkedBatches: List<StockBatch> = emptyList(),
    ): Result<Int> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val validItems = items.filter { it.id.isNotBlank() }
        if (validItems.isEmpty()) return Result.success(0)

        val actorName = currentActorName()
        val wsRef = db.collection("workspaces").document(workspaceId)
        val itemIds = validItems.map { it.id }.toSet()
        val batchIdsToDelete = fetchKnownBatchIdsForItems(
            wsRef = wsRef,
            itemIds = itemIds,
            localExisting = linkedBatches,
        )
        val totalAtomicOps = (validItems.size * 2) + batchIdsToDelete.size

        return try {
            if (totalAtomicOps <= 450) {
                val batch = db.batch()
                for (item in validItems) {
                    batch.delete(wsRef.collection("items").document(item.id))
                    val activityRef = wsRef.collection("activity").document()
                    batch.set(
                        activityRef,
                        mapOf(
                            "workspaceId" to workspaceId,
                            "itemId" to item.id,
                            "itemName" to item.name.take(80),
                            "action" to ActivityAction.DELETED.value,
                            "delta" to roundQty3(-item.inStockQty),
                            "resultingQty" to 0.0,
                            "actorUid" to uid,
                            "actorName" to actorName,
                            "createdAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
                batchIdsToDelete.forEach { batchId ->
                    batch.delete(wsRef.collection("batches").document(batchId))
                }
                batch.commit().await()
            } else {
                // Delete dependent batch records before deleting items so items never lose batch references without cleanup
                var deletedBatches = 0
                try {
                    batchIdsToDelete.chunked(400).forEach { chunk ->
                        val batch = db.batch()
                        chunk.forEach { batchId ->
                            batch.delete(wsRef.collection("batches").document(batchId))
                        }
                        batch.commit().await()
                        deletedBatches += chunk.size
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    throw IllegalStateException(
                        "Failed while removing linked batches ($deletedBatches of ${batchIdsToDelete.size} deleted): ${e.localizedMessage ?: "Write failed"}",
                        e,
                    )
                }

                var deletedItemsCount = 0
                try {
                    validItems.chunked(200).forEach { chunk ->
                        val batch = db.batch()
                        for (item in chunk) {
                            batch.delete(wsRef.collection("items").document(item.id))
                            val activityRef = wsRef.collection("activity").document()
                            batch.set(
                                activityRef,
                                mapOf(
                                    "workspaceId" to workspaceId,
                                    "itemId" to item.id,
                                    "itemName" to item.name.take(80),
                                    "action" to ActivityAction.DELETED.value,
                                    "delta" to roundQty3(-item.inStockQty),
                                    "resultingQty" to 0.0,
                                    "actorUid" to uid,
                                    "actorName" to actorName,
                                    "createdAt" to FieldValue.serverTimestamp(),
                                ),
                            )
                        }
                        batch.commit().await()
                        deletedItemsCount += chunk.size
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    throw IllegalStateException(
                        "Removed $deletedItemsCount of ${validItems.size} item(s) before error: ${e.localizedMessage ?: "Write failed"}",
                        e,
                    )
                }
            }
            Result.success(validItems.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "workspaces/$workspaceId/items")
            Result.failure(e)
        }
    }

    // --- Physical Stock Counting (Never Overwrites ERP Closing Balance inStockQty) ---

    private class ConcurrentBatchRetryException : Exception()

    private fun isOfflineTransactionError(error: Throwable): Boolean {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        return firestoreError?.code == FirebaseFirestoreException.Code.UNAVAILABLE
    }

    private fun sanitizeLocationList(
        locations: List<LocationCountBreakdown>,
        defaultUom: String,
    ): List<LocationCountBreakdown> = locations
        .filter { it.locationName.trim().isNotBlank() }
        .take(100)
        .map { loc ->
            LocationCountBreakdown(
                locationName = loc.locationName.trim().take(60),
                warehouseId = loc.warehouseId.trim().take(128),
                warehouseName = loc.warehouseName.trim().take(60),
                quantity = roundQty3(loc.quantity.coerceIn(0.0, 100_000_000.0)),
                uom = loc.uom.trim().ifBlank { defaultUom }.take(24),
                packageSummary = loc.packageSummary.trim().take(160),
            )
        }

    private fun locationListToFirestoreMaps(
        locations: List<LocationCountBreakdown>,
    ): List<Map<String, Any>> = locations.map { loc ->
        mapOf(
            "locationName" to loc.locationName,
            "warehouseId" to loc.warehouseId,
            "warehouseName" to loc.warehouseName,
            "quantity" to loc.quantity,
            "uom" to loc.uom,
            "packageSummary" to loc.packageSummary,
        )
    }

    suspend fun savePhysicalCount(
        workspaceId: String,
        item: InventoryItem,
        countedQty: Double?,
        goodCountQty: Double? = null,
        damagedCountQty: Double? = null,
        sessionId: String = "",
        sessionTitle: String = "",
        batchesForItem: List<StockBatch> = emptyList(),
        locationCounts: List<LocationCountBreakdown> = item.locationCounts,
        initialLocationCounts: List<LocationCountBreakdown> = item.locationCounts,
        initialDamagedCountQty: Double? = item.effectiveDamagedCountQty,
        packageSummary: String = "",
        varianceReason: String = "",
        tolerancePct: Double = Workspace.DEFAULT_VARIANCE_TOLERANCE_PCT,
        notes: String = "",
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        require(item.id.isNotBlank()) { "Item ID must not be blank for physical count" }
        val resolvedDamaged = if (countedQty == null) {
            null
        } else {
            roundQty3((damagedCountQty ?: 0.0).coerceIn(0.0, 100_000_000.0))
        }
        val resolvedGood = if (countedQty == null) {
            null
        } else {
            val rawGood = goodCountQty ?: (countedQty - (resolvedDamaged ?: 0.0)).coerceAtLeast(0.0)
            roundQty3(rawGood.coerceIn(0.0, 100_000_000.0))
        }
        val safeCount = if (countedQty == null) {
            null
        } else {
            roundQty3(((resolvedGood ?: 0.0) + (resolvedDamaged ?: 0.0)).coerceIn(0.0, 100_000_000.0))
        }
        val cleanSessionId = sessionId.trim().take(128)
        val cleanSessionTitle = sessionTitle.trim().take(80)
        val cleanUom = item.uom.trim().ifBlank { "pcs" }.take(24)
        val cleanLocations = if (safeCount == null) emptyList() else sanitizeLocationList(locationCounts, cleanUom)
        val cleanInitialLocations = if (safeCount == null) emptyList() else sanitizeLocationList(initialLocationCounts, cleanUom)
        val actorName = currentActorName()
        val wsRef = db.collection("workspaces").document(workspaceId)
        val itemRef = wsRef.collection("items").document(item.id)

        fun applyCountState(
            serverItem: InventoryItem,
            updateItem: (Map<String, Any?>) -> Unit,
            createActivity: (Map<String, Any>) -> Unit,
            createHistory: (Map<String, Any>) -> Unit,
        ) {
            if (safeCount == null) {
                updateItem(
                    mapOf(
                        "physicalCountQty" to null,
                        "goodCountQty" to null,
                        "damagedCountQty" to null,
                        "countSessionId" to serverItem.countSessionId.ifBlank { item.countSessionId }.take(128),
                        "countSessionTitle" to serverItem.countSessionTitle.ifBlank { item.countSessionTitle }.take(80),
                        "packageSummary" to "",
                        "locationCounts" to emptyList<Map<String, Any>>(),
                        "countNotes" to "",
                        "varianceReason" to "",
                        "recountRequired" to false,
                        "recountVerifiedByUid" to "",
                        "recountVerifiedByName" to "",
                        "recountVerifiedAt" to null,
                        "countedByUid" to "",
                        "countedByName" to "",
                        "lastCountedAt" to null,
                        "updatedByUid" to uid,
                        "updatedByName" to actorName,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                return
            }

            val serverCleanLocations = sanitizeLocationList(serverItem.locationCounts, cleanUom)
            val mergedLocations = mergeLocationCountsConcurrent(
                serverLocations = serverCleanLocations,
                incomingLocations = cleanLocations,
                initialLocations = cleanInitialLocations,
                allowFlatFallbackQty = if (cleanLocations.isEmpty() && cleanInitialLocations.isEmpty()) resolvedGood else null,
                fallbackLocationName = serverItem.location.ifBlank { item.location },
                fallbackWarehouseId = serverItem.warehouseId.ifBlank { item.warehouseId },
                fallbackWarehouseName = serverItem.warehouseName.ifBlank { item.warehouseName },
                fallbackUom = cleanUom,
                fallbackPackageSummary = packageSummary.trim().take(160),
            )
            val workerInitialDamaged = roundQty3((initialDamagedCountQty ?: 0.0).coerceIn(0.0, 100_000_000.0))
            val incomingDamaged = resolvedDamaged ?: 0.0
            val workerChangedDamaged = !isZeroQty(incomingDamaged - workerInitialDamaged)
            val finalDamaged = if (workerChangedDamaged || serverItem.damagedCountQty == null) {
                incomingDamaged
            } else {
                roundQty3(serverItem.damagedCountQty.coerceIn(0.0, 100_000_000.0))
            }
            val finalGood = if (mergedLocations.isNotEmpty()) {
                roundQty3(mergedLocations.sumOf { it.quantity }.coerceIn(0.0, 100_000_000.0))
            } else {
                resolvedGood ?: 0.0
            }
            val finalCount = roundQty3((finalGood + finalDamaged).coerceIn(0.0, 100_000_000.0))
            val resolvedPkgSummary = when {
                mergedLocations.any { it.packageSummary.isNotBlank() } -> summarizeLocationPackages(mergedLocations)
                packageSummary.isNotBlank() -> packageSummary.trim().take(300)
                batchesForItem.isNotEmpty() &&
                    isZeroQty(finalCount - roundQty3(batchesForItem.sumOf { it.quantity })) ->
                    summarizeBatchPackages(batchesForItem)
                else -> ""
            }
            val mergedNotes = if (notes.trim().isNotBlank()) {
                notes.trim().take(300)
            } else {
                serverItem.countNotes.trim().take(300)
            }
            val variance = roundQty3(finalCount - serverItem.inStockQty)
            val hasVariance = !isZeroQty(variance)
            val cleanReason = if (hasVariance) {
                varianceReason.trim().ifBlank { serverItem.varianceReason.trim() }.take(80)
            } else {
                ""
            }
            val recountReq = exceedsTolerancePct(
                erpClosingQty = serverItem.inStockQty,
                physicalCountQty = finalCount,
                tolerancePct = tolerancePct,
            )

            updateItem(
                mapOf(
                    "physicalCountQty" to finalCount,
                    "goodCountQty" to finalGood,
                    "damagedCountQty" to finalDamaged,
                    "countSessionId" to cleanSessionId,
                    "countSessionTitle" to cleanSessionTitle,
                    "packageSummary" to resolvedPkgSummary,
                    "locationCounts" to locationListToFirestoreMaps(mergedLocations),
                    "countNotes" to mergedNotes,
                    "varianceReason" to cleanReason,
                    "recountRequired" to recountReq,
                    "recountVerifiedByUid" to "",
                    "recountVerifiedByName" to "",
                    "recountVerifiedAt" to null,
                    "countedByUid" to uid,
                    "countedByName" to actorName,
                    "lastCountedAt" to FieldValue.serverTimestamp(),
                    "updatedByUid" to uid,
                    "updatedByName" to actorName,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )

            val labelName = if (serverItem.sku.isNotBlank()) {
                "${serverItem.name.take(50)} [Count]"
            } else {
                serverItem.name.take(65)
            }
            createActivity(
                mapOf(
                    "workspaceId" to workspaceId,
                    "itemId" to serverItem.id,
                    "itemName" to labelName.take(80),
                    "action" to ActivityAction.EDITED.value,
                    "delta" to roundQty3(variance.coerceIn(-100_000_000.0, 100_000_000.0)),
                    "resultingQty" to finalCount,
                    "actorUid" to uid,
                    "actorName" to actorName,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            createHistory(
                buildCountHistoryDocumentMap(
                    workspaceId = workspaceId,
                    item = serverItem,
                    countedQty = finalCount,
                    goodCountQty = finalGood,
                    damagedCountQty = finalDamaged,
                    sessionId = cleanSessionId,
                    sessionTitle = cleanSessionTitle,
                    batchesForItem = batchesForItem,
                    locationBreakdown = mergedLocations,
                    packageSummary = resolvedPkgSummary,
                    varianceReason = cleanReason,
                    recountRequired = recountReq,
                    notes = mergedNotes,
                    uid = uid,
                    actorName = actorName,
                ),
            )
        }

        return try {
            db.runTransaction { transaction ->
                val serverSnap = transaction.get(itemRef)
                val serverItem = documentToInventoryItem(serverSnap) ?: item
                val activityRef = wsRef.collection("activity").document()
                val historyRef = wsRef.collection("countHistory").document()
                applyCountState(
                    serverItem = serverItem,
                    updateItem = { payload -> transaction.update(itemRef, payload) },
                    createActivity = { activityMap -> transaction.set(activityRef, activityMap) },
                    createHistory = { historyMap -> transaction.set(historyRef, historyMap) },
                )
                Unit
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isOfflineTransactionError(e)) {
                return try {
                    val batch = db.batch()
                    val activityRef = wsRef.collection("activity").document()
                    val historyRef = wsRef.collection("countHistory").document()
                    applyCountState(
                        serverItem = item,
                        updateItem = { payload -> batch.update(itemRef, payload) },
                        createActivity = { activityMap -> batch.set(activityRef, activityMap) },
                        createHistory = { historyMap -> batch.set(historyRef, historyMap) },
                    )
                    batch.commit().await()
                    Result.success(Unit)
                } catch (offlineErr: CancellationException) {
                    throw offlineErr
                } catch (offlineErr: Exception) {
                    handleFirestoreError(offlineErr, OperationType.UPDATE, itemRef.path)
                    Result.failure(offlineErr)
                }
            }
            handleFirestoreError(e, OperationType.UPDATE, itemRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateItemVarianceReason(
        workspaceId: String,
        item: InventoryItem,
        varianceReason: String,
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (item.id.isBlank()) {
            return Result.failure(IllegalArgumentException("Invalid item reference."))
        }
        val cleanReason = if (item.hasVariance) varianceReason.trim().take(80) else ""
        val actorName = currentActorName()
        val itemRef = db.collection("workspaces").document(workspaceId).collection("items").document(item.id)
        return try {
            itemRef.update(
                mapOf(
                    "varianceReason" to cleanReason,
                    "updatedByUid" to uid,
                    "updatedByName" to actorName,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, itemRef.path)
            Result.failure(e)
        }
    }

    suspend fun verifyItemRecount(
        workspaceId: String,
        item: InventoryItem,
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (item.id.isBlank()) {
            return Result.failure(IllegalArgumentException("Invalid item reference."))
        }
        val actorName = currentActorName()
        val wsRef = db.collection("workspaces").document(workspaceId)
        val itemRef = wsRef.collection("items").document(item.id)
        val activityRef = wsRef.collection("activity").document()
        return try {
            val batch = db.batch()
            batch.update(
                itemRef,
                mapOf(
                    "recountRequired" to false,
                    "recountVerifiedByUid" to uid,
                    "recountVerifiedByName" to actorName,
                    "recountVerifiedAt" to FieldValue.serverTimestamp(),
                    "updatedByUid" to uid,
                    "updatedByName" to actorName,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            val labelName = "${item.name.take(48)} [Recount Verified]".take(80)
            batch.set(
                activityRef,
                mapOf(
                    "workspaceId" to workspaceId,
                    "itemId" to item.id,
                    "itemName" to labelName,
                    "action" to ActivityAction.EDITED.value,
                    "delta" to roundQty3((item.countVariance ?: 0.0).coerceIn(-100_000_000.0, 100_000_000.0)),
                    "resultingQty" to roundQty3((item.physicalCountQty ?: 0.0).coerceIn(0.0, 100_000_000.0)),
                    "actorUid" to uid,
                    "actorName" to actorName,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, itemRef.path)
            Result.failure(e)
        }
    }

    suspend fun bulkConfirmItemsZeroCount(
        workspaceId: String,
        sessionId: String,
        sessionTitle: String,
        items: List<InventoryItem>,
    ): Result<Int> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val validItems = items.filter { it.id.isNotBlank() }
        if (validItems.isEmpty()) return Result.success(0)

        val cleanSessionId = sessionId.trim().take(128)
        val cleanSessionTitle = sessionTitle.trim().take(80)
        val actorName = currentActorName()
        val wsRef = db.collection("workspaces").document(workspaceId)
        val bulkNote = "Verified zero (0) in Audit Check"

        return try {
            // 3 Firestore ops per item (item update + activity + countHistory) -> 120 items <= 500 batch limit
            var confirmedCount = 0
            validItems.chunked(120).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { item ->
                    val itemRef = wsRef.collection("items").document(item.id)
                    val variance = roundQty3(0.0 - item.inStockQty)
                    val hasVariance = !isZeroQty(variance)
                    val varianceReason = if (hasVariance) "Other (See Note)" else ""

                    batch.update(
                        itemRef,
                        mapOf(
                            "physicalCountQty" to 0.0,
                            "goodCountQty" to 0.0,
                            "damagedCountQty" to 0.0,
                            "countSessionId" to cleanSessionId,
                            "countSessionTitle" to cleanSessionTitle,
                            "packageSummary" to "",
                            "locationCounts" to emptyList<Map<String, Any>>(),
                            "countNotes" to bulkNote,
                            "varianceReason" to varianceReason,
                            "recountRequired" to false,
                            "recountVerifiedByUid" to "",
                            "recountVerifiedByName" to "",
                            "recountVerifiedAt" to null,
                            "countedByUid" to uid,
                            "countedByName" to actorName,
                            "lastCountedAt" to FieldValue.serverTimestamp(),
                            "updatedByUid" to uid,
                            "updatedByName" to actorName,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )

                    val labelName = if (item.sku.isNotBlank()) {
                        "${item.name.take(48)} [Zero Confirm]"
                    } else {
                        "${item.name.take(52)} [Zero]"
                    }
                    batch.set(
                        wsRef.collection("activity").document(),
                        mapOf(
                            "workspaceId" to workspaceId,
                            "itemId" to item.id,
                            "itemName" to labelName.take(80),
                            "action" to ActivityAction.EDITED.value,
                            "delta" to roundQty3(variance.coerceIn(-100_000_000.0, 100_000_000.0)),
                            "resultingQty" to 0.0,
                            "actorUid" to uid,
                            "actorName" to actorName,
                            "createdAt" to FieldValue.serverTimestamp(),
                        ),
                    )

                    batch.set(
                        wsRef.collection("countHistory").document(),
                        buildCountHistoryDocumentMap(
                            workspaceId = workspaceId,
                            item = item,
                            countedQty = 0.0,
                            goodCountQty = 0.0,
                            damagedCountQty = 0.0,
                            sessionId = cleanSessionId,
                            sessionTitle = cleanSessionTitle,
                            batchesForItem = emptyList(),
                            locationBreakdown = emptyList(),
                            packageSummary = "",
                            varianceReason = varianceReason,
                            recountRequired = false,
                            notes = bulkNote,
                            uid = uid,
                            actorName = actorName,
                        ),
                    )
                }
                try {
                    batch.commit().await()
                    confirmedCount += chunk.size
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (confirmedCount > 0) {
                        throw IllegalStateException(
                            "Confirmed $confirmedCount of ${validItems.size} item(s) as zero before error: ${e.localizedMessage ?: "Write failed"}",
                            e,
                        )
                    }
                    throw e
                }
            }
            Result.success(validItems.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "workspaces/$workspaceId/items")
            Result.failure(e)
        }
    }

    // --- Real-Time Team Chat & Item Tagging ---

    suspend fun sendTeamMessage(
        workspaceId: String,
        text: String,
        tag: MessageTagPriority = MessageTagPriority.NOTE,
        taggedItems: List<InventoryItem> = emptyList(),
    ): Result<String> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanText = text.trim().take(1000)
        val cleanTagged = taggedItems
            .filter { it.id.isNotBlank() }
            .distinctBy { it.id }
            .take(20)
        if (cleanText.isEmpty() && cleanTagged.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter a message or tag at least one SKU."))
        }
        val actorName = currentActorName()
        val wsRef = db.collection("workspaces").document(workspaceId)
        val msgRef = wsRef.collection("messages").document()

        val taggedMaps = cleanTagged.map { item ->
            mapOf(
                "itemId" to item.id.trim().take(128),
                "sku" to item.sku.trim().uppercase().take(32),
                "itemName" to item.name.trim().ifBlank { "Unnamed SKU" }.take(80),
                "uom" to item.uom.trim().ifBlank { "pcs" }.take(24),
                "erpClosingBalance" to roundQty3(item.inStockQty.coerceIn(0.0, 100_000_000.0)),
                "physicalCountQty" to item.physicalCountQty?.let { roundQty3(it.coerceIn(0.0, 100_000_000.0)) },
            )
        }

        return try {
            msgRef.set(
                mapOf(
                    "workspaceId" to workspaceId,
                    "senderUid" to uid,
                    "senderName" to actorName,
                    "text" to cleanText,
                    "tag" to tag.label,
                    "taggedItems" to taggedMaps,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            Result.success(msgRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, msgRef.path)
            Result.failure(e)
        }
    }

    suspend fun shareScanMessage(
        workspaceId: String,
        scanTitle: String,
        pages: List<CompressedScanPage>,
        attachedScanItems: List<SharedScanItemRef>,
        blindCountMode: Boolean,
        noteText: String = "",
        tag: MessageTagPriority = MessageTagPriority.NOTE,
    ): Result<String> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (workspaceId.isBlank()) {
            return Result.failure(IllegalArgumentException("Select a workspace before sharing in Team Chat."))
        }
        val cleanPages = pages.take(SharedScanUtils.MAX_SHARED_SCAN_PAGES)
        if (cleanPages.isEmpty()) {
            return Result.failure(IllegalArgumentException("Select at least one scan page to share."))
        }
        if (pages.size > SharedScanUtils.MAX_SHARED_SCAN_PAGES) {
            return Result.failure(IllegalArgumentException("Up to ${SharedScanUtils.MAX_SHARED_SCAN_PAGES} scan pages can be shared at once."))
        }
        if (cleanPages.any { it.jpegBytes.isEmpty() || it.jpegBytes.size >= SharedScanUtils.MAX_SHARED_SCAN_PAGE_BYTES }) {
            return Result.failure(IllegalArgumentException("A compressed scan page exceeded 700 KB and cannot be shared."))
        }

        val actorName = currentActorName()
        val cleanTitle = scanTitle.trim().ifBlank { "Shared Scan" }.take(120)
        val cleanText = noteText.trim().take(1000)
        val expireAt = Timestamp(
            Date(System.currentTimeMillis() + TimeUnit.DAYS.toMillis(SharedScanUtils.SHARED_SCAN_TTL_DAYS)),
        )
        val attachedMaps = attachedScanItems
            .take(SharedScanUtils.MAX_ATTACHED_SCAN_REFS)
            .map { ref ->
                mapOf(
                    "itemId" to ref.itemId.trim().take(128),
                    "sku" to ref.sku.trim().uppercase().take(32),
                    "itemName" to ref.itemName.trim().ifBlank { "Item" }.take(120),
                    "qty" to ref.qty.trim().take(32),
                    "uom" to ref.uom.trim().take(24),
                    "warehouseName" to ref.warehouseName.trim().take(60),
                    "batchNumber" to ref.batchNumber.trim().take(64),
                    "expiryDate" to ref.expiryDate.trim().take(32),
                )
            }
        val safeTaggedMaps = SharedScanUtils.filterTaggedMapsForBlindMode(
            taggedMaps = emptyList(),
            blindCountMode = blindCountMode,
        )

        val wsRef = db.collection("workspaces").document(workspaceId)
        val msgRef = wsRef.collection("messages").document()
        val batch = db.batch()
        batch.set(
            msgRef,
            mapOf(
                "workspaceId" to workspaceId,
                "senderUid" to uid,
                "senderName" to actorName,
                "text" to cleanText,
                "tag" to tag.label,
                "taggedItems" to safeTaggedMaps,
                "scanTitle" to cleanTitle,
                "scanPageCount" to cleanPages.size,
                "attachedScanItems" to attachedMaps,
                "expireAt" to expireAt,
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
        cleanPages.forEachIndexed { index, page ->
            val pageRef = msgRef.collection("scanPages").document(index.toString())
            batch.set(
                pageRef,
                mapOf(
                    "bytes" to Blob.fromBytes(page.jpegBytes),
                    "contentType" to "image/jpeg",
                    "width" to page.width.coerceIn(1, 4096),
                    "height" to page.height.coerceIn(1, 4096),
                    "expireAt" to expireAt,
                ),
            )
        }

        return try {
            batch.commit().await()
            Result.success(msgRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, msgRef.path)
            Result.failure(e)
        }
    }

    suspend fun fetchSharedScanPage(
        workspaceId: String,
        messageId: String,
        pageIndex: Int,
    ): Result<SharedScanPage> {
        try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (workspaceId.isBlank() || messageId.isBlank() || pageIndex < 0) {
            return Result.failure(IllegalArgumentException("Invalid scan page reference."))
        }
        val pageRef = db.collection("workspaces")
            .document(workspaceId)
            .collection("messages")
            .document(messageId)
            .collection("scanPages")
            .document(pageIndex.toString())
        return try {
            val snap = pageRef.get().await()
            if (!snap.exists()) {
                return Result.failure(NoSuchElementException("Scan page ${pageIndex + 1} was not found or has expired."))
            }
            val bytesBlob = snap.getBlob("bytes")
            val rawBytes = bytesBlob?.toBytes()
            if (rawBytes == null || rawBytes.isEmpty()) {
                return Result.failure(IllegalStateException("Scan page ${pageIndex + 1} image data is missing."))
            }
            Result.success(
                SharedScanPage(
                    id = snap.id,
                    bytes = bytesBlob,
                    contentType = snap.getString("contentType") ?: "image/jpeg",
                    width = (snap.getLong("width") ?: 0L).toInt(),
                    height = (snap.getLong("height") ?: 0L).toInt(),
                    expireAt = snap.getTimestamp("expireAt"),
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, pageRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteTeamMessage(
        workspaceId: String,
        messageId: String,
        scanPageCount: Int = 0,
    ): Result<Unit> {
        try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (workspaceId.isBlank() || messageId.isBlank()) {
            return Result.failure(IllegalArgumentException("Invalid chat message reference."))
        }
        val msgRef = db.collection("workspaces")
            .document(workspaceId)
            .collection("messages")
            .document(messageId)
        return try {
            val pagesToDelete = scanPageCount.coerceIn(0, SharedScanUtils.MAX_SHARED_SCAN_PAGES)
            val batch = db.batch()
            for (pageIndex in 0 until pagesToDelete) {
                batch.delete(msgRef.collection("scanPages").document(pageIndex.toString()))
            }
            batch.delete(msgRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, msgRef.path)
            Result.failure(e)
        }
    }

    /**
     * Silent, small-batch cleanup of expired shared-scan messages (`expireAt < now`) for
     * Workspace Owners and Supervisors. Workers never call this and failures never surface in UI.
     */
    suspend fun cleanupExpiredSharedScans(
        workspace: Workspace,
        nowMillis: Long = System.currentTimeMillis(),
        maxMessages: Int = SharedScanUtils.MAX_EXPIRED_CLEANUP_MESSAGES,
    ): Int {
        val uid = auth.currentUser?.uid ?: return 0
        if (workspace.id.isBlank() ||
            uid !in workspace.memberUids ||
            workspace.isMemberBlocked(uid) ||
            !workspace.isSupervisorOrOwner(uid)
        ) {
            return 0
        }
        val safeMax = maxMessages.coerceIn(1, SharedScanUtils.MAX_EXPIRED_CLEANUP_MESSAGES)
        val nowTimestamp = Timestamp(Date(nowMillis))
        val wsRef = db.collection("workspaces").document(workspace.id)
        return try {
            val expiredSnap = wsRef.collection("messages")
                .whereLessThan("expireAt", nowTimestamp)
                .limit(safeMax.toLong())
                .get()
                .await()
            val candidates = expiredSnap.documents.mapNotNull { doc -> documentToTeamMessage(doc) }
            val expiredMessages = SharedScanUtils.selectExpiredMessagesForCleanup(
                messages = candidates,
                nowMillis = nowMillis,
                maxMessages = safeMax,
            )
            if (expiredMessages.isEmpty()) return 0

            var deletedCount = 0
            for (chunk in expiredMessages.chunked(4)) {
                val batch = db.batch()
                for (msg in chunk) {
                    val msgRef = wsRef.collection("messages").document(msg.id)
                    val pageDocs = try {
                        msgRef.collection("scanPages").get().await().documents
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        emptyList()
                    }
                    for (pageDoc in pageDocs) {
                        val pageExpireAt = pageDoc.getTimestamp("expireAt")?.toDate()?.time
                        if (msg.senderUid == uid || (pageExpireAt != null && pageExpireAt < nowMillis)) {
                            batch.delete(pageDoc.reference)
                        }
                    }
                    batch.delete(msgRef)
                }
                batch.commit().await()
                deletedCount += chunk.size
            }
            deletedCount
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            0
        }
    }

    // --- Chemical / Lot / Expiry Batch CRUD ---

    private suspend fun fetchKnownBatchIdsForItem(
        wsRef: com.google.firebase.firestore.DocumentReference,
        itemId: String,
        localExisting: List<StockBatch>,
        extraIds: List<String> = emptyList(),
    ): List<String> {
        val ids = linkedSetOf<String>()
        extraIds.forEach { if (it.isNotBlank()) ids.add(it) }
        localExisting.forEach { if (it.id.isNotBlank()) ids.add(it.id) }
        if (itemId.isNotBlank()) {
            try {
                wsRef.collection("batches")
                    .whereEqualTo("itemId", itemId)
                    .get()
                    .await()
                    .documents
                    .forEach { doc -> if (doc.id.isNotBlank()) ids.add(doc.id) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("InventoryRepository", "Could not fetch existing batches for item $itemId", e)
            }
        }
        return ids.toList()
    }

    private suspend fun fetchKnownBatchIdsForItems(
        wsRef: com.google.firebase.firestore.DocumentReference,
        itemIds: Set<String>,
        localExisting: List<StockBatch>,
    ): List<String> {
        val ids = linkedSetOf<String>()
        localExisting.forEach { if (it.itemId in itemIds && it.id.isNotBlank()) ids.add(it.id) }
        val validItemIds = itemIds.filter { it.isNotBlank() }
        if (validItemIds.isNotEmpty()) {
            validItemIds.chunked(10).forEach { idChunk ->
                try {
                    wsRef.collection("batches")
                        .whereIn("itemId", idChunk)
                        .get()
                        .await()
                        .documents
                        .forEach { doc -> if (doc.id.isNotBlank()) ids.add(doc.id) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("InventoryRepository", "Could not fetch existing batches for ${idChunk.size} items", e)
                }
            }
        }
        return ids.toList()
    }

    suspend fun addBatch(
        workspaceId: String,
        item: InventoryItem,
        batchNumber: String,
        receivedDate: String = StockBatch.todayIsoDate(),
        manufactureDate: String = "",
        expiryDate: String = "",
        quantity: Double,
        uom: String,
        packageSummary: String = "",
        notes: String,
        warehouseId: String = item.warehouseId,
        warehouseName: String = item.warehouseName,
        existingBatchesForItem: List<StockBatch> = emptyList(),
        syncItemPhysicalCount: Boolean = false,
        sessionId: String = "",
        sessionTitle: String = "",
        tolerancePct: Double = Workspace.DEFAULT_VARIANCE_TOLERANCE_PCT,
    ): Result<String> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanBatchNo = batchNumber.trim().take(48)
        val cleanReceived = receivedDate.trim().take(24)
        val cleanMfg = manufactureDate.trim().take(24)
        val cleanExpiry = expiryDate.trim().take(24)
        if (cleanBatchNo.isBlank() || (cleanReceived.isBlank() && cleanExpiry.isBlank())) {
            return Result.failure(
                IllegalArgumentException("Batch No. and either Received Date or Expiry Date are required."),
            )
        }
        val actorName = currentActorName()
        val wsRef = db.collection("workspaces").document(workspaceId)
        val lotRef = wsRef.collection("batches").document()
        val safeQty = roundQty3(quantity.coerceIn(0.0, 100_000_000.0))
        val resolvedWarehouseId = warehouseId.trim().take(128)
        val resolvedWarehouseName = warehouseName.trim().ifBlank { item.warehouseName.trim() }.take(60)
        val cleanUom = uom.trim().ifBlank { item.uom.ifBlank { "pcs" } }.take(24)
        val cleanPkgSummary = packageSummary.trim().take(160)
        val cleanSessionId = sessionId.trim().take(128)
        val cleanSessionTitle = sessionTitle.trim().take(80)

        val lotDocMap = mapOf(
            "workspaceId" to workspaceId,
            "itemId" to item.id,
            "itemName" to item.name.trim().take(80),
            "sku" to item.sku.trim().uppercase().take(32),
            "warehouseId" to resolvedWarehouseId,
            "warehouseName" to resolvedWarehouseName,
            "batchNumber" to cleanBatchNo,
            "receivedDate" to cleanReceived,
            "manufactureDate" to cleanMfg,
            "expiryDate" to cleanExpiry,
            "quantity" to safeQty,
            "uom" to cleanUom,
            "packageSummary" to cleanPkgSummary,
            "notes" to notes.trim().take(300),
            "updatedByUid" to uid,
            "updatedByName" to actorName,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        val addedLot = StockBatch(
            id = lotRef.id,
            workspaceId = workspaceId,
            itemId = item.id,
            itemName = item.name.trim().take(80),
            sku = item.sku.trim().uppercase().take(32),
            warehouseId = resolvedWarehouseId,
            warehouseName = resolvedWarehouseName,
            batchNumber = cleanBatchNo,
            receivedDate = cleanReceived,
            manufactureDate = cleanMfg,
            expiryDate = cleanExpiry,
            quantity = safeQty,
            uom = cleanUom,
            packageSummary = cleanPkgSummary,
            notes = notes.trim().take(300),
        )

        if (!syncItemPhysicalCount || item.id.isBlank()) {
            return try {
                lotRef.set(lotDocMap).await()
                Result.success(lotRef.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.CREATE, lotRef.path)
                Result.failure(e)
            }
        }

        val itemRef = wsRef.collection("items").document(item.id)
        var expectedUpdatedAt = item.updatedAt

        for (attempt in 0..2) {
            val knownBatchIds = fetchKnownBatchIdsForItem(
                wsRef = wsRef,
                itemId = item.id,
                localExisting = existingBatchesForItem,
            )
            try {
                db.runTransaction { transaction ->
                    val itemSnap = transaction.get(itemRef)
                    val serverItem = documentToInventoryItem(itemSnap) ?: item
                    val serverBatches = knownBatchIds.mapNotNull { bId ->
                        documentToStockBatch(transaction.get(wsRef.collection("batches").document(bId)))
                    }
                    val serverBatchSum = roundQty3(serverBatches.sumOf { it.quantity }.coerceIn(0.0, 100_000_000.0))
                    val serverPhysical = serverItem.physicalCountQty
                    if (attempt < 2 &&
                        serverItem.updatedAt != expectedUpdatedAt &&
                        serverItem.updatedByUid != uid &&
                        serverPhysical != null &&
                        !isZeroQty(serverBatchSum - serverPhysical)
                    ) {
                        expectedUpdatedAt = serverItem.updatedAt
                        throw ConcurrentBatchRetryException()
                    }

                    val resultingBatches = serverBatches.filter { it.id != lotRef.id } + addedLot
                    val totalCount = roundQty3(resultingBatches.sumOf { it.quantity }.coerceIn(0.0, 100_000_000.0))
                    val preservedDamaged = roundQty3((serverItem.damagedCountQty ?: 0.0).coerceIn(0.0, totalCount))
                    val derivedGood = roundQty3((totalCount - preservedDamaged).coerceAtLeast(0.0))
                    val batchPkgSummary = summarizeBatchPackages(resultingBatches)
                    val variance = roundQty3(totalCount - serverItem.inStockQty)
                    val keptReason = if (!isZeroQty(variance)) serverItem.varianceReason.trim().take(80) else ""
                    val recountReq = exceedsTolerancePct(serverItem.inStockQty, totalCount, tolerancePct)
                    val historyRef = wsRef.collection("countHistory").document()

                    transaction.set(lotRef, lotDocMap)
                    transaction.update(
                        itemRef,
                        mapOf(
                            "physicalCountQty" to totalCount,
                            "goodCountQty" to derivedGood,
                            "damagedCountQty" to preservedDamaged,
                            "countSessionId" to cleanSessionId,
                            "countSessionTitle" to cleanSessionTitle,
                            "packageSummary" to batchPkgSummary,
                            "varianceReason" to keptReason,
                            "recountRequired" to recountReq,
                            "recountVerifiedByUid" to "",
                            "recountVerifiedByName" to "",
                            "recountVerifiedAt" to null,
                            "countedByUid" to uid,
                            "countedByName" to actorName,
                            "lastCountedAt" to FieldValue.serverTimestamp(),
                            "updatedByUid" to uid,
                            "updatedByName" to actorName,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                    transaction.set(
                        historyRef,
                        buildCountHistoryDocumentMap(
                            workspaceId = workspaceId,
                            item = serverItem,
                            countedQty = totalCount,
                            goodCountQty = derivedGood,
                            damagedCountQty = preservedDamaged,
                            sessionId = cleanSessionId,
                            sessionTitle = cleanSessionTitle,
                            batchesForItem = resultingBatches,
                            locationBreakdown = serverItem.locationCounts,
                            packageSummary = batchPkgSummary,
                            varianceReason = keptReason,
                            recountRequired = recountReq,
                            notes = "Auto-summed after adding lot $cleanBatchNo",
                            uid = uid,
                            actorName = actorName,
                        ),
                    )
                    Unit
                }.await()
                return Result.success(lotRef.id)
            } catch (_: ConcurrentBatchRetryException) {
                continue
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isOfflineTransactionError(e)) {
                    return try {
                        val resultingBatches = existingBatchesForItem.filter { it.id != lotRef.id } + addedLot
                        val totalCount = roundQty3(resultingBatches.sumOf { it.quantity }.coerceIn(0.0, 100_000_000.0))
                        val preservedDamaged = roundQty3((item.damagedCountQty ?: 0.0).coerceIn(0.0, totalCount))
                        val derivedGood = roundQty3((totalCount - preservedDamaged).coerceAtLeast(0.0))
                        val batchPkgSummary = summarizeBatchPackages(resultingBatches)
                        val variance = roundQty3(totalCount - item.inStockQty)
                        val keptReason = if (!isZeroQty(variance)) item.varianceReason.trim().take(80) else ""
                        val recountReq = exceedsTolerancePct(item.inStockQty, totalCount, tolerancePct)
                        val writeBatch = db.batch()
                        writeBatch.set(lotRef, lotDocMap)
                        writeBatch.update(
                            itemRef,
                            mapOf(
                                "physicalCountQty" to totalCount,
                                "goodCountQty" to derivedGood,
                                "damagedCountQty" to preservedDamaged,
                                "countSessionId" to cleanSessionId,
                                "countSessionTitle" to cleanSessionTitle,
                                "packageSummary" to batchPkgSummary,
                                "varianceReason" to keptReason,
                                "recountRequired" to recountReq,
                                "recountVerifiedByUid" to "",
                                "recountVerifiedByName" to "",
                                "recountVerifiedAt" to null,
                                "countedByUid" to uid,
                                "countedByName" to actorName,
                                "lastCountedAt" to FieldValue.serverTimestamp(),
                                "updatedByUid" to uid,
                                "updatedByName" to actorName,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                        appendCountHistorySnapshot(
                            writeBatch = writeBatch,
                            wsRef = wsRef,
                            workspaceId = workspaceId,
                            item = item,
                            countedQty = totalCount,
                            goodCountQty = derivedGood,
                            damagedCountQty = preservedDamaged,
                            sessionId = cleanSessionId,
                            sessionTitle = cleanSessionTitle,
                            batchesForItem = resultingBatches,
                            locationBreakdown = item.locationCounts,
                            packageSummary = batchPkgSummary,
                            varianceReason = keptReason,
                            recountRequired = recountReq,
                            notes = "Auto-summed after adding lot $cleanBatchNo",
                            uid = uid,
                            actorName = actorName,
                        )
                        writeBatch.commit().await()
                        return Result.success(lotRef.id)
                    } catch (offlineErr: CancellationException) {
                        throw offlineErr
                    } catch (offlineErr: Exception) {
                        handleFirestoreError(offlineErr, OperationType.CREATE, lotRef.path)
                        return Result.failure(offlineErr)
                    }
                }
                handleFirestoreError(e, OperationType.CREATE, lotRef.path)
                return Result.failure(e)
            }
        }
        return Result.failure(IllegalStateException("Concurrent update conflict while adding batch. Please retry."))
    }

    suspend fun updateBatch(
        batch: StockBatch,
        existingBatchesForItem: List<StockBatch> = emptyList(),
        syncItemPhysicalCount: Boolean = false,
        item: InventoryItem? = null,
        sessionId: String = "",
        sessionTitle: String = "",
        tolerancePct: Double = Workspace.DEFAULT_VARIANCE_TOLERANCE_PCT,
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        require(batch.id.isNotBlank()) { "Batch ID must not be blank for update" }
        val cleanBatchNo = batch.batchNumber.trim().take(48)
        val cleanReceived = batch.receivedDate.trim().take(24)
        val cleanMfg = batch.manufactureDate.trim().take(24)
        val cleanExpiry = batch.expiryDate.trim().take(24)
        if (cleanBatchNo.isBlank() || (cleanReceived.isBlank() && cleanExpiry.isBlank())) {
            return Result.failure(
                IllegalArgumentException("Batch No. and either Received Date or Expiry Date are required."),
            )
        }
        val actorName = currentActorName()
        val wsRef = db.collection("workspaces").document(batch.workspaceId)
        val lotRef = wsRef.collection("batches").document(batch.id)
        val safeQty = roundQty3(batch.quantity.coerceIn(0.0, 100_000_000.0))
        val cleanPkgSummary = batch.packageSummary.trim().take(160)
        val cleanSessionId = sessionId.trim().take(128)
        val cleanSessionTitle = sessionTitle.trim().take(80)

        val lotUpdateMap = mapOf(
            "itemName" to batch.itemName.trim().take(80),
            "sku" to batch.sku.trim().uppercase().take(32),
            "warehouseId" to batch.warehouseId.trim().take(128),
            "warehouseName" to batch.warehouseName.trim().take(60),
            "batchNumber" to cleanBatchNo,
            "receivedDate" to cleanReceived,
            "manufactureDate" to cleanMfg,
            "expiryDate" to cleanExpiry,
            "quantity" to safeQty,
            "uom" to batch.uom.trim().ifBlank { "pcs" }.take(24),
            "packageSummary" to cleanPkgSummary,
            "notes" to batch.notes.trim().take(300),
            "updatedByUid" to uid,
            "updatedByName" to actorName,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        val updatedLot = batch.copy(
            batchNumber = cleanBatchNo,
            receivedDate = cleanReceived,
            manufactureDate = cleanMfg,
            expiryDate = cleanExpiry,
            quantity = safeQty,
            packageSummary = cleanPkgSummary,
        )

        if (!syncItemPhysicalCount || batch.itemId.isBlank()) {
            return try {
                lotRef.update(lotUpdateMap).await()
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.UPDATE, lotRef.path)
                Result.failure(e)
            }
        }

        val itemRef = wsRef.collection("items").document(batch.itemId)
        var expectedUpdatedAt = item?.updatedAt

        for (attempt in 0..2) {
            val knownBatchIds = fetchKnownBatchIdsForItem(
                wsRef = wsRef,
                itemId = batch.itemId,
                localExisting = existingBatchesForItem,
                extraIds = listOf(batch.id),
            )
            try {
                db.runTransaction { transaction ->
                    val itemSnap = transaction.get(itemRef)
                    val serverItem = documentToInventoryItem(itemSnap) ?: item
                    val serverBatches = knownBatchIds.mapNotNull { bId ->
                        documentToStockBatch(transaction.get(wsRef.collection("batches").document(bId)))
                    }
                    val serverBatchSum = roundQty3(serverBatches.sumOf { it.quantity }.coerceIn(0.0, 100_000_000.0))
                    val serverPhysical = serverItem?.physicalCountQty
                    if (attempt < 2 &&
                        serverItem != null &&
                        (expectedUpdatedAt == null || (serverItem.updatedAt != expectedUpdatedAt && serverItem.updatedByUid != uid)) &&
                        serverPhysical != null &&
                        serverItem.locationCounts.isEmpty() &&
                        !isZeroQty(serverBatchSum - serverPhysical)
                    ) {
                        expectedUpdatedAt = serverItem.updatedAt
                        throw ConcurrentBatchRetryException()
                    }

                    val resultingBatches = serverBatches.filter { it.id != batch.id } + updatedLot
                    val totalCount = roundQty3(resultingBatches.sumOf { it.quantity }.coerceIn(0.0, 100_000_000.0))
                    val preservedDamaged = roundQty3((serverItem?.damagedCountQty ?: 0.0).coerceIn(0.0, totalCount))
                    val derivedGood = roundQty3((totalCount - preservedDamaged).coerceAtLeast(0.0))
                    val batchPkgSummary = summarizeBatchPackages(resultingBatches)
                    val variance = serverItem?.let { roundQty3(totalCount - it.inStockQty) } ?: 0.0
                    val keptReason = if (serverItem != null && !isZeroQty(variance)) serverItem.varianceReason.trim().take(80) else ""
                    val recountReq = serverItem?.let { exceedsTolerancePct(it.inStockQty, totalCount, tolerancePct) } ?: false
                    val historyRef = wsRef.collection("countHistory").document()

                    transaction.update(lotRef, lotUpdateMap)
                    transaction.update(
                        itemRef,
                        mapOf(
                            "physicalCountQty" to totalCount,
                            "goodCountQty" to derivedGood,
                            "damagedCountQty" to preservedDamaged,
                            "countSessionId" to cleanSessionId,
                            "countSessionTitle" to cleanSessionTitle,
                            "packageSummary" to batchPkgSummary,
                            "varianceReason" to keptReason,
                            "recountRequired" to recountReq,
                            "recountVerifiedByUid" to "",
                            "recountVerifiedByName" to "",
                            "recountVerifiedAt" to null,
                            "countedByUid" to uid,
                            "countedByName" to actorName,
                            "lastCountedAt" to FieldValue.serverTimestamp(),
                            "updatedByUid" to uid,
                            "updatedByName" to actorName,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                    if (serverItem != null) {
                        transaction.set(
                            historyRef,
                            buildCountHistoryDocumentMap(
                                workspaceId = batch.workspaceId,
                                item = serverItem,
                                countedQty = totalCount,
                                goodCountQty = derivedGood,
                                damagedCountQty = preservedDamaged,
                                sessionId = cleanSessionId,
                                sessionTitle = cleanSessionTitle,
                                batchesForItem = resultingBatches,
                                locationBreakdown = serverItem.locationCounts,
                                packageSummary = batchPkgSummary,
                                varianceReason = keptReason,
                                recountRequired = recountReq,
                                notes = "Auto-summed after updating lot $cleanBatchNo",
                                uid = uid,
                                actorName = actorName,
                            ),
                        )
                    }
                    Unit
                }.await()
                return Result.success(Unit)
            } catch (_: ConcurrentBatchRetryException) {
                continue
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isOfflineTransactionError(e)) {
                    return try {
                        val resultingBatches = existingBatchesForItem.filter { it.id != batch.id } + updatedLot
                        val totalCount = roundQty3(resultingBatches.sumOf { it.quantity }.coerceIn(0.0, 100_000_000.0))
                        val preservedDamaged = roundQty3((item?.damagedCountQty ?: 0.0).coerceIn(0.0, totalCount))
                        val derivedGood = roundQty3((totalCount - preservedDamaged).coerceAtLeast(0.0))
                        val batchPkgSummary = summarizeBatchPackages(resultingBatches)
                        val variance = item?.let { roundQty3(totalCount - it.inStockQty) } ?: 0.0
                        val keptReason = if (item != null && !isZeroQty(variance)) item.varianceReason.trim().take(80) else ""
                        val recountReq = item?.let { exceedsTolerancePct(it.inStockQty, totalCount, tolerancePct) } ?: false
                        val writeBatch = db.batch()
                        writeBatch.update(lotRef, lotUpdateMap)
                        writeBatch.update(
                            itemRef,
                            mapOf(
                                "physicalCountQty" to totalCount,
                                "goodCountQty" to derivedGood,
                                "damagedCountQty" to preservedDamaged,
                                "countSessionId" to cleanSessionId,
                                "countSessionTitle" to cleanSessionTitle,
                                "packageSummary" to batchPkgSummary,
                                "varianceReason" to keptReason,
                                "recountRequired" to recountReq,
                                "recountVerifiedByUid" to "",
                                "recountVerifiedByName" to "",
                                "recountVerifiedAt" to null,
                                "countedByUid" to uid,
                                "countedByName" to actorName,
                                "lastCountedAt" to FieldValue.serverTimestamp(),
                                "updatedByUid" to uid,
                                "updatedByName" to actorName,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                        if (item != null) {
                            appendCountHistorySnapshot(
                                writeBatch = writeBatch,
                                wsRef = wsRef,
                                workspaceId = batch.workspaceId,
                                item = item,
                                countedQty = totalCount,
                                goodCountQty = derivedGood,
                                damagedCountQty = preservedDamaged,
                                sessionId = cleanSessionId,
                                sessionTitle = cleanSessionTitle,
                                batchesForItem = resultingBatches,
                                locationBreakdown = item.locationCounts,
                                packageSummary = batchPkgSummary,
                                varianceReason = keptReason,
                                recountRequired = recountReq,
                                notes = "Auto-summed after updating lot $cleanBatchNo",
                                uid = uid,
                                actorName = actorName,
                            )
                        }
                        writeBatch.commit().await()
                        return Result.success(Unit)
                    } catch (offlineErr: CancellationException) {
                        throw offlineErr
                    } catch (offlineErr: Exception) {
                        handleFirestoreError(offlineErr, OperationType.UPDATE, lotRef.path)
                        return Result.failure(offlineErr)
                    }
                }
                handleFirestoreError(e, OperationType.UPDATE, lotRef.path)
                return Result.failure(e)
            }
        }
        return Result.failure(IllegalStateException("Concurrent update conflict while updating batch. Please retry."))
    }

    suspend fun deleteBatch(
        workspaceId: String,
        batch: StockBatch,
        existingBatchesForItem: List<StockBatch> = emptyList(),
        syncItemPhysicalCount: Boolean = false,
        item: InventoryItem? = null,
        sessionId: String = "",
        sessionTitle: String = "",
        tolerancePct: Double = Workspace.DEFAULT_VARIANCE_TOLERANCE_PCT,
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val actorName = currentActorName()
        val wsRef = db.collection("workspaces").document(workspaceId)
        val lotRef = wsRef.collection("batches").document(batch.id)
        val cleanSessionId = sessionId.trim().take(128)
        val cleanSessionTitle = sessionTitle.trim().take(80)

        if (!syncItemPhysicalCount || batch.itemId.isBlank()) {
            return try {
                lotRef.delete().await()
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.DELETE, lotRef.path)
                Result.failure(e)
            }
        }

        val itemRef = wsRef.collection("items").document(batch.itemId)
        var expectedUpdatedAt = item?.updatedAt

        for (attempt in 0..2) {
            val knownBatchIds = fetchKnownBatchIdsForItem(
                wsRef = wsRef,
                itemId = batch.itemId,
                localExisting = existingBatchesForItem,
                extraIds = listOf(batch.id),
            )
            try {
                db.runTransaction { transaction ->
                    val itemSnap = transaction.get(itemRef)
                    val serverItem = documentToInventoryItem(itemSnap) ?: item
                    val serverBatches = knownBatchIds.mapNotNull { bId ->
                        documentToStockBatch(transaction.get(wsRef.collection("batches").document(bId)))
                    }
                    val serverBatchSum = roundQty3(serverBatches.sumOf { it.quantity }.coerceIn(0.0, 100_000_000.0))
                    val serverPhysical = serverItem?.physicalCountQty
                    if (attempt < 2 &&
                        serverItem != null &&
                        (expectedUpdatedAt == null || (serverItem.updatedAt != expectedUpdatedAt && serverItem.updatedByUid != uid)) &&
                        serverPhysical != null &&
                        serverItem.locationCounts.isEmpty() &&
                        !isZeroQty(serverBatchSum - serverPhysical)
                    ) {
                        expectedUpdatedAt = serverItem.updatedAt
                        throw ConcurrentBatchRetryException()
                    }

                    val remaining = serverBatches.filter { it.id != batch.id }
                    val locationFallback = serverItem?.locationCounts.orEmpty()
                    val newCount: Double? = when {
                        remaining.isNotEmpty() -> roundQty3(remaining.sumOf { it.quantity }.coerceIn(0.0, 100_000_000.0))
                        locationFallback.isNotEmpty() -> roundQty3(locationFallback.sumOf { it.quantity }.coerceIn(0.0, 100_000_000.0))
                        else -> null
                    }
                    val newDamaged: Double? = newCount?.let {
                        roundQty3((serverItem?.damagedCountQty ?: 0.0).coerceIn(0.0, it))
                    }
                    val newGood: Double? = newCount?.let {
                        roundQty3((it - (newDamaged ?: 0.0)).coerceAtLeast(0.0))
                    }
                    val resultingPkgSummary = when {
                        remaining.isNotEmpty() -> summarizeBatchPackages(remaining)
                        locationFallback.isNotEmpty() -> summarizeLocationPackages(locationFallback)
                        else -> ""
                    }
                    val variance = if (newCount != null && serverItem != null) roundQty3(newCount - serverItem.inStockQty) else 0.0
                    val keptReason = if (newCount != null && serverItem != null && !isZeroQty(variance)) {
                        serverItem.varianceReason.trim().take(80)
                    } else {
                        ""
                    }
                    val recountReq = if (newCount != null && serverItem != null) {
                        exceedsTolerancePct(serverItem.inStockQty, newCount, tolerancePct)
                    } else {
                        false
                    }
                    val historyRef = wsRef.collection("countHistory").document()

                    transaction.delete(lotRef)
                    transaction.update(
                        itemRef,
                        mapOf(
                            "physicalCountQty" to newCount,
                            "goodCountQty" to newGood,
                            "damagedCountQty" to newDamaged,
                            "countSessionId" to cleanSessionId,
                            "countSessionTitle" to cleanSessionTitle,
                            "packageSummary" to resultingPkgSummary,
                            "varianceReason" to keptReason,
                            "recountRequired" to recountReq,
                            "recountVerifiedByUid" to "",
                            "recountVerifiedByName" to "",
                            "recountVerifiedAt" to null,
                            "countedByUid" to if (newCount != null) uid else "",
                            "countedByName" to if (newCount != null) actorName else "",
                            "lastCountedAt" to if (newCount != null) FieldValue.serverTimestamp() else null,
                            "updatedByUid" to uid,
                            "updatedByName" to actorName,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                    if (newCount != null && serverItem != null) {
                        transaction.set(
                            historyRef,
                            buildCountHistoryDocumentMap(
                                workspaceId = workspaceId,
                                item = serverItem,
                                countedQty = newCount,
                                goodCountQty = newGood,
                                damagedCountQty = newDamaged,
                                sessionId = cleanSessionId,
                                sessionTitle = cleanSessionTitle,
                                batchesForItem = remaining,
                                locationBreakdown = locationFallback,
                                packageSummary = resultingPkgSummary,
                                varianceReason = keptReason,
                                recountRequired = recountReq,
                                notes = "Auto-summed after removing lot ${batch.batchNumber}",
                                uid = uid,
                                actorName = actorName,
                            ),
                        )
                    }
                    Unit
                }.await()
                return Result.success(Unit)
            } catch (_: ConcurrentBatchRetryException) {
                continue
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isOfflineTransactionError(e)) {
                    return try {
                        val remaining = existingBatchesForItem.filter { it.id != batch.id }
                        val locationFallback = item?.locationCounts.orEmpty()
                        val newCount: Double? = when {
                            remaining.isNotEmpty() -> roundQty3(remaining.sumOf { it.quantity }.coerceIn(0.0, 100_000_000.0))
                            locationFallback.isNotEmpty() -> roundQty3(locationFallback.sumOf { it.quantity }.coerceIn(0.0, 100_000_000.0))
                            else -> null
                        }
                        val newDamaged: Double? = newCount?.let {
                            roundQty3((item?.damagedCountQty ?: 0.0).coerceIn(0.0, it))
                        }
                        val newGood: Double? = newCount?.let {
                            roundQty3((it - (newDamaged ?: 0.0)).coerceAtLeast(0.0))
                        }
                        val resultingPkgSummary = when {
                            remaining.isNotEmpty() -> summarizeBatchPackages(remaining)
                            locationFallback.isNotEmpty() -> summarizeLocationPackages(locationFallback)
                            else -> ""
                        }
                        val variance = if (newCount != null && item != null) roundQty3(newCount - item.inStockQty) else 0.0
                        val keptReason = if (newCount != null && item != null && !isZeroQty(variance)) {
                            item.varianceReason.trim().take(80)
                        } else {
                            ""
                        }
                        val recountReq = if (newCount != null && item != null) {
                            exceedsTolerancePct(item.inStockQty, newCount, tolerancePct)
                        } else {
                            false
                        }
                        val writeBatch = db.batch()
                        writeBatch.delete(lotRef)
                        writeBatch.update(
                            itemRef,
                            mapOf(
                                "physicalCountQty" to newCount,
                                "goodCountQty" to newGood,
                                "damagedCountQty" to newDamaged,
                                "countSessionId" to cleanSessionId,
                                "countSessionTitle" to cleanSessionTitle,
                                "packageSummary" to resultingPkgSummary,
                                "varianceReason" to keptReason,
                                "recountRequired" to recountReq,
                                "recountVerifiedByUid" to "",
                                "recountVerifiedByName" to "",
                                "recountVerifiedAt" to null,
                                "countedByUid" to if (newCount != null) uid else "",
                                "countedByName" to if (newCount != null) actorName else "",
                                "lastCountedAt" to if (newCount != null) FieldValue.serverTimestamp() else null,
                                "updatedByUid" to uid,
                                "updatedByName" to actorName,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                        if (newCount != null && item != null) {
                            appendCountHistorySnapshot(
                                writeBatch = writeBatch,
                                wsRef = wsRef,
                                workspaceId = workspaceId,
                                item = item,
                                countedQty = newCount,
                                goodCountQty = newGood,
                                damagedCountQty = newDamaged,
                                sessionId = cleanSessionId,
                                sessionTitle = cleanSessionTitle,
                                batchesForItem = remaining,
                                locationBreakdown = locationFallback,
                                packageSummary = resultingPkgSummary,
                                varianceReason = keptReason,
                                recountRequired = recountReq,
                                notes = "Auto-summed after removing lot ${batch.batchNumber}",
                                uid = uid,
                                actorName = actorName,
                            )
                        }
                        writeBatch.commit().await()
                        return Result.success(Unit)
                    } catch (offlineErr: CancellationException) {
                        throw offlineErr
                    } catch (offlineErr: Exception) {
                        handleFirestoreError(offlineErr, OperationType.DELETE, lotRef.path)
                        return Result.failure(offlineErr)
                    }
                }
                handleFirestoreError(e, OperationType.DELETE, lotRef.path)
                return Result.failure(e)
            }
        }
        return Result.failure(IllegalStateException("Concurrent update conflict while deleting batch. Please retry."))
    }


    private fun summarizeLocationPackages(locations: List<LocationCountBreakdown>): String {
        val withPkg = locations.filter { it.packageSummary.isNotBlank() }
        if (withPkg.isEmpty()) return ""
        return withPkg.joinToString(" | ") { "${it.locationName}: ${it.packageSummary}" }.take(300)
    }

    private fun summarizeBatchPackages(batches: List<StockBatch>): String {
        val withPkg = batches.filter { it.packageSummary.isNotBlank() }
        if (withPkg.isEmpty()) return ""
        return withPkg.joinToString(" | ") { "${it.batchNumber}: ${it.packageSummary}" }.take(300)
    }

    private fun appendCountHistorySnapshot(
        writeBatch: WriteBatch,
        wsRef: com.google.firebase.firestore.DocumentReference,
        workspaceId: String,
        item: InventoryItem,
        countedQty: Double,
        goodCountQty: Double? = null,
        damagedCountQty: Double? = null,
        sessionId: String = "",
        sessionTitle: String = "",
        batchesForItem: List<StockBatch>,
        locationBreakdown: List<LocationCountBreakdown> = item.locationCounts,
        packageSummary: String = "",
        varianceReason: String = "",
        recountRequired: Boolean = false,
        notes: String,
        uid: String,
        actorName: String,
    ) {
        val historyRef = wsRef.collection("countHistory").document()
        writeBatch.set(
            historyRef,
            buildCountHistoryDocumentMap(
                workspaceId = workspaceId,
                item = item,
                countedQty = countedQty,
                goodCountQty = goodCountQty,
                damagedCountQty = damagedCountQty,
                sessionId = sessionId,
                sessionTitle = sessionTitle,
                batchesForItem = batchesForItem,
                locationBreakdown = locationBreakdown,
                packageSummary = packageSummary,
                varianceReason = varianceReason,
                recountRequired = recountRequired,
                notes = notes,
                uid = uid,
                actorName = actorName,
            ),
        )
    }

    private fun buildCountHistoryDocumentMap(
        workspaceId: String,
        item: InventoryItem,
        countedQty: Double,
        goodCountQty: Double? = null,
        damagedCountQty: Double? = null,
        sessionId: String = "",
        sessionTitle: String = "",
        batchesForItem: List<StockBatch>,
        locationBreakdown: List<LocationCountBreakdown> = item.locationCounts,
        packageSummary: String = "",
        varianceReason: String = "",
        recountRequired: Boolean = false,
        notes: String,
        uid: String,
        actorName: String,
    ): Map<String, Any> {
        val safeDamaged = roundQty3((damagedCountQty ?: 0.0).coerceIn(0.0, 100_000_000.0))
        val safeGood = roundQty3(
            (goodCountQty ?: (countedQty - safeDamaged).coerceAtLeast(0.0)).coerceIn(0.0, 100_000_000.0)
        )
        val safeCount = roundQty3((safeGood + safeDamaged).coerceIn(0.0, 100_000_000.0))
        val erpClosing = roundQty3(item.inStockQty.coerceIn(0.0, 100_000_000.0))
        val variance = roundQty3(safeCount - erpClosing)
        val status = when {
            isZeroQty(variance) -> "MATCH"
            variance < 0.0 -> "SHORT"
            else -> "EXTRA"
        }
        val cleanUom = item.uom.trim().ifBlank { "pcs" }.take(24)
        val cleanItemName = item.name.trim().ifBlank { "Unnamed SKU" }.take(80)
        val cleanSku = item.sku.trim().uppercase().take(32)
        val cleanActor = actorName.trim().ifBlank { "Teammate" }.take(60)
        val cleanPkgSummary = packageSummary.trim().take(300)
        val cleanSessionId = sessionId.trim().take(128)
        val cleanSessionTitle = sessionTitle.trim().take(80)
        val cleanVarianceReason = if (!isZeroQty(variance)) varianceReason.trim().take(80) else ""

        val warehouseBreakdown = if (batchesForItem.isNotEmpty()) {
            batchesForItem
                .groupBy { lot ->
                    lot.warehouseName.trim()
                        .ifBlank { item.warehouseName.trim().ifBlank { "Unassigned Warehouse" } }
                        .take(60)
                }
                .entries
                .take(50)
                .map { (whName, lots) ->
                    val whId = (lots.firstOrNull { it.warehouseId.isNotBlank() }?.warehouseId ?: item.warehouseId)
                        .trim()
                        .take(128)
                    val qty = roundQty3(
                        lots.sumOf { it.quantity.coerceIn(0.0, 100_000_000.0) }
                            .coerceIn(0.0, 100_000_000.0)
                    )
                    val lotUom = lots.firstOrNull { it.uom.isNotBlank() }?.uom?.trim()?.take(24) ?: cleanUom
                    mapOf(
                        "warehouseId" to whId,
                        "warehouseName" to whName,
                        "quantity" to qty,
                        "uom" to lotUom,
                    )
                }
        } else {
            listOf(
                mapOf(
                    "warehouseId" to item.warehouseId.trim().take(128),
                    "warehouseName" to item.warehouseName.trim().ifBlank { "Unassigned Warehouse" }.take(60),
                    "quantity" to safeCount,
                    "uom" to cleanUom,
                ),
            )
        }

        val cleanLocationBreakdown = locationBreakdown
            .filter { it.locationName.trim().isNotBlank() }
            .take(100)
            .map { loc ->
                mapOf(
                    "locationName" to loc.locationName.trim().take(60),
                    "warehouseId" to loc.warehouseId.trim().take(128),
                    "warehouseName" to loc.warehouseName.trim().take(60),
                    "quantity" to roundQty3(loc.quantity.coerceIn(0.0, 100_000_000.0)),
                    "uom" to loc.uom.trim().ifBlank { cleanUom }.take(24),
                    "packageSummary" to loc.packageSummary.trim().take(160),
                )
            }

        val batchBreakdown = sortBatchesFefo(batchesForItem)
            .take(200)
            .map { lot ->
                mapOf(
                    "batchNumber" to lot.batchNumber.trim().take(48),
                    "receivedDate" to lot.receivedDate.trim().take(24),
                    "manufactureDate" to lot.manufactureDate.trim().take(24),
                    "expiryDate" to lot.expiryDate.trim().take(24),
                    "warehouseId" to lot.warehouseId.trim().take(128),
                    "warehouseName" to lot.warehouseName.trim().take(60),
                    "quantity" to roundQty3(lot.quantity.coerceIn(0.0, 100_000_000.0)),
                    "uom" to lot.uom.trim().ifBlank { cleanUom }.take(24),
                    "expiryStatus" to lot.expiryStatus.label.take(36),
                    "packageSummary" to lot.packageSummary.trim().take(160),
                )
            }

        return mapOf(
            "workspaceId" to workspaceId,
            "itemId" to item.id,
            "sku" to cleanSku,
            "itemName" to cleanItemName,
            "uom" to cleanUom,
            "erpClosingBalance" to erpClosing,
            "physicalCountQty" to safeCount,
            "goodCountQty" to safeGood,
            "damagedCountQty" to safeDamaged,
            "sessionId" to cleanSessionId,
            "sessionTitle" to cleanSessionTitle,
            "variance" to variance,
            "status" to status,
            "packageSummary" to cleanPkgSummary,
            "warehouseBreakdown" to warehouseBreakdown,
            "locationBreakdown" to cleanLocationBreakdown,
            "batchBreakdown" to batchBreakdown,
            "varianceReason" to cleanVarianceReason,
            "recountRequired" to recountRequired,
            "countedByUid" to uid,
            "countedByName" to cleanActor,
            "notes" to notes.trim().take(300),
            "countedAt" to FieldValue.serverTimestamp(),
        )
    }

    private fun sanitizeNonNegQty(value: Double?): Double? {
        if (value == null || !value.isFinite()) return null
        return roundQty3(value.coerceIn(0.0, 100_000_000.0))
    }

    private fun sanitizeSignedQty(value: Double?): Double? {
        if (value == null || !value.isFinite()) return null
        return roundQty3(value.coerceIn(-100_000_000.0, 100_000_000.0))
    }

    private fun documentToWarehouse(doc: DocumentSnapshot): Warehouse? {
        if (!doc.exists() || doc.id.isBlank()) return null
        val pending = doc.metadata.hasPendingWrites()
        return try {
            doc.toObject(
                Warehouse::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            )?.let { wh ->
                wh.copy(
                    id = wh.id.ifBlank { doc.id },
                    hasPendingWrites = pending,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Skipping malformed warehouse doc ${doc.id}", e)
            null
        }
    }

    private fun documentToStockActivity(doc: DocumentSnapshot): StockActivity? {
        if (!doc.exists() || doc.id.isBlank()) return null
        val pending = doc.metadata.hasPendingWrites()
        return try {
            doc.toObject(
                StockActivity::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            )?.let { act ->
                act.copy(
                    id = act.id.ifBlank { doc.id },
                    delta = sanitizeSignedQty(act.delta) ?: 0.0,
                    hasPendingWrites = pending,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Skipping malformed activity doc ${doc.id}", e)
            null
        }
    }

    private fun documentToInventoryItem(doc: DocumentSnapshot): InventoryItem? {
        if (!doc.exists() || doc.id.isBlank()) return null
        val pending = doc.metadata.hasPendingWrites()
        val data = doc.data ?: return null
        return try {
            val effectiveUpdatedAt = runCatching {
                doc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: doc.getTimestamp("lastUpdated", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }.getOrNull()
            val parsedMinOrderQty = sanitizeNonNegQty(
                ((data["minOrderQty"] as? Number)
                    ?: (data["reorderLevel"] as? Number)
                    ?: (data["ReorderLevel"] as? Number))
                    ?.toDouble(),
            ) ?: 0.0
            val rawWarehouseFallback = data["warehouse"]?.toString()?.trim().orEmpty()
            val rawWarehouseCodeFallback = data["warehouseCode"]?.toString()?.trim().orEmpty()
            val mapped = runCatching {
                doc.toObject(
                    InventoryItem::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                )
            }.getOrNull()
            if (mapped != null) {
                val resolvedMin = sanitizeNonNegQty(mapped.minOrderQty)
                    ?.takeIf { it > 0.0 } ?: parsedMinOrderQty
                val resolvedPkg = mapped.qtyOfPkg.takeIf { it.isFinite() && it >= 0.001 }
                    ?.let(::roundQty3) ?: 1.0
                val cleanWhId = mapped.warehouseId.trim().ifBlank { rawWarehouseCodeFallback }
                val cleanWhName = mapped.warehouseName.trim().ifBlank { rawWarehouseFallback }
                return mapped.copy(
                    id = mapped.id.ifBlank { doc.id },
                    warehouseId = cleanWhId,
                    warehouseName = cleanWhName,
                    uom = mapped.uom.ifBlank { "pcs" },
                    qtyOfPkg = resolvedPkg,
                    inStockQty = sanitizeNonNegQty(mapped.inStockQty) ?: 0.0,
                    minOrderQty = resolvedMin,
                    physicalCountQty = sanitizeNonNegQty(mapped.physicalCountQty),
                    goodCountQty = sanitizeNonNegQty(mapped.goodCountQty),
                    damagedCountQty = sanitizeNonNegQty(mapped.damagedCountQty),
                    locationCounts = mapped.locationCounts.map { loc ->
                        loc.copy(
                            warehouseId = loc.warehouseId.trim(),
                            warehouseName = loc.warehouseName.trim(),
                            quantity = sanitizeNonNegQty(loc.quantity) ?: 0.0,
                            uom = loc.uom.ifBlank { "pcs" },
                        )
                    },
                    updatedAt = mapped.updatedAt ?: effectiveUpdatedAt,
                    hasPendingWrites = pending,
                )
            }
            val locRaw = data["locationCounts"] as? List<*>
            val locCounts = locRaw.orEmpty().mapNotNull { entry ->
                val m = entry as? Map<*, *> ?: return@mapNotNull null
                LocationCountBreakdown(
                    locationName = m["locationName"]?.toString().orEmpty(),
                    warehouseId = m["warehouseId"]?.toString()?.trim().orEmpty(),
                    warehouseName = m["warehouseName"]?.toString()?.trim().orEmpty(),
                    quantity = sanitizeNonNegQty((m["quantity"] as? Number)?.toDouble()) ?: 0.0,
                    uom = m["uom"]?.toString().orEmpty().ifBlank { "pcs" },
                    packageSummary = m["packageSummary"]?.toString().orEmpty(),
                )
            }
            val rawPkg = (data["qtyOfPkg"] as? Number)?.toDouble()
            InventoryItem(
                id = doc.id,
                workspaceId = data["workspaceId"]?.toString().orEmpty(),
                warehouseId = data["warehouseId"]?.toString()?.trim().orEmpty().ifBlank { rawWarehouseCodeFallback },
                warehouseName = data["warehouseName"]?.toString()?.trim().orEmpty().ifBlank { rawWarehouseFallback },
                name = data["name"]?.toString().orEmpty(),
                sku = data["sku"]?.toString().orEmpty(),
                category = data["category"]?.toString().orEmpty().ifBlank { "General" },
                subCategory = data["subCategory"]?.toString().orEmpty(),
                specifications = data["specifications"]?.toString().orEmpty(),
                abcClass = AbcPriorityClass.fromRaw(data["abcClass"]?.toString()).code,
                location = data["location"]?.toString().orEmpty(),
                uom = data["uom"]?.toString().orEmpty().ifBlank { "pcs" },
                qtyOfPkg = rawPkg?.takeIf { it.isFinite() && it >= 0.001 }?.let(::roundQty3) ?: 1.0,
                inStockQty = sanitizeNonNegQty((data["inStockQty"] as? Number)?.toDouble()) ?: 0.0,
                minOrderQty = parsedMinOrderQty,
                countNotes = data["countNotes"]?.toString().orEmpty(),
                notes = data["notes"]?.toString().orEmpty(),
                physicalCountQty = sanitizeNonNegQty((data["physicalCountQty"] as? Number)?.toDouble()),
                goodCountQty = sanitizeNonNegQty((data["goodCountQty"] as? Number)?.toDouble()),
                damagedCountQty = sanitizeNonNegQty((data["damagedCountQty"] as? Number)?.toDouble()),
                countSessionId = data["countSessionId"]?.toString().orEmpty(),
                countSessionTitle = data["countSessionTitle"]?.toString().orEmpty(),
                packageSummary = data["packageSummary"]?.toString().orEmpty(),
                locationCounts = locCounts,
                varianceReason = data["varianceReason"]?.toString().orEmpty(),
                recountRequired = data["recountRequired"] as? Boolean ?: false,
                recountVerifiedByUid = data["recountVerifiedByUid"]?.toString().orEmpty(),
                recountVerifiedByName = data["recountVerifiedByName"]?.toString().orEmpty(),
                recountVerifiedAt = runCatching {
                    doc.getTimestamp("recountVerifiedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }.getOrNull(),
                countedByUid = data["countedByUid"]?.toString().orEmpty(),
                countedByName = data["countedByName"]?.toString().orEmpty(),
                lastCountedAt = runCatching {
                    doc.getTimestamp("lastCountedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }.getOrNull(),
                updatedByUid = data["updatedByUid"]?.toString().orEmpty(),
                updatedByName = data["updatedByName"]?.toString().orEmpty(),
                createdAt = runCatching {
                    doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }.getOrNull(),
                updatedAt = effectiveUpdatedAt,
                hasPendingWrites = pending,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Skipping malformed inventory doc ${doc.id}", e)
            null
        }
    }

    private fun documentToStockBatch(doc: DocumentSnapshot): StockBatch? {
        if (!doc.exists() || doc.id.isBlank()) return null
        val pending = doc.metadata.hasPendingWrites()
        return try {
            val data = doc.data ?: return null
            val rawWhFallback = data["warehouse"]?.toString()?.trim().orEmpty()
            val rawWhCodeFallback = data["warehouseCode"]?.toString()?.trim().orEmpty()
            val effectiveUpdatedAt = runCatching {
                doc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: doc.getTimestamp("lastUpdated", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }.getOrNull()
            val mapped = runCatching {
                doc.toObject(
                    StockBatch::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                )
            }.getOrNull()
            if (mapped != null) {
                return mapped.copy(
                    id = mapped.id.ifBlank { doc.id },
                    warehouseId = mapped.warehouseId.trim().ifBlank { rawWhCodeFallback },
                    warehouseName = mapped.warehouseName.trim().ifBlank { rawWhFallback },
                    quantity = sanitizeNonNegQty(mapped.quantity) ?: 0.0,
                    uom = mapped.uom.ifBlank { "kg" },
                    updatedAt = mapped.updatedAt ?: effectiveUpdatedAt,
                    hasPendingWrites = pending,
                )
            }
            StockBatch(
                id = doc.id,
                workspaceId = data["workspaceId"]?.toString().orEmpty(),
                itemId = data["itemId"]?.toString().orEmpty(),
                itemName = data["itemName"]?.toString().orEmpty(),
                sku = data["sku"]?.toString().orEmpty(),
                warehouseId = data["warehouseId"]?.toString()?.trim().orEmpty().ifBlank { rawWhCodeFallback },
                warehouseName = data["warehouseName"]?.toString()?.trim().orEmpty().ifBlank { rawWhFallback },
                batchNumber = data["batchNumber"]?.toString().orEmpty(),
                receivedDate = data["receivedDate"]?.toString().orEmpty(),
                manufactureDate = data["manufactureDate"]?.toString().orEmpty(),
                expiryDate = data["expiryDate"]?.toString().orEmpty(),
                quantity = sanitizeNonNegQty((data["quantity"] as? Number)?.toDouble()) ?: 0.0,
                uom = data["uom"]?.toString().orEmpty().ifBlank { "kg" },
                packageSummary = data["packageSummary"]?.toString().orEmpty(),
                notes = data["notes"]?.toString().orEmpty(),
                updatedByUid = data["updatedByUid"]?.toString().orEmpty(),
                updatedByName = data["updatedByName"]?.toString().orEmpty(),
                createdAt = runCatching {
                    doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }.getOrNull(),
                updatedAt = effectiveUpdatedAt,
                hasPendingWrites = pending,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Skipping malformed batch doc ${doc.id}", e)
            null
        }
    }

    private fun documentToCountHistory(doc: DocumentSnapshot): CountHistory? {
        if (!doc.exists() || doc.id.isBlank()) return null
        val pending = doc.metadata.hasPendingWrites()
        val data = doc.data ?: return null
        return try {
            val whRaw = data["warehouseBreakdown"] as? List<*>
            val warehouseBreakdown = whRaw.orEmpty().mapNotNull { entry ->
                val m = entry as? Map<*, *> ?: return@mapNotNull null
                WarehouseCountBreakdown(
                    warehouseId = m["warehouseId"]?.toString().orEmpty(),
                    warehouseName = m["warehouseName"]?.toString().orEmpty(),
                    quantity = sanitizeNonNegQty((m["quantity"] as? Number)?.toDouble()) ?: 0.0,
                    uom = m["uom"]?.toString().orEmpty().ifBlank { "pcs" },
                )
            }

            val locRaw = data["locationBreakdown"] as? List<*>
            val locationBreakdown = locRaw.orEmpty().mapNotNull { entry ->
                val m = entry as? Map<*, *> ?: return@mapNotNull null
                LocationCountBreakdown(
                    locationName = m["locationName"]?.toString().orEmpty(),
                    warehouseId = m["warehouseId"]?.toString().orEmpty(),
                    warehouseName = m["warehouseName"]?.toString().orEmpty(),
                    quantity = sanitizeNonNegQty((m["quantity"] as? Number)?.toDouble()) ?: 0.0,
                    uom = m["uom"]?.toString().orEmpty().ifBlank { "pcs" },
                    packageSummary = m["packageSummary"]?.toString().orEmpty(),
                )
            }

            val batchRaw = data["batchBreakdown"] as? List<*>
            val batchBreakdown = batchRaw.orEmpty().mapNotNull { entry ->
                val m = entry as? Map<*, *> ?: return@mapNotNull null
                val expDate = m["expiryDate"]?.toString().orEmpty()
                BatchCountBreakdown(
                    batchNumber = m["batchNumber"]?.toString().orEmpty(),
                    receivedDate = m["receivedDate"]?.toString().orEmpty(),
                    manufactureDate = m["manufactureDate"]?.toString().orEmpty(),
                    expiryDate = expDate,
                    warehouseId = m["warehouseId"]?.toString().orEmpty(),
                    warehouseName = m["warehouseName"]?.toString().orEmpty(),
                    quantity = sanitizeNonNegQty((m["quantity"] as? Number)?.toDouble()) ?: 0.0,
                    uom = m["uom"]?.toString().orEmpty().ifBlank { "kg" },
                    expiryStatus = m["expiryStatus"]?.toString().orEmpty().ifBlank {
                        if (expDate.isBlank()) BatchExpiryStatus.NO_EXPIRY.label else BatchExpiryStatus.VALID.label
                    },
                    packageSummary = m["packageSummary"]?.toString().orEmpty(),
                )
            }

            CountHistory(
                id = doc.id,
                workspaceId = data["workspaceId"]?.toString().orEmpty(),
                itemId = data["itemId"]?.toString().orEmpty(),
                sku = data["sku"]?.toString().orEmpty(),
                itemName = data["itemName"]?.toString().orEmpty(),
                uom = data["uom"]?.toString().orEmpty().ifBlank { "pcs" },
                erpClosingBalance = sanitizeNonNegQty((data["erpClosingBalance"] as? Number)?.toDouble()) ?: 0.0,
                physicalCountQty = sanitizeNonNegQty((data["physicalCountQty"] as? Number)?.toDouble()) ?: 0.0,
                goodCountQty = sanitizeNonNegQty((data["goodCountQty"] as? Number)?.toDouble()),
                damagedCountQty = sanitizeNonNegQty((data["damagedCountQty"] as? Number)?.toDouble()),
                sessionId = data["sessionId"]?.toString().orEmpty(),
                sessionTitle = data["sessionTitle"]?.toString().orEmpty(),
                variance = sanitizeSignedQty((data["variance"] as? Number)?.toDouble()) ?: 0.0,
                status = data["status"]?.toString().orEmpty().ifBlank { "MATCH" },
                packageSummary = data["packageSummary"]?.toString().orEmpty(),
                warehouseBreakdown = warehouseBreakdown,
                locationBreakdown = locationBreakdown,
                batchBreakdown = batchBreakdown,
                varianceReason = data["varianceReason"]?.toString().orEmpty(),
                recountRequired = data["recountRequired"] as? Boolean ?: false,
                countedByUid = data["countedByUid"]?.toString().orEmpty(),
                countedByName = data["countedByName"]?.toString().orEmpty(),
                notes = data["notes"]?.toString().orEmpty(),
                countedAt = runCatching {
                    doc.getTimestamp("countedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }.getOrNull(),
                hasPendingWrites = pending,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Skipping malformed countHistory doc ${doc.id}", e)
            null
        }
    }

    private fun documentToCountSession(doc: DocumentSnapshot): CountSession? {
        if (!doc.exists() || doc.id.isBlank()) return null
        val pending = doc.metadata.hasPendingWrites()
        return try {
            val mapped = runCatching {
                doc.toObject(
                    CountSession::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                )
            }.getOrNull()
            if (mapped != null) {
                return mapped.copy(
                    id = mapped.id.ifBlank { doc.id },
                    hasPendingWrites = pending,
                )
            }
            val data = doc.data ?: return null
            CountSession(
                id = doc.id,
                workspaceId = data["workspaceId"]?.toString().orEmpty(),
                title = data["title"]?.toString().orEmpty(),
                status = data["status"]?.toString().orEmpty().ifBlank { CountSessionStatus.ACTIVE.label },
                scopeWarehouseId = data["scopeWarehouseId"]?.toString().orEmpty(),
                scopeWarehouseName = data["scopeWarehouseName"]?.toString().orEmpty(),
                scopeCategory = data["scopeCategory"]?.toString().orEmpty(),
                scopeAbcClass = data["scopeAbcClass"]?.toString().orEmpty(),
                totalTargetSkus = ((data["totalTargetSkus"] as? Number)?.toLong() ?: 0L).coerceAtLeast(0L),
                startedByUid = data["startedByUid"]?.toString().orEmpty(),
                startedByName = data["startedByName"]?.toString().orEmpty(),
                lockedByUid = data["lockedByUid"]?.toString().orEmpty(),
                lockedByName = data["lockedByName"]?.toString().orEmpty(),
                startedAt = runCatching {
                    doc.getTimestamp("startedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }.getOrNull(),
                lockedAt = runCatching {
                    doc.getTimestamp("lockedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }.getOrNull(),
                updatedAt = runCatching {
                    doc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }.getOrNull(),
                hasPendingWrites = pending,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Skipping malformed countSession doc ${doc.id}", e)
            null
        }
    }

    private fun documentToTeamMessage(doc: DocumentSnapshot): TeamMessage? {
        if (!doc.exists() || doc.id.isBlank()) return null
        val pending = doc.metadata.hasPendingWrites()
        val data = doc.data ?: return null
        return try {
            val taggedRaw = data["taggedItems"] as? List<*>
            val taggedItems = taggedRaw.orEmpty().mapNotNull { entry ->
                val m = entry as? Map<*, *> ?: return@mapNotNull null
                val idVal = m["itemId"]?.toString().orEmpty()
                if (idVal.isBlank()) return@mapNotNull null
                TaggedItemRef(
                    itemId = idVal,
                    sku = m["sku"]?.toString().orEmpty(),
                    itemName = m["itemName"]?.toString().orEmpty(),
                    uom = m["uom"]?.toString().orEmpty().ifBlank { "pcs" },
                    erpClosingBalance = sanitizeNonNegQty((m["erpClosingBalance"] as? Number)?.toDouble()) ?: 0.0,
                    physicalCountQty = sanitizeNonNegQty((m["physicalCountQty"] as? Number)?.toDouble()),
                )
            }

            val attachedScanRaw = data["attachedScanItems"] as? List<*>
            val attachedScanItems = attachedScanRaw.orEmpty().mapNotNull { entry ->
                val m = entry as? Map<*, *> ?: return@mapNotNull null
                val nameVal = m["itemName"]?.toString().orEmpty()
                if (nameVal.isBlank()) return@mapNotNull null
                SharedScanItemRef(
                    itemId = m["itemId"]?.toString().orEmpty(),
                    sku = m["sku"]?.toString().orEmpty(),
                    itemName = nameVal,
                    qty = m["qty"]?.toString().orEmpty(),
                    uom = m["uom"]?.toString().orEmpty(),
                    warehouseName = m["warehouseName"]?.toString().orEmpty(),
                    batchNumber = m["batchNumber"]?.toString().orEmpty(),
                    expiryDate = m["expiryDate"]?.toString().orEmpty(),
                )
            }
            val scanPageCount = (data["scanPageCount"] as? Number)?.toInt()?.coerceIn(0, 5) ?: 0

            TeamMessage(
                id = doc.id,
                workspaceId = data["workspaceId"]?.toString().orEmpty(),
                senderUid = data["senderUid"]?.toString().orEmpty(),
                senderName = data["senderName"]?.toString().orEmpty(),
                text = data["text"]?.toString().orEmpty(),
                tag = data["tag"]?.toString().orEmpty().ifBlank { MessageTagPriority.NOTE.label },
                taggedItems = taggedItems,
                scanTitle = data["scanTitle"]?.toString().orEmpty(),
                scanPageCount = scanPageCount,
                attachedScanItems = attachedScanItems,
                expireAt = runCatching { doc.getTimestamp("expireAt") }.getOrNull(),
                createdAt = runCatching {
                    doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }.getOrNull(),
                hasPendingWrites = pending,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Skipping malformed teamMessage doc ${doc.id}", e)
            null
        }
    }

    companion object {
        private const val TAG = "InventoryRepository"
        const val DEFAULT_PAGE_SIZE = 20L
        private const val CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        private val random = SecureRandom()

        fun generateJoinCode(): String = buildString(6) {
            repeat(6) {
                append(CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)])
            }
        }

        internal suspend fun createDefaultWarehouseWithRetry(
            retryDelayMs: Long = 200L,
            writeDefaultWarehouse: suspend () -> Unit,
        ) {
            try {
                writeDefaultWarehouse()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (retryDelayMs > 0L) {
                    kotlinx.coroutines.delay(retryDelayMs)
                }
                writeDefaultWarehouse()
            }
        }

        internal suspend fun executeDeleteWarehouse(
            warehouse: Warehouse,
            linkedItemsHint: List<InventoryItem> = emptyList(),
            linkedBatchesHint: List<StockBatch> = emptyList(),
            chunkSize: Int = 400,
            isSessionLocked: suspend () -> Boolean = { false },
            fetchLinkedItems: suspend () -> List<InventoryItem>,
            fetchLinkedBatches: suspend () -> List<StockBatch>,
            commitReassignChunk: suspend (
                itemChunk: List<InventoryItem>,
                batchChunk: List<StockBatch>,
                deleteWarehouse: Boolean,
            ) -> Unit,
        ) {
            if (isSessionLocked()) {
                throw IllegalStateException("Unlock the count session before deleting a warehouse.")
            }
            val safeChunkSize = chunkSize.coerceIn(1, 450)
            val queriedItems = fetchLinkedItems()
            val itemsById = LinkedHashMap<String, InventoryItem>()
            linkedItemsHint.forEach { if (it.id.isNotBlank()) itemsById[it.id] = it }
            queriedItems.forEach { if (it.id.isNotBlank()) itemsById[it.id] = it }
            val itemsToReassign = itemsById.values.filter {
                it.id.isNotBlank() && WarehouseMatchUtils.itemMatchesDeletedWarehouse(it, warehouse)
            }

            val queriedBatches = fetchLinkedBatches()
            val batchesById = LinkedHashMap<String, StockBatch>()
            linkedBatchesHint.forEach { if (it.id.isNotBlank()) batchesById[it.id] = it }
            queriedBatches.forEach { if (it.id.isNotBlank()) batchesById[it.id] = it }
            val batchesToReassign = batchesById.values.filter {
                it.id.isNotBlank() && WarehouseMatchUtils.batchMatchesDeletedWarehouse(it, warehouse)
            }

            val itemChunks = if (itemsToReassign.isEmpty()) emptyList() else itemsToReassign.chunked(safeChunkSize)
            val batchChunks = if (batchesToReassign.isEmpty()) emptyList() else batchesToReassign.chunked(safeChunkSize)

            if (itemChunks.isEmpty() && batchChunks.isEmpty()) {
                commitReassignChunk(emptyList(), emptyList(), true)
                return
            }

            var reassignedSkus = 0
            var reassignedBatches = 0

            itemChunks.forEachIndexed { idx, chunk ->
                val deleteHere = batchChunks.isEmpty() && idx == itemChunks.lastIndex
                try {
                    commitReassignChunk(chunk, emptyList(), deleteHere)
                    reassignedSkus += chunk.size
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    throw IllegalStateException(
                        "Reassigned $reassignedSkus of ${itemsToReassign.size} SKU(s) before error; warehouse was kept: ${e.localizedMessage ?: "Write failed"}",
                        e,
                    )
                }
            }

            batchChunks.forEachIndexed { idx, chunk ->
                val deleteHere = idx == batchChunks.lastIndex
                try {
                    commitReassignChunk(emptyList(), chunk, deleteHere)
                    reassignedBatches += chunk.size
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    throw IllegalStateException(
                        "Reassigned $reassignedSkus of ${itemsToReassign.size} SKU(s) and $reassignedBatches of ${batchesToReassign.size} batch(es) before error; warehouse was kept: ${e.localizedMessage ?: "Write failed"}",
                        e,
                    )
                }
            }
        }

        fun configurePersistentFirestore(appContext: Context): FirebaseFirestore {
            val dbId = appContext.getString(R.string.firestore_database_id)
            val db = FirebaseFirestore.getInstance(dbId)
            try {
                db.firestoreSettings = FirebaseFirestoreSettings.Builder()
                    .setLocalCacheSettings(
                        PersistentCacheSettings.newBuilder()
                            .setSizeBytes(FirebaseFirestoreSettings.CACHE_SIZE_UNLIMITED)
                            .build()
                    )
                    .build()
            } catch (_: IllegalStateException) {
                // Settings already initialized
            }
            return db
        }
    }
}
