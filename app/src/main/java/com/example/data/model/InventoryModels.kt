package com.example.data.model

import androidx.annotation.Keep
import com.example.util.QuantityAndSortUtils.isZeroQty
import com.example.util.QuantityAndSortUtils.roundQty3
import com.google.firebase.Timestamp
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val activeWorkspaceId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

enum class CountSessionStatus(val label: String) {
    ACTIVE("ACTIVE"),
    LOCKED("LOCKED"),
}

enum class AbcPriorityClass(
    val code: String,
    val title: String,
    val cadenceLabel: String,
    val description: String,
) {
    A(
        code = "A",
        title = "Class A · Critical",
        cadenceLabel = "Weekly Count",
        description = "High-value or fast-moving SKUs counted weekly",
    ),
    B(
        code = "B",
        title = "Class B · Standard",
        cadenceLabel = "Monthly Count",
        description = "Core inventory SKUs counted monthly",
    ),
    C(
        code = "C",
        title = "Class C · Consumables",
        cadenceLabel = "Quarterly Count",
        description = "Low-cost supplies & consumables counted quarterly",
    );

    companion object {
        fun fromRaw(raw: String?): AbcPriorityClass = when (raw?.trim()?.uppercase()) {
            "A" -> A
            "C" -> C
            else -> B
        }

        fun fromRawOrNull(raw: String?): AbcPriorityClass? = when (raw?.trim()?.uppercase()) {
            "A" -> A
            "B" -> B
            "C" -> C
            else -> null
        }
    }
}

@Keep
@IgnoreExtraProperties
data class Workspace(
    @DocumentId val id: String = "",
    val name: String = "",
    val ownerId: String = "",
    val joinCode: String = "",
    val memberUids: List<String> = emptyList(),
    val memberNames: Map<String, String> = emptyMap(),
    val blockedMemberUids: List<String> = emptyList(),
    val supervisorUids: List<String> = emptyList(),
    val teamAllowedModules: List<String>? = null,
    val memberCount: Long = 1L,
    val blindCountMode: Boolean = false,
    val varianceTolerancePct: Double = DEFAULT_VARIANCE_TOLERANCE_PCT,
    val activeSessionId: String = "",
    val activeSessionTitle: String = "",
    val activeSessionStatus: String = CountSessionStatus.ACTIVE.label,
    val activeSessionScopeWarehouseId: String = "",
    val activeSessionScopeWarehouseName: String = "",
    val activeSessionScopeCategory: String = "",
    val activeSessionScopeAbcClass: String = "",
    val activeSessionStartedAt: Timestamp? = null,
    val activeSessionLockedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    @get:Exclude val hasPendingWrites: Boolean = false,
    @get:Exclude val defaultWarehouseCreated: Boolean = true,
) {
    @get:Exclude
    val isSessionLocked: Boolean
        get() = activeSessionStatus.equals(CountSessionStatus.LOCKED.label, ignoreCase = true)

    @get:Exclude
    val resolvedSessionTitle: String
        get() = activeSessionTitle.ifBlank { "Continuous Stocktake" }

    @get:Exclude
    val resolvedVarianceTolerancePct: Double
        get() = varianceTolerancePct
            .takeIf { it.isFinite() && it in MIN_VARIANCE_TOLERANCE_PCT..MAX_VARIANCE_TOLERANCE_PCT }
            ?: DEFAULT_VARIANCE_TOLERANCE_PCT

    fun isOwner(uid: String): Boolean = uid.isNotBlank() && ownerId == uid

    fun isMemberBlocked(uid: String): Boolean =
        uid.isNotBlank() && !isOwner(uid) && uid in blockedMemberUids

    fun isSupervisor(uid: String): Boolean =
        uid.isNotBlank() && !isOwner(uid) && uid in memberUids && !isMemberBlocked(uid) && uid in supervisorUids

    fun isSupervisorOrOwner(uid: String): Boolean =
        isOwner(uid) || isSupervisor(uid)

    fun resolvedTeamAllowedModules(): Set<String> =
        teamAllowedModules
            ?.filter { it in CONFIGURABLE_TEAM_MODULES }
            ?.toSet()
            ?: DEFAULT_TEAM_ALLOWED_MODULES.toSet()

    fun isDestinationAllowed(uid: String, destinationName: String): Boolean {
        if (uid.isBlank() || isMemberBlocked(uid)) return false
        if (isSupervisorOrOwner(uid)) return true
        if (destinationName in ALWAYS_ALLOWED_MEMBER_UTILITY_DESTINATIONS) return true
        return destinationName in resolvedTeamAllowedModules()
    }

    fun memberDisplayName(uid: String): String =
        memberNames[uid]?.trim()?.takeIf { it.isNotBlank() }
            ?: if (uid == ownerId) "Admin (${uid.take(6)})" else "Member (${uid.take(6)})"

    fun nonOwnerMemberUids(): List<String> =
        memberUids.filter { it.isNotBlank() && it != ownerId }

    companion object {
        val DEFAULT_TEAM_ALLOWED_MODULES: List<String> = listOf(
            "STOCK_COUNT",
            "BATCHES",
            "TEAM_CHAT",
        )

        val CONFIGURABLE_TEAM_MODULES: List<String> = listOf(
            "STOCK_COUNT",
            "BATCHES",
            "TEAM_CHAT",
            "INVENTORY",
            "COUNT_HISTORY",
            "WAREHOUSES",
        )

        val ALWAYS_ALLOWED_MEMBER_UTILITY_DESTINATIONS: Set<String> = setOf(
            "TEAM",
            "SETTINGS",
            "USER_GUIDE",
        )

        const val DEFAULT_VARIANCE_TOLERANCE_PCT = 5.0
        const val MIN_VARIANCE_TOLERANCE_PCT = 0.1
        const val MAX_VARIANCE_TOLERANCE_PCT = 100.0
    }
}

