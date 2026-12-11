package com.example.util

import com.example.data.model.BatchExpiryStatus
import com.example.data.model.InventoryItem
import com.example.data.model.LocationCountBreakdown
import com.example.data.model.StockBatch
import com.example.data.model.Workspace
import com.example.util.QuantityAndSortUtils.isZeroQty
import com.example.util.QuantityAndSortUtils.roundQty3
import kotlin.math.abs

data class AuditIncompleteItemWarning(
    val item: InventoryItem,
    val missingBatch: Boolean,
    val missingLocation: Boolean,
)

data class AuditReadinessReport(
    val totalSkus: Int = 0,
    val countedSkus: Int = 0,
    val pendingSkus: List<InventoryItem> = emptyList(),
    val recountRequiredItems: List<InventoryItem> = emptyList(),
    val incompleteWarnings: List<AuditIncompleteItemWarning> = emptyList(),
    val scopedPendingCount: Int? = null,
) {
    val isReadyToLock: Boolean
        get() = pendingSkus.isEmpty() && recountRequiredItems.isEmpty() && incompleteWarnings.isEmpty()
}

object AuditAndMergeUtils {

    private const val RECENT_TEAMMATE_WINDOW_MS = 5 * 60 * 1000L
    private const val CLOCK_SKEW_TOLERANCE_MS = 60 * 1000L

    fun computeVariancePct(erpClosingQty: Double, physicalCountQty: Double): Double {
        val diff = abs(roundQty3(physicalCountQty - erpClosingQty))
        if (isZeroQty(diff)) return 0.0
        val base = roundQty3(erpClosingQty.coerceAtLeast(0.0))
        if (base <= 0.0) return 100.0
        return (diff / base) * 100.0
    }

    fun exceedsTolerancePct(
        erpClosingQty: Double,
        physicalCountQty: Double,
        tolerancePct: Double = Workspace.DEFAULT_VARIANCE_TOLERANCE_PCT,
    ): Boolean {
        val safeTolerance = tolerancePct.takeIf { it.isFinite() && it > 0.0 }
            ?: Workspace.DEFAULT_VARIANCE_TOLERANCE_PCT
        val diff = abs(roundQty3(physicalCountQty - erpClosingQty))
        if (isZeroQty(diff)) return false
        val base = roundQty3(erpClosingQty.coerceAtLeast(0.0))
        if (base <= 0.0) return true
        val pct = (diff / base) * 100.0
        return pct > safeTolerance + 1e-6
    }

    /**
     * Sorts batches using FEFO (First-Expired, First-Out):
     * earliest ISO expiryDate first, placing non-expiring batches cleanly below expiring ones.
     */
    fun sortBatchesFefo(batches: List<StockBatch>): List<StockBatch> = batches.sortedWith(
        compareBy<StockBatch> { if (it.expiryDate.trim().isBlank()) 1 else 0 }
            .thenBy { it.expiryDate.trim().ifBlank { "9999-99-99" } }
            .thenBy { it.receivedDate.trim().ifBlank { "9999-99-99" } }
            .thenBy { it.batchNumber.trim().uppercase() }
            .thenBy { it.id }
    )

    /**
     * Identifies the primary active FEFO lot ID for an SKU:
     * earliest-expiring active (non-expired, qty > 0, non-blank expiryDate) batch.
     */
    fun findPrimaryFefoBatchId(batches: List<StockBatch>): String? =
        sortBatchesFefo(batches)
            .firstOrNull { lot ->
                lot.id.isNotBlank() &&
                    lot.quantity > 0.0 &&
                    !isZeroQty(lot.quantity) &&
                    lot.expiryDate.trim().isNotBlank() &&
                    lot.expiryStatus != BatchExpiryStatus.EXPIRED
            }
            ?.id

    fun findPrimaryFefoBatchIdsByItemId(batches: List<StockBatch>): Set<String> =
        batches
            .groupBy { it.itemId }
            .values
            .mapNotNull { itemLots -> findPrimaryFefoBatchId(itemLots) }
            .toSet()

