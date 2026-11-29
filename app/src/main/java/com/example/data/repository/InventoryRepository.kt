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
import com.example.data.model.StockActivity
import com.example.data.model.StockBatch
import com.example.data.model.SyncSnapshot
import com.example.data.model.TaggedItemRef
import com.example.data.model.TeamMessage
import com.example.data.model.UserProfile
import com.example.data.model.Warehouse
import com.example.data.model.WarehouseCountBreakdown
import com.example.data.model.Workspace
import com.example.data.model.WorkspaceInvite
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.example.util.QuantityAndSortUtils.isZeroQty
import com.example.util.QuantityAndSortUtils.naturalSkuComparator
import com.example.util.QuantityAndSortUtils.roundQty3
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom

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
                    val batches = snapshot.documents.mapNotNull { doc ->
                        documentToStockBatch(doc)
                    }.sortedWith(
                        compareBy<StockBatch> { it.expiryDate.ifBlank { it.receivedDate.ifBlank { "9999-99-99" } } }
                            .thenBy { it.itemName.lowercase() }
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
            db.collection("workspaces").document(workspaceId).collection("countHistory")
                .orderBy("countedAt", Query.Direction.DESCENDING)
                .limit(80)
                .get()
                .await()
                .documents
                .mapNotNull { doc -> documentToCountHistory(doc) }
        } catch (error: Throwable) {
            unwrapAndLogError(error, OperationType.LIST, path, uid)
            emptyList()
        }
    }

    fun observeWorkspaceMessages(workspaceId: String): Flow<SyncSnapshot<List<TeamMessage>>> = flow {
        val uid = requireUserId()
        val path = "workspaces/$workspaceId/messages"
        emitAll(
            db.collection("workspaces").document(workspaceId).collection("messages")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(80)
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

        wsRef.set(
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
        ).await()

        val batch = db.batch()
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

        val defaultWhRef = wsRef.collection("warehouses").document()
        batch.set(
            defaultWhRef,
            mapOf(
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
            ),
        )

        batch.commit().await()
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
                    runCatching {
                        wsRef.update(
                            mapOf(
                                "memberNames.$uid" to actorName,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        ).await()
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
            Result.failure(e)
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
        val nextBlocked = if (blocked) workspace.nonOwnerMemberUids() else emptyList()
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
                "blockedMemberUids" to FieldValue.arrayRemove(targetUid),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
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
                item.warehouseId == scopeWhId ||
                item.locationCounts.any { it.warehouseId == scopeWhId }
            val matchesCat = cleanCategory.isBlank() ||
                item.category.equals(cleanCategory, ignoreCase = true)
            val matchesAbc = cleanAbcClass.isBlank() ||
                item.resolvedAbcClass.code.equals(cleanAbcClass, ignoreCase = true)
            matchesWh && matchesCat && matchesAbc && item.id.isNotBlank()
        }

        return try {
            val prevSnap = if (previousSessionId.isNotBlank() && previousSessionId != newSessionRef.id) {
                runCatching {
                    wsRef.collection("countSessions").document(previousSessionId).get().await()
                }.getOrNull()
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
                runCatching {
                    wsRef.collection("countSessions").document(sessionId).get().await()
                }.getOrNull()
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
            val batch = db.batch()
            if (warehouse.isDefault) {
                existingWarehouses.filter { it.id != warehouse.id && it.isDefault }.forEach { other ->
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
            // Keep denormalized warehouseName in sync on linked inventory items (up to 400 safe in batch)
            linkedItems.filter { it.warehouseId == warehouse.id && it.warehouseName != cleanName }
                .take(400)
                .forEach { linkedItem ->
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
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, whRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteWarehouse(
        workspaceId: String,
        warehouse: Warehouse,
        linkedItems: List<InventoryItem> = emptyList(),
        fallbackWarehouse: Warehouse? = null,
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
            val batch = db.batch()
            batch.delete(whRef)
            val fallbackId = fallbackWarehouse?.id.orEmpty()
            val fallbackName = fallbackWarehouse?.name.orEmpty()
            linkedItems.filter { it.warehouseId == warehouse.id }
                .take(450)
                .forEach { item ->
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
            batch.commit().await()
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
                batch.commit().await()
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
                batch.commit().await()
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

    suspend fun deleteItem(workspaceId: String, item: InventoryItem): Result<Unit> {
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
        val batchesToDelete = linkedBatches.filter { it.itemId in itemIds && it.id.isNotBlank() }

        return try {
            // Chunk item deletes + activity log entries (2 ops per item -> max 200 items per batch)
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
            }
            // Delete orphaned batch/lot records for those deleted items
            batchesToDelete.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { lot ->
                    batch.delete(wsRef.collection("batches").document(lot.id))
                }
                batch.commit().await()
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
        packageSummary: String = "",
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
        val cleanLocations = if (safeCount == null) {
            emptyList()
        } else {
            locationCounts
                .filter { it.locationName.trim().isNotBlank() }
                .take(100)
                .map { loc ->
                    LocationCountBreakdown(
                        locationName = loc.locationName.trim().take(60),
                        warehouseId = loc.warehouseId.trim().take(128),
                        warehouseName = loc.warehouseName.trim().take(60),
                        quantity = roundQty3(loc.quantity.coerceIn(0.0, 100_000_000.0)),
                        uom = loc.uom.trim().ifBlank { cleanUom }.take(24),
                        packageSummary = loc.packageSummary.trim().take(160),
                    )
                }
        }
        val locationMaps = cleanLocations.map { loc ->
            mapOf(
                "locationName" to loc.locationName,
                "warehouseId" to loc.warehouseId,
                "warehouseName" to loc.warehouseName,
                "quantity" to loc.quantity,
                "uom" to loc.uom,
                "packageSummary" to loc.packageSummary,
            )
        }
        val resolvedPkgSummary = when {
            safeCount == null -> ""
            packageSummary.isNotBlank() -> packageSummary.trim().take(300)
            cleanLocations.any { it.packageSummary.isNotBlank() } -> summarizeLocationPackages(cleanLocations)
            batchesForItem.isNotEmpty() &&
                isZeroQty(safeCount - roundQty3(batchesForItem.sumOf { it.quantity })) ->
                summarizeBatchPackages(batchesForItem)
            else -> ""
        }
        val actorName = currentActorName()
        val wsRef = db.collection("workspaces").document(workspaceId)
        val itemRef = wsRef.collection("items").document(item.id)

        return try {
            val batch = db.batch()
            val payload = mutableMapOf<String, Any?>(
                "physicalCountQty" to safeCount,
                "goodCountQty" to resolvedGood,
                "damagedCountQty" to resolvedDamaged,
                "countSessionId" to if (safeCount != null) cleanSessionId else item.countSessionId.take(128),
                "countSessionTitle" to if (safeCount != null) cleanSessionTitle else item.countSessionTitle.take(80),
                "packageSummary" to resolvedPkgSummary,
                "locationCounts" to locationMaps,
                "countNotes" to if (safeCount != null) notes.trim().take(300) else "",
                "countedByUid" to if (safeCount != null) uid else "",
                "countedByName" to if (safeCount != null) actorName else "",
                "lastCountedAt" to if (safeCount != null) FieldValue.serverTimestamp() else null,
                "updatedByUid" to uid,
                "updatedByName" to actorName,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            batch.update(itemRef, payload)

            if (safeCount != null) {
                val variance = roundQty3(safeCount - item.inStockQty)
                val activityRef = wsRef.collection("activity").document()
                val labelName = if (item.sku.isNotBlank()) {
                    "${item.name.take(50)} [Count]"
                } else {
                    item.name.take(65)
                }
                batch.set(
                    activityRef,
                    mapOf(
                        "workspaceId" to workspaceId,
                        "itemId" to item.id,
                        "itemName" to labelName.take(80),
                        "action" to ActivityAction.EDITED.value,
                        "delta" to roundQty3(variance.coerceIn(-100_000_000.0, 100_000_000.0)),
                        "resultingQty" to safeCount,
                        "actorUid" to uid,
                        "actorName" to actorName,
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
                appendCountHistorySnapshot(
                    writeBatch = batch,
                    wsRef = wsRef,
                    workspaceId = workspaceId,
                    item = item,
                    countedQty = safeCount,
                    goodCountQty = resolvedGood,
                    damagedCountQty = resolvedDamaged,
                    sessionId = cleanSessionId,
                    sessionTitle = cleanSessionTitle,
                    batchesForItem = batchesForItem,
                    locationBreakdown = cleanLocations,
                    packageSummary = resolvedPkgSummary,
                    notes = notes,
                    uid = uid,
                    actorName = actorName,
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, itemRef.path)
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

    suspend fun deleteTeamMessage(
        workspaceId: String,
        messageId: String,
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
            msgRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, msgRef.path)
            Result.failure(e)
        }
    }

    // --- Chemical / Lot / Expiry Batch CRUD ---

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

        return try {
            val writeBatch = db.batch()
            writeBatch.set(
                lotRef,
                mapOf(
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
                ),
            )
            if (syncItemPhysicalCount && item.id.isNotBlank()) {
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
                val resultingBatches = existingBatchesForItem + addedLot
                val totalCount = roundQty3(resultingBatches.sumOf { it.quantity }.coerceIn(0.0, 100_000_000.0))
                val preservedDamaged = roundQty3((item.damagedCountQty ?: 0.0).coerceIn(0.0, totalCount))
                val derivedGood = roundQty3((totalCount - preservedDamaged).coerceAtLeast(0.0))
                val batchPkgSummary = summarizeBatchPackages(resultingBatches)
                writeBatch.update(
                    wsRef.collection("items").document(item.id),
                    mapOf(
                        "physicalCountQty" to totalCount,
                        "goodCountQty" to derivedGood,
                        "damagedCountQty" to preservedDamaged,
                        "countSessionId" to cleanSessionId,
                        "countSessionTitle" to cleanSessionTitle,
                        "packageSummary" to batchPkgSummary,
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
                    notes = "Auto-summed after adding lot $cleanBatchNo",
                    uid = uid,
                    actorName = actorName,
                )
            }
            writeBatch.commit().await()
            Result.success(lotRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, lotRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateBatch(
        batch: StockBatch,
        existingBatchesForItem: List<StockBatch> = emptyList(),
        syncItemPhysicalCount: Boolean = false,
        item: InventoryItem? = null,
        sessionId: String = "",
        sessionTitle: String = "",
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

        return try {
            val resolvedItem = if (syncItemPhysicalCount && batch.itemId.isNotBlank()) {
                item ?: runCatching {
                    documentToInventoryItem(
                        wsRef.collection("items").document(batch.itemId).get().await(),
                    )
                }.getOrNull()
            } else {
                null
            }

            val writeBatch = db.batch()
            writeBatch.update(
                lotRef,
                mapOf(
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
                ),
            )
            if (syncItemPhysicalCount && batch.itemId.isNotBlank()) {
                val updatedLot = batch.copy(
                    batchNumber = cleanBatchNo,
                    receivedDate = cleanReceived,
                    manufactureDate = cleanMfg,
                    expiryDate = cleanExpiry,
                    quantity = safeQty,
                    packageSummary = cleanPkgSummary,
                )
                val resultingBatches = existingBatchesForItem.filter { it.id != batch.id } + updatedLot
                val totalCount = roundQty3(resultingBatches.sumOf { it.quantity }.coerceIn(0.0, 100_000_000.0))
                val preservedDamaged = roundQty3((resolvedItem?.damagedCountQty ?: 0.0).coerceIn(0.0, totalCount))
                val derivedGood = roundQty3((totalCount - preservedDamaged).coerceAtLeast(0.0))
                val batchPkgSummary = summarizeBatchPackages(resultingBatches)
                writeBatch.update(
                    wsRef.collection("items").document(batch.itemId),
                    mapOf(
                        "physicalCountQty" to totalCount,
                        "goodCountQty" to derivedGood,
                        "damagedCountQty" to preservedDamaged,
                        "countSessionId" to cleanSessionId,
                        "countSessionTitle" to cleanSessionTitle,
                        "packageSummary" to batchPkgSummary,
                        "countedByUid" to uid,
                        "countedByName" to actorName,
                        "lastCountedAt" to FieldValue.serverTimestamp(),
                        "updatedByUid" to uid,
                        "updatedByName" to actorName,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                if (resolvedItem != null) {
                    appendCountHistorySnapshot(
                        writeBatch = writeBatch,
                        wsRef = wsRef,
                        workspaceId = batch.workspaceId,
                        item = resolvedItem,
                        countedQty = totalCount,
                        goodCountQty = derivedGood,
                        damagedCountQty = preservedDamaged,
                        sessionId = cleanSessionId,
                        sessionTitle = cleanSessionTitle,
                        batchesForItem = resultingBatches,
                        locationBreakdown = resolvedItem.locationCounts,
                        packageSummary = batchPkgSummary,
                        notes = "Auto-summed after updating lot $cleanBatchNo",
                        uid = uid,
                        actorName = actorName,
                    )
                }
            }
            writeBatch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, lotRef.path)
            Result.failure(e)
        }
    }

    suspend fun deleteBatch(
        workspaceId: String,
        batch: StockBatch,
        existingBatchesForItem: List<StockBatch> = emptyList(),
        syncItemPhysicalCount: Boolean = false,
        item: InventoryItem? = null,
        sessionId: String = "",
        sessionTitle: String = "",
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
        return try {
            val resolvedItem = if (syncItemPhysicalCount && batch.itemId.isNotBlank()) {
                item ?: runCatching {
                    documentToInventoryItem(
                        wsRef.collection("items").document(batch.itemId).get().await(),
                    )
                }.getOrNull()
            } else {
                null
            }

            val writeBatch = db.batch()
            writeBatch.delete(lotRef)
            if (syncItemPhysicalCount && batch.itemId.isNotBlank()) {
                val remaining = existingBatchesForItem.filter { it.id != batch.id }
                val locationFallback = resolvedItem?.locationCounts.orEmpty()
                val newCount: Double? = when {
                    remaining.isNotEmpty() -> roundQty3(remaining.sumOf { it.quantity }.coerceIn(0.0, 100_000_000.0))
                    locationFallback.isNotEmpty() -> roundQty3(locationFallback.sumOf { it.quantity }.coerceIn(0.0, 100_000_000.0))
                    else -> null
                }
                val newDamaged: Double? = newCount?.let {
                    roundQty3((resolvedItem?.damagedCountQty ?: 0.0).coerceIn(0.0, it))
                }
                val newGood: Double? = newCount?.let {
                    roundQty3((it - (newDamaged ?: 0.0)).coerceAtLeast(0.0))
                }
                val resultingPkgSummary = when {
                    remaining.isNotEmpty() -> summarizeBatchPackages(remaining)
                    locationFallback.isNotEmpty() -> summarizeLocationPackages(locationFallback)
                    else -> ""
                }
                writeBatch.update(
                    wsRef.collection("items").document(batch.itemId),
                    mapOf(
                        "physicalCountQty" to newCount,
                        "goodCountQty" to newGood,
                        "damagedCountQty" to newDamaged,
                        "countSessionId" to cleanSessionId,
                        "countSessionTitle" to cleanSessionTitle,
                        "packageSummary" to resultingPkgSummary,
                        "countedByUid" to if (newCount != null) uid else "",
                        "countedByName" to if (newCount != null) actorName else "",
                        "lastCountedAt" to if (newCount != null) FieldValue.serverTimestamp() else null,
                        "updatedByUid" to uid,
                        "updatedByName" to actorName,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                if (newCount != null && resolvedItem != null) {
                    appendCountHistorySnapshot(
                        writeBatch = writeBatch,
                        wsRef = wsRef,
                        workspaceId = workspaceId,
                        item = resolvedItem,
                        countedQty = newCount,
                        goodCountQty = newGood,
                        damagedCountQty = newDamaged,
                        sessionId = cleanSessionId,
                        sessionTitle = cleanSessionTitle,
                        batchesForItem = remaining,
                        locationBreakdown = locationFallback,
                        packageSummary = resultingPkgSummary,
                        notes = "Auto-summed after removing lot ${batch.batchNumber}",
                        uid = uid,
                        actorName = actorName,
                    )
                }
            }
            writeBatch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, lotRef.path)
            Result.failure(e)
        }
    }


    private fun summarizeLocationPackages(locations: List<LocationCountBreakdown>): String {
        val withPkg = locations.filter { it.packageSummary.isNotBlank() }
        if (withPkg.isEmpty()) return ""
        return withPkg.joinToString(" | ") { "${it.locationName}: ${it.packageSummary}" }.take(300)
    }

    private fun summarizeBatchPackages(batches: List<StockBatch>): String {
        val withPkg = batches.filter { it.packageSummary.isNotBlank() }
        if (withPkg.isEmpty()) return ""
        return if (withPkg.size == 1) {
            withPkg.first().packageSummary.trim().take(300)
        } else {
            withPkg.joinToString(" | ") { "${it.batchNumber}: ${it.packageSummary}" }.take(300)
        }
    }

    private fun appendCountHistorySnapshot(
        writeBatch: com.google.firebase.firestore.WriteBatch,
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
        notes: String,
        uid: String,
        actorName: String,
    ) {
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

        val batchBreakdown = batchesForItem
            .sortedBy { it.expiryDate.ifBlank { it.receivedDate.ifBlank { "9999-99-99" } } }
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

        val historyRef = wsRef.collection("countHistory").document()
        writeBatch.set(
            historyRef,
            mapOf(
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
                "countedByUid" to uid,
                "countedByName" to cleanActor,
                "notes" to notes.trim().take(300),
                "countedAt" to FieldValue.serverTimestamp(),
            ),
        )
    }

    private fun documentToInventoryItem(doc: DocumentSnapshot): InventoryItem? {
        if (!doc.exists()) return null
        val pending = doc.metadata.hasPendingWrites()
        val mapped = runCatching {
            doc.toObject(
                InventoryItem::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            )
        }.getOrNull()
        if (mapped != null) {
            return mapped.copy(hasPendingWrites = pending)
        }
        val data = doc.data ?: return null
        val locRaw = data["locationCounts"] as? List<*>
        val locCounts = locRaw.orEmpty().mapNotNull { entry ->
            val m = entry as? Map<*, *> ?: return@mapNotNull null
            LocationCountBreakdown(
                locationName = m["locationName"]?.toString().orEmpty(),
                warehouseId = m["warehouseId"]?.toString().orEmpty(),
                warehouseName = m["warehouseName"]?.toString().orEmpty(),
                quantity = (m["quantity"] as? Number)?.toDouble()?.let(::roundQty3) ?: 0.0,
                uom = m["uom"]?.toString().orEmpty().ifBlank { "pcs" },
                packageSummary = m["packageSummary"]?.toString().orEmpty(),
            )
        }
        return InventoryItem(
            id = doc.id,
            workspaceId = data["workspaceId"]?.toString().orEmpty(),
            warehouseId = data["warehouseId"]?.toString().orEmpty(),
            warehouseName = data["warehouseName"]?.toString().orEmpty(),
            name = data["name"]?.toString().orEmpty(),
            sku = data["sku"]?.toString().orEmpty(),
            category = data["category"]?.toString().orEmpty().ifBlank { "General" },
            subCategory = data["subCategory"]?.toString().orEmpty(),
            specifications = data["specifications"]?.toString().orEmpty(),
            abcClass = AbcPriorityClass.fromRaw(data["abcClass"]?.toString()).code,
            location = data["location"]?.toString().orEmpty(),
            uom = data["uom"]?.toString().orEmpty().ifBlank { "pcs" },
            qtyOfPkg = (data["qtyOfPkg"] as? Number)?.toDouble()?.let(::roundQty3)?.coerceAtLeast(0.001) ?: 1.0,
            inStockQty = (data["inStockQty"] as? Number)?.toDouble()?.let(::roundQty3) ?: 0.0,
            countNotes = data["countNotes"]?.toString().orEmpty(),
            notes = data["notes"]?.toString().orEmpty(),
            physicalCountQty = (data["physicalCountQty"] as? Number)?.toDouble()?.let(::roundQty3),
            goodCountQty = (data["goodCountQty"] as? Number)?.toDouble()?.let(::roundQty3),
            damagedCountQty = (data["damagedCountQty"] as? Number)?.toDouble()?.let(::roundQty3),
            countSessionId = data["countSessionId"]?.toString().orEmpty(),
            countSessionTitle = data["countSessionTitle"]?.toString().orEmpty(),
            packageSummary = data["packageSummary"]?.toString().orEmpty(),
            locationCounts = locCounts,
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
            updatedAt = runCatching {
                doc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }.getOrNull(),
            hasPendingWrites = pending,
        )
    }

    private fun documentToStockBatch(doc: DocumentSnapshot): StockBatch? {
        if (!doc.exists()) return null
        val pending = doc.metadata.hasPendingWrites()
        val mapped = runCatching {
            doc.toObject(
                StockBatch::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            )
        }.getOrNull()
        if (mapped != null) {
            return mapped.copy(hasPendingWrites = pending)
        }
        val data = doc.data ?: return null
        return StockBatch(
            id = doc.id,
            workspaceId = data["workspaceId"]?.toString().orEmpty(),
            itemId = data["itemId"]?.toString().orEmpty(),
            itemName = data["itemName"]?.toString().orEmpty(),
            sku = data["sku"]?.toString().orEmpty(),
            warehouseId = data["warehouseId"]?.toString().orEmpty(),
            warehouseName = data["warehouseName"]?.toString().orEmpty(),
            batchNumber = data["batchNumber"]?.toString().orEmpty(),
            receivedDate = data["receivedDate"]?.toString().orEmpty(),
            manufactureDate = data["manufactureDate"]?.toString().orEmpty(),
            expiryDate = data["expiryDate"]?.toString().orEmpty(),
            quantity = (data["quantity"] as? Number)?.toDouble()?.let(::roundQty3) ?: 0.0,
            uom = data["uom"]?.toString().orEmpty().ifBlank { "kg" },
            packageSummary = data["packageSummary"]?.toString().orEmpty(),
            notes = data["notes"]?.toString().orEmpty(),
            updatedByUid = data["updatedByUid"]?.toString().orEmpty(),
            updatedByName = data["updatedByName"]?.toString().orEmpty(),
            createdAt = runCatching {
                doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }.getOrNull(),
            updatedAt = runCatching {
                doc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }.getOrNull(),
            hasPendingWrites = pending,
        )
    }

    private fun documentToCountHistory(doc: DocumentSnapshot): CountHistory? {
        if (!doc.exists()) return null
        val pending = doc.metadata.hasPendingWrites()
        val data = doc.data ?: return null

        val whRaw = data["warehouseBreakdown"] as? List<*>
        val warehouseBreakdown = whRaw.orEmpty().mapNotNull { entry ->
            val m = entry as? Map<*, *> ?: return@mapNotNull null
            WarehouseCountBreakdown(
                warehouseId = m["warehouseId"]?.toString().orEmpty(),
                warehouseName = m["warehouseName"]?.toString().orEmpty(),
                quantity = (m["quantity"] as? Number)?.toDouble()?.let(::roundQty3) ?: 0.0,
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
                quantity = (m["quantity"] as? Number)?.toDouble()?.let(::roundQty3) ?: 0.0,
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
                quantity = (m["quantity"] as? Number)?.toDouble()?.let(::roundQty3) ?: 0.0,
                uom = m["uom"]?.toString().orEmpty().ifBlank { "kg" },
                expiryStatus = m["expiryStatus"]?.toString().orEmpty().ifBlank {
                    if (expDate.isBlank()) BatchExpiryStatus.NO_EXPIRY.label else BatchExpiryStatus.VALID.label
                },
                packageSummary = m["packageSummary"]?.toString().orEmpty(),
            )
        }

        return CountHistory(
            id = doc.id,
            workspaceId = data["workspaceId"]?.toString().orEmpty(),
            itemId = data["itemId"]?.toString().orEmpty(),
            sku = data["sku"]?.toString().orEmpty(),
            itemName = data["itemName"]?.toString().orEmpty(),
            uom = data["uom"]?.toString().orEmpty().ifBlank { "pcs" },
            erpClosingBalance = (data["erpClosingBalance"] as? Number)?.toDouble()?.let(::roundQty3) ?: 0.0,
            physicalCountQty = (data["physicalCountQty"] as? Number)?.toDouble()?.let(::roundQty3) ?: 0.0,
            goodCountQty = (data["goodCountQty"] as? Number)?.toDouble()?.let(::roundQty3),
            damagedCountQty = (data["damagedCountQty"] as? Number)?.toDouble()?.let(::roundQty3),
            sessionId = data["sessionId"]?.toString().orEmpty(),
            sessionTitle = data["sessionTitle"]?.toString().orEmpty(),
            variance = (data["variance"] as? Number)?.toDouble()?.let(::roundQty3) ?: 0.0,
            status = data["status"]?.toString().orEmpty().ifBlank { "MATCH" },
            packageSummary = data["packageSummary"]?.toString().orEmpty(),
            warehouseBreakdown = warehouseBreakdown,
            locationBreakdown = locationBreakdown,
            batchBreakdown = batchBreakdown,
            countedByUid = data["countedByUid"]?.toString().orEmpty(),
            countedByName = data["countedByName"]?.toString().orEmpty(),
            notes = data["notes"]?.toString().orEmpty(),
            countedAt = runCatching {
                doc.getTimestamp("countedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }.getOrNull(),
            hasPendingWrites = pending,
        )
    }

    private fun documentToCountSession(doc: DocumentSnapshot): CountSession? {
        if (!doc.exists()) return null
        val pending = doc.metadata.hasPendingWrites()
        val mapped = runCatching {
            doc.toObject(
                CountSession::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            )
        }.getOrNull()
        if (mapped != null) {
            return mapped.copy(hasPendingWrites = pending)
        }
        val data = doc.data ?: return null
        return CountSession(
            id = doc.id,
            workspaceId = data["workspaceId"]?.toString().orEmpty(),
            title = data["title"]?.toString().orEmpty(),
            status = data["status"]?.toString().orEmpty().ifBlank { CountSessionStatus.ACTIVE.label },
            scopeWarehouseId = data["scopeWarehouseId"]?.toString().orEmpty(),
            scopeWarehouseName = data["scopeWarehouseName"]?.toString().orEmpty(),
            scopeCategory = data["scopeCategory"]?.toString().orEmpty(),
            scopeAbcClass = data["scopeAbcClass"]?.toString().orEmpty(),
            totalTargetSkus = (data["totalTargetSkus"] as? Number)?.toLong() ?: 0L,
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
    }

    private fun documentToTeamMessage(doc: DocumentSnapshot): TeamMessage? {
        if (!doc.exists()) return null
        val pending = doc.metadata.hasPendingWrites()
        val data = doc.data ?: return null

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
                erpClosingBalance = (m["erpClosingBalance"] as? Number)?.toDouble()?.let(::roundQty3) ?: 0.0,
                physicalCountQty = (m["physicalCountQty"] as? Number)?.toDouble()?.let(::roundQty3),
            )
        }

        return TeamMessage(
            id = doc.id,
            workspaceId = data["workspaceId"]?.toString().orEmpty(),
            senderUid = data["senderUid"]?.toString().orEmpty(),
            senderName = data["senderName"]?.toString().orEmpty(),
            text = data["text"]?.toString().orEmpty(),
            tag = data["tag"]?.toString().orEmpty().ifBlank { MessageTagPriority.NOTE.label },
            taggedItems = taggedItems,
            createdAt = runCatching {
                doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }.getOrNull(),
            hasPendingWrites = pending,
        )
    }

    companion object {
        private const val TAG = "InventoryRepository"
        private const val CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        private val random = SecureRandom()

        fun generateJoinCode(): String = buildString(6) {
            repeat(6) {
                append(CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)])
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