@Keep
@IgnoreExtraProperties
data class CountSession(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val title: String = "",
    val status: String = CountSessionStatus.ACTIVE.label,
    val scopeWarehouseId: String = "",
    val scopeWarehouseName: String = "",
    val scopeCategory: String = "",
    val scopeAbcClass: String = "",
    val totalTargetSkus: Long = 0L,
    val startedByUid: String = "",
    val startedByName: String = "",
    val lockedByUid: String = "",
    val lockedByName: String = "",
    @ServerTimestamp val startedAt: Timestamp? = null,
    val lockedAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    @get:Exclude val hasPendingWrites: Boolean = false,
) {
    @get:Exclude
    val isLocked: Boolean
        get() = status.equals(CountSessionStatus.LOCKED.label, ignoreCase = true)
}

@Keep
@IgnoreExtraProperties
data class WorkspaceInvite(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val workspaceName: String = "",
    val ownerId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class Warehouse(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val code: String = "",
    val name: String = "",
    val location: String = "",
    val managerName: String = "",
    val isDefault: Boolean = false,
    val notes: String = "",
    val updatedByUid: String = "",
    val updatedByName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    @get:Exclude val hasPendingWrites: Boolean = false,
)

enum class CountVarianceStatus(val label: String) {
    UNCOUNTED("Uncounted"),
    MATCH("Match (0)"),
    SHORTAGE("Short (-)"),
    OVERAGE("Extra (+)"),
}

enum class VarianceReasonCode(val label: String) {
    UNRECORDED_ISSUE("Unrecorded Issue / Usage"),
    SPILLAGE_EVAPORATION("Spillage / Evaporation / Loss"),
    DAMAGED_CONTAINER("Damaged / Leaking Container"),
    WRONG_RACK_MOVE("Wrong Rack / Location Move"),
    PREVIOUS_COUNT_ERROR("Previous Count Error"),
    OTHER("Other (See Note)");

    companion object {
        val allLabels: List<String> = entries.map { it.label }

        fun isValidLabel(raw: String): Boolean = entries.any { it.label == raw.trim() }
    }
}

@Keep
@IgnoreExtraProperties
data class InventoryItem(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val warehouseId: String = "",
    val warehouseName: String = "",
    val name: String = "",
    val sku: String = "",
    val category: String = "General",
    val subCategory: String = "",
    val specifications: String = "",
    val abcClass: String = "B",
    val location: String = "",
    val uom: String = "pcs",
    val qtyOfPkg: Double = 1.0,
    val inStockQty: Double = 0.0,
    val minOrderQty: Double = 0.0,
    val countNotes: String = "",
    val notes: String = "",
    val physicalCountQty: Double? = null,
    val goodCountQty: Double? = null,
    val damagedCountQty: Double? = null,
    val countSessionId: String = "",
    val countSessionTitle: String = "",
    val packageSummary: String = "",
    val locationCounts: List<LocationCountBreakdown> = emptyList(),
    val varianceReason: String = "",
    val recountRequired: Boolean = false,
    val recountVerifiedByUid: String = "",
    val recountVerifiedByName: String = "",
    val recountVerifiedAt: Timestamp? = null,
    val countedByUid: String = "",
    val countedByName: String = "",
    val lastCountedAt: Timestamp? = null,
    val updatedByUid: String = "",
    val updatedByName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    @get:Exclude val hasPendingWrites: Boolean = false,
) {
    @get:Exclude
    val resolvedAbcClass: AbcPriorityClass
        get() = AbcPriorityClass.fromRaw(abcClass)

    @get:Exclude
    val isCounted: Boolean
        get() = physicalCountQty != null

    @get:Exclude
    val hasGoodDamagedSplit: Boolean
        get() = isCounted && (goodCountQty != null || damagedCountQty != null)

    @get:Exclude
    val effectiveGoodCountQty: Double?
        get() = physicalCountQty?.let { total ->
            when {
                goodCountQty != null -> roundQty3(goodCountQty.coerceAtLeast(0.0))
                damagedCountQty != null -> roundQty3((total - damagedCountQty).coerceAtLeast(0.0))
                else -> roundQty3(total.coerceAtLeast(0.0))
            }
        }

    @get:Exclude
    val effectiveDamagedCountQty: Double?
        get() = physicalCountQty?.let {
            roundQty3((damagedCountQty ?: 0.0).coerceAtLeast(0.0))
        }

    @get:Exclude
    val countVariance: Double?
        get() = physicalCountQty?.let { roundQty3(it - inStockQty) }

    @get:Exclude
    val variancePct: Double?
        get() {
            val v = countVariance ?: return null
            if (isZeroQty(v)) return 0.0
            if (inStockQty <= 0.0) return 100.0
            return kotlin.math.abs(v) / inStockQty * 100.0
        }

    @get:Exclude
    val varianceStatus: CountVarianceStatus
        get() {
            val v = countVariance ?: return CountVarianceStatus.UNCOUNTED
            return when {
                isZeroQty(v) -> CountVarianceStatus.MATCH
                v < 0.0 -> CountVarianceStatus.SHORTAGE
                else -> CountVarianceStatus.OVERAGE
            }
        }

    @get:Exclude
    val hasVariance: Boolean
        get() = varianceStatus == CountVarianceStatus.SHORTAGE || varianceStatus == CountVarianceStatus.OVERAGE

    @get:Exclude
    val packageCount: Double
        get() = roundQty3(if (qtyOfPkg > 1.0) inStockQty / qtyOfPkg else inStockQty)

    @get:Exclude
    val isOutOfStock: Boolean
        get() = roundQty3(inStockQty) <= 0.0

    @get:Exclude
    val effectiveStockForReorder: Double
        get() = roundQty3((physicalCountQty ?: inStockQty).coerceAtLeast(0.0))

    @get:Exclude
    val isLowStockForReorder: Boolean
        get() = minOrderQty > 0.0 && !isZeroQty(minOrderQty) && effectiveStockForReorder < minOrderQty - 0.0005
}

enum class BatchExpiryStatus(val label: String) {
    EXPIRED("Expired"),
    EXPIRING_SOON("Expiring Soon"),
    VALID("Valid"),
    NO_EXPIRY("No Expiry / By Received Date"),
}

@Keep
@IgnoreExtraProperties
data class StockBatch(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val itemId: String = "",
    val itemName: String = "",
    val sku: String = "",
    val warehouseId: String = "",
    val warehouseName: String = "",
    val batchNumber: String = "",
    val receivedDate: String = "",
    val manufactureDate: String = "",
    val expiryDate: String = "",
    val quantity: Double = 0.0,
    val uom: String = "kg",
    val packageSummary: String = "",
    val notes: String = "",
    val updatedByUid: String = "",
    val updatedByName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    @get:Exclude val hasPendingWrites: Boolean = false,
) {
    @get:Exclude
    val expiryStatus: BatchExpiryStatus
        get() = computeExpiryStatus(expiryDate)

    @get:Exclude
    val daysUntilExpiry: Long?
        get() = computeDaysUntilExpiry(expiryDate)

    companion object {
        private val ISO_REGEX = Regex("^(\\d{4})-(\\d{2})-(\\d{2})$")

        private const val MILLIS_PER_DAY = 1000L * 60L * 60L * 24L

        fun computeDaysUntilExpiry(expiryDate: String): Long? =
            computeDaysUntilExpiry(
                expiryDate = expiryDate,
                referenceMillis = System.currentTimeMillis(),
                timeZone = java.util.TimeZone.getDefault(),
            )

        internal fun computeDaysUntilExpiry(
            expiryDate: String,
            referenceMillis: Long,
            timeZone: java.util.TimeZone = java.util.TimeZone.getDefault(),
        ): Long? {
            val match = ISO_REGEX.matchEntire(expiryDate.trim()) ?: return null
            return try {
                val year = match.groupValues[1].toInt()
                val month = match.groupValues[2].toInt() - 1
                val day = match.groupValues[3].toInt()
                val utc = java.util.TimeZone.getTimeZone("UTC")
                val targetUtc = java.util.Calendar.getInstance(utc).apply {
                    clear()
                    isLenient = false
                    set(year, month, day, 0, 0, 0)
                }
                // Force strict calendar date validation (e.g., reject invalid month/day)
                val targetMillis = targetUtc.timeInMillis

                val todayLocal = java.util.Calendar.getInstance(timeZone).apply {
                    timeInMillis = referenceMillis
                }
                val todayUtc = java.util.Calendar.getInstance(utc).apply {
                    clear()
                    set(
                        todayLocal.get(java.util.Calendar.YEAR),
                        todayLocal.get(java.util.Calendar.MONTH),
                        todayLocal.get(java.util.Calendar.DAY_OF_MONTH),
                        0,
                        0,
                        0,
                    )
                }
                (targetMillis - todayUtc.timeInMillis) / MILLIS_PER_DAY
            } catch (_: Exception) {
                null
            }
        }

        fun computeExpiryStatus(expiryDate: String): BatchExpiryStatus {
            if (expiryDate.trim().isBlank()) return BatchExpiryStatus.NO_EXPIRY
            val days = computeDaysUntilExpiry(expiryDate) ?: return BatchExpiryStatus.VALID
            return when {
                days < 0L -> BatchExpiryStatus.EXPIRED
                days <= 30L -> BatchExpiryStatus.EXPIRING_SOON
                else -> BatchExpiryStatus.VALID
            }
        }

        fun todayIsoDate(): String = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
            .format(java.util.Date())
    }
}

@Keep
@IgnoreExtraProperties
data class StockActivity(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val itemId: String = "",
    val itemName: String = "",
    val action: String = ActivityAction.EDITED.value,
    val delta: Double = 0.0,
    val resultingQty: Double = 0.0,
    val actorUid: String = "",
    val actorName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @get:Exclude val hasPendingWrites: Boolean = false,
)

enum class ActivityAction(val value: String) {
    CREATED("CREATED"),
    RESTOCKED("RESTOCKED"),
    DEDUCTED("DEDUCTED"),
    EDITED("EDITED"),
    DELETED("DELETED"),
    MEMBER_JOINED("MEMBER_JOINED"),
}

@Keep
@IgnoreExtraProperties
data class LocationCountBreakdown(
    val locationName: String = "",
    val warehouseId: String = "",
    val warehouseName: String = "",
    val quantity: Double = 0.0,
    val uom: String = "pcs",
    val packageSummary: String = "",
)

@Keep
@IgnoreExtraProperties
data class WarehouseCountBreakdown(
    val warehouseId: String = "",
    val warehouseName: String = "",
    val quantity: Double = 0.0,
    val uom: String = "pcs",
)

@Keep
@IgnoreExtraProperties
data class BatchCountBreakdown(
    val batchNumber: String = "",
    val receivedDate: String = "",
    val manufactureDate: String = "",
    val expiryDate: String = "",
    val warehouseId: String = "",
    val warehouseName: String = "",
    val quantity: Double = 0.0,
    val uom: String = "kg",
    val expiryStatus: String = BatchExpiryStatus.VALID.label,
    val packageSummary: String = "",
) {
    @get:Exclude
    val expiryStatusEnum: BatchExpiryStatus
        get() = when {
            expiryStatus.equals(BatchExpiryStatus.EXPIRED.label, ignoreCase = true) -> BatchExpiryStatus.EXPIRED
            expiryStatus.equals(BatchExpiryStatus.EXPIRING_SOON.label, ignoreCase = true) -> BatchExpiryStatus.EXPIRING_SOON
            expiryStatus.equals(BatchExpiryStatus.NO_EXPIRY.label, ignoreCase = true) ||
                expiryStatus.equals("No Expiry", ignoreCase = true) ||
                expiryDate.isBlank() -> BatchExpiryStatus.NO_EXPIRY
            else -> BatchExpiryStatus.VALID
        }
}

@Keep
@IgnoreExtraProperties
data class CountHistory(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val itemId: String = "",
    val sku: String = "",
    val itemName: String = "",
    val uom: String = "pcs",
    val erpClosingBalance: Double = 0.0,
    val physicalCountQty: Double = 0.0,
    val goodCountQty: Double? = null,
    val damagedCountQty: Double? = null,
    val sessionId: String = "",
    val sessionTitle: String = "",
    val variance: Double = 0.0,
    val status: String = "MATCH",
    val packageSummary: String = "",
    val warehouseBreakdown: List<WarehouseCountBreakdown> = emptyList(),
    val locationBreakdown: List<LocationCountBreakdown> = emptyList(),
    val batchBreakdown: List<BatchCountBreakdown> = emptyList(),
    val varianceReason: String = "",
    val recountRequired: Boolean = false,
    val countedByUid: String = "",
    val countedByName: String = "",
    val notes: String = "",
    @ServerTimestamp val countedAt: Timestamp? = null,
    @get:Exclude val hasPendingWrites: Boolean = false,
) {
    @get:Exclude
    val hasGoodDamagedSplit: Boolean
        get() = goodCountQty != null || damagedCountQty != null

    @get:Exclude
    val effectiveGoodCountQty: Double
        get() = when {
            goodCountQty != null -> roundQty3(goodCountQty.coerceAtLeast(0.0))
            damagedCountQty != null -> roundQty3((physicalCountQty - damagedCountQty).coerceAtLeast(0.0))
            else -> roundQty3(physicalCountQty.coerceAtLeast(0.0))
        }

    @get:Exclude
    val effectiveDamagedCountQty: Double
        get() = roundQty3((damagedCountQty ?: 0.0).coerceAtLeast(0.0))

    @get:Exclude
    val varianceStatus: CountVarianceStatus
        get() = when (status) {
            "SHORT" -> CountVarianceStatus.SHORTAGE
            "EXTRA" -> CountVarianceStatus.OVERAGE
            "MATCH" -> CountVarianceStatus.MATCH
            else -> when {
                isZeroQty(variance) -> CountVarianceStatus.MATCH
                variance < 0.0 -> CountVarianceStatus.SHORTAGE
                else -> CountVarianceStatus.OVERAGE
            }
        }

    @get:Exclude
    val statusLabel: String
        get() = varianceStatus.label
}

enum class MessageTagPriority(val label: String) {
    NOTE("Note"),
    SHORTAGE_ALERT("Shortage Alert"),
    EXPIRY_WARNING("Expiry Warning"),
    URGENT("Urgent"),
}

@Keep
@IgnoreExtraProperties
data class TaggedItemRef(
    val itemId: String = "",
    val sku: String = "",
    val itemName: String = "",
    val uom: String = "pcs",
    val erpClosingBalance: Double = 0.0,
    val physicalCountQty: Double? = null,
)

@Keep
@IgnoreExtraProperties
data class SharedScanItemRef(
    val itemId: String = "",
    val sku: String = "",
    val itemName: String = "",
    val qty: String = "",
    val uom: String = "",
    val warehouseName: String = "",
    val batchNumber: String = "",
    val expiryDate: String = "",
)

@Keep
@IgnoreExtraProperties
data class SharedScanPage(
    @DocumentId val id: String = "",
    val bytes: Blob? = null,
    val contentType: String = "image/jpeg",
    val width: Int = 0,
    val height: Int = 0,
    val expireAt: Timestamp? = null,
) {
    @get:Exclude
    val pageIndex: Int
        get() = id.toIntOrNull() ?: 0
}

@Keep
@IgnoreExtraProperties
data class TeamMessage(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val senderUid: String = "",
    val senderName: String = "",
    val text: String = "",
    val tag: String = MessageTagPriority.NOTE.label,
    val taggedItems: List<TaggedItemRef> = emptyList(),
    val scanTitle: String = "",
    val scanPageCount: Int = 0,
    val attachedScanItems: List<SharedScanItemRef> = emptyList(),
    val expireAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @get:Exclude val hasPendingWrites: Boolean = false,
) {
    @get:Exclude
    val tagEnum: MessageTagPriority
        get() = MessageTagPriority.entries.firstOrNull {
            it.label.equals(tag, ignoreCase = true) || it.name.equals(tag, ignoreCase = true)
        } ?: MessageTagPriority.NOTE

    @get:Exclude
    val hasSharedScan: Boolean
        get() = scanPageCount > 0
}

data class CsvItemDraft(
    val name: String,
    val sku: String,
    val warehouseName: String = "",
    val category: String = "General",
    val subCategory: String = "",
    val specifications: String = "",
    val location: String = "",
    val uom: String = "pcs",
    val qtyOfPkg: Double = 1.0,
    val inStockQty: Double = 0.0,
    val notes: String = "",
)

data class SyncSnapshot<T>(
    val data: T,
    val isFromCache: Boolean,
    val hasPendingWrites: Boolean,
)