    fun buildAuditReadinessReport(
        items: List<InventoryItem>,
        batchesByItemId: Map<String, List<StockBatch>>,
        activeWorkspace: Workspace? = null,
    ): AuditReadinessReport {
        val pendingSkus = items.filter { !it.isCounted }
        val countedItems = items.filter { it.isCounted }
        val recountRequiredItems = countedItems
            .filter { it.recountRequired }
            .sortedWith(
                compareByDescending<InventoryItem> { kotlin.math.abs(it.countVariance ?: 0.0) }
                    .thenBy { it.sku.uppercase() }
                    .thenBy { it.name.lowercase() }
            )

        val incompleteWarnings = countedItems.mapNotNull { item ->
            val hasPrimaryLocation = item.location.trim().isNotBlank()
            val hasLocationRow = item.locationCounts.any { it.locationName.trim().isNotBlank() }
            val missingLocation = !hasPrimaryLocation && !hasLocationRow

            val itemBatches = batchesByItemId[item.id].orEmpty()
            val hasValidBatch = itemBatches.any { it.batchNumber.trim().isNotBlank() }
            val hasBlankBatchNumber = itemBatches.any { it.batchNumber.trim().isBlank() }
            val missingBatch = !hasValidBatch || hasBlankBatchNumber

            if (missingLocation || missingBatch) {
                AuditIncompleteItemWarning(
                    item = item,
                    missingBatch = missingBatch,
                    missingLocation = missingLocation,
                )
            } else {
                null
            }
        }.sortedWith(
            compareByDescending<AuditIncompleteItemWarning> { it.missingLocation && it.missingBatch }
                .thenByDescending { it.missingLocation }
                .thenByDescending { it.missingBatch }
                .thenBy { it.item.sku.uppercase() }
                .thenBy { it.item.name.lowercase() }
        )

        val scopeWhId = activeWorkspace?.activeSessionScopeWarehouseId?.trim().orEmpty()
        val scopeCategory = activeWorkspace?.activeSessionScopeCategory?.trim().orEmpty()
        val scopeAbc = activeWorkspace?.activeSessionScopeAbcClass?.trim().orEmpty()
        val hasScope = scopeWhId.isNotBlank() || scopeCategory.isNotBlank() || scopeAbc.isNotBlank()
        val scopedPendingCount = if (hasScope) {
            pendingSkus.count { item ->
                val matchesWh = scopeWhId.isBlank() ||
                    item.warehouseId == scopeWhId ||
                    item.locationCounts.any { it.warehouseId == scopeWhId }
                val matchesCat = scopeCategory.isBlank() ||
                    item.category.equals(scopeCategory, ignoreCase = true)
                val matchesAbc = scopeAbc.isBlank() ||
                    item.resolvedAbcClass.code.equals(scopeAbc, ignoreCase = true)
                matchesWh && matchesCat && matchesAbc
            }
        } else {
            null
        }

        return AuditReadinessReport(
            totalSkus = items.size,
            countedSkus = countedItems.size,
            pendingSkus = pendingSkus,
            recountRequiredItems = recountRequiredItems,
            incompleteWarnings = incompleteWarnings,
            scopedPendingCount = scopedPendingCount,
        )
    }

    fun locationMergeKey(locationName: String, warehouseId: String): String =
        "${locationName.trim().lowercase()}|${warehouseId.trim()}"

    private fun toIndexedLocationMap(
        locations: List<LocationCountBreakdown>,
    ): LinkedHashMap<String, LocationCountBreakdown> {
        val result = LinkedHashMap<String, LocationCountBreakdown>()
        val countsByBaseKey = HashMap<String, Int>()
        locations
            .filter { it.locationName.trim().isNotBlank() }
            .forEach { loc ->
                val baseKey = locationMergeKey(loc.locationName, loc.warehouseId)
                val occurrence = countsByBaseKey[baseKey] ?: 0
                countsByBaseKey[baseKey] = occurrence + 1
                result["$baseKey#$occurrence"] = loc
            }
        return result
    }

    private fun allocateNextIndexedKey(
        baseKey: String,
        existingMap: Map<String, LocationCountBreakdown>,
    ): String {
        var idx = 0
        while (existingMap.containsKey("$baseKey#$idx")) {
            idx++
        }
        return "$baseKey#$idx"
    }

    private fun locationsStructurallyEqual(
        a: LocationCountBreakdown,
        b: LocationCountBreakdown,
    ): Boolean = a.locationName.trim().equals(b.locationName.trim(), ignoreCase = true) &&
        a.warehouseId.trim() == b.warehouseId.trim() &&
        a.warehouseName.trim() == b.warehouseName.trim() &&
        isZeroQty(a.quantity - b.quantity) &&
        a.packageSummary.trim() == b.packageSummary.trim()

    /**
     * Merges concurrent Location-Wise edits across multiple phones without overwriting rows
     * saved simultaneously by other workers, while allowing the same location (e.g. D-1)
     * to be entered and saved multiple times as separate location count lines.
     */
    fun mergeLocationCountsConcurrent(
        serverLocations: List<LocationCountBreakdown>,
        incomingLocations: List<LocationCountBreakdown>,
        initialLocations: List<LocationCountBreakdown>,
        allowFlatFallbackQty: Double? = null,
        fallbackLocationName: String = "",
        fallbackWarehouseId: String = "",
        fallbackWarehouseName: String = "",
        fallbackUom: String = "pcs",
        fallbackPackageSummary: String = "",
    ): List<LocationCountBreakdown> {
        val mergedMap = toIndexedLocationMap(serverLocations)
        val initialMap = toIndexedLocationMap(initialLocations)
        val incomingMap = toIndexedLocationMap(incomingLocations)

        // Remove locations that existed when this worker opened the sheet and were explicitly deleted
        initialMap.keys.forEach { initialKey ->
            if (!incomingMap.containsKey(initialKey)) {
                mergedMap.remove(initialKey)
            }
        }

        // Apply only additions or edits made by this worker; preserve untouched server rows.
        // For brand-new additions (not present in initialMap), allocate the next free occurrence index
        // if another worker concurrently inserted an extra row for the same location.
        incomingMap.forEach { (key, incomingLoc) ->
            val initialLoc = initialMap[key]
            if (initialLoc == null) {
                val baseKey = locationMergeKey(incomingLoc.locationName, incomingLoc.warehouseId)
                val targetKey = if (mergedMap.containsKey(key)) {
                    allocateNextIndexedKey(baseKey, mergedMap)
                } else {
                    key
                }
                mergedMap[targetKey] = incomingLoc
            } else {
                val wasChangedByWorker = !locationsStructurallyEqual(incomingLoc, initialLoc)
                if (wasChangedByWorker || !mergedMap.containsKey(key)) {
                    mergedMap[key] = incomingLoc
                }
            }
        }

        // If worker submitted a direct flat count without location rows while another phone saved a location row,
        // preserve both by attributing the flat entry rather than wiping the concurrent location row.
        if (incomingMap.isEmpty() &&
            initialMap.isEmpty() &&
            mergedMap.isNotEmpty() &&
            allowFlatFallbackQty != null &&
            allowFlatFallbackQty > 0.0
        ) {
            val cleanUom = fallbackUom.trim().ifBlank { "pcs" }.take(24)
            val fallbackName = fallbackLocationName.trim().ifBlank { "General Floor" }.take(60)
            val fallbackBaseKey = locationMergeKey(fallbackName, fallbackWarehouseId)
            val hasFallbackConflict = mergedMap.keys.any { it.startsWith("$fallbackBaseKey#") }
            val targetName = if (hasFallbackConflict) {
                "Additional Count"
            } else {
                fallbackName
            }
            val finalKey = allocateNextIndexedKey(
                locationMergeKey(targetName, fallbackWarehouseId),
                mergedMap,
            )
            mergedMap[finalKey] = LocationCountBreakdown(
                locationName = targetName,
                warehouseId = fallbackWarehouseId.trim().take(128),
                warehouseName = fallbackWarehouseName.trim().take(60),
                quantity = roundQty3(allowFlatFallbackQty.coerceIn(0.0, 100_000_000.0)),
                uom = cleanUom,
                packageSummary = fallbackPackageSummary.trim().take(160),
            )
        }

        return mergedMap.values.take(100)
    }

    /**
     * Returns a subtle notice banner string when another team member updated this SKU within
     * the last 5 minutes, or null if counted by the current user, uncounted, or older than 5 min.
     */
    fun formatRecentTeammateCountBanner(
        item: InventoryItem,
        currentUserId: String,
        nowMillis: Long = System.currentTimeMillis(),
    ): String? {
        if (!item.isCounted) return null
        val actorUid = item.countedByUid.trim()
        if (actorUid.isBlank() || actorUid == currentUserId.trim()) return null
        val countedAtMs = item.lastCountedAt?.toDate()?.time ?: return null
        val deltaMs = nowMillis - countedAtMs
        if (deltaMs < -CLOCK_SKEW_TOLERANCE_MS || deltaMs > RECENT_TEAMMATE_WINDOW_MS) return null

        val actorName = item.countedByName.trim().ifBlank { "Teammate" }
        val safeDelta = abs(deltaMs)
        return if (safeDelta < 60_000L) {
            "Recently counted by $actorName just now"
        } else {
            val mins = (safeDelta / 60_000L).coerceIn(1L, 5L)
            "Recently counted by $actorName $mins min ago"
        }
    }

    /**
     * Finds an existing batch with the same trimmed case-insensitive Batch/Lot Number
     * for the same SKU and Warehouse, excluding [excludeBatchId] (when editing an existing lot).
     */
    fun findDuplicateBatch(
        batches: List<StockBatch>,
        itemId: String,
        batchNumber: String,
        warehouseId: String,
        warehouseName: String,
        excludeBatchId: String = "",
    ): StockBatch? {
        val cleanBatch = batchNumber.trim()
        val cleanItemId = itemId.trim()
        if (cleanBatch.isBlank() || cleanItemId.isBlank()) return null

        val cleanWhId = warehouseId.trim()
        val cleanWhName = warehouseName.trim()

        return batches.firstOrNull { candidate ->
            if (excludeBatchId.isNotBlank() && candidate.id == excludeBatchId) return@firstOrNull false
            if (candidate.itemId.trim() != cleanItemId) return@firstOrNull false
            if (!candidate.batchNumber.trim().equals(cleanBatch, ignoreCase = true)) return@firstOrNull false

            val candWhId = candidate.warehouseId.trim()
            val candWhName = candidate.warehouseName.trim()
            when {
                cleanWhId.isNotBlank() && candWhId.isNotBlank() -> cleanWhId == candWhId
                cleanWhName.isNotBlank() && candWhName.isNotBlank() -> cleanWhName.equals(candWhName, ignoreCase = true)
                else -> cleanWhId == candWhId && cleanWhName.equals(candWhName, ignoreCase = true)
            }
        }
    }
}
