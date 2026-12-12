package com.example.util

import com.example.data.model.InventoryItem
import com.example.data.model.LocationCountBreakdown
import com.example.data.model.StockBatch
import com.example.data.model.Warehouse
import com.example.util.QuantityAndSortUtils.roundQty3
import java.util.Locale

data class WarehouseAggregates(
    val itemCountByWarehouse: Map<String, Int>,
    val stockUnitsByWarehouse: Map<String, Double>,
    val unassignedItemsCount: Int,
)

/**
 * Pure warehouse resolution and matching helpers shared across Dashboard, Warehouses,
 * Inventory, Stock Count, and Setup screens.
 *
 * Strictly avoids falling back to the default ("Main Warehouse") when an item's warehouse
 * is blank, unmatched, or assigned to a separate depot by name/code.
 */
object WarehouseMatchUtils {

    fun resolveWarehouseByIdOrName(
        rawId: String,
        rawName: String,
        warehouses: List<Warehouse>,
    ): Warehouse? {
        if (warehouses.isEmpty()) return null
        val cleanId = rawId.trim()
        val cleanName = rawName.trim()

        if (cleanId.isNotBlank()) {
            warehouses.firstOrNull { it.id.trim() == cleanId }?.let { return it }
            warehouses.firstOrNull {
                it.code.isNotBlank() && it.code.trim().equals(cleanId, ignoreCase = true)
            }?.let { return it }
        }

        if (cleanName.isNotBlank()) {
            warehouses.firstOrNull {
                it.name.trim().equals(cleanName, ignoreCase = true)
            }?.let { return it }
            warehouses.firstOrNull {
                it.code.isNotBlank() && it.code.trim().equals(cleanName, ignoreCase = true)
            }?.let { return it }
        }

        return null
    }

    fun resolveWarehouseForItem(
        item: InventoryItem,
        warehouses: List<Warehouse>,
    ): Warehouse? = resolveWarehouseByIdOrName(
        rawId = item.warehouseId,
        rawName = item.warehouseName,
        warehouses = warehouses,
    )

    fun resolveWarehouseForLocation(
        location: LocationCountBreakdown,
        warehouses: List<Warehouse>,
    ): Warehouse? = resolveWarehouseByIdOrName(
        rawId = location.warehouseId,
        rawName = location.warehouseName,
        warehouses = warehouses,
    )

    fun resolveWarehouseForBatch(
        batch: StockBatch,
        warehouses: List<Warehouse>,
    ): Warehouse? = resolveWarehouseByIdOrName(
        rawId = batch.warehouseId,
        rawName = batch.warehouseName,
        warehouses = warehouses,
    )

    fun resolveWarehouseDisplayName(
        item: InventoryItem,
        warehouses: List<Warehouse>,
    ): String {
        val matched = resolveWarehouseForItem(item, warehouses)
        if (matched != null && matched.name.isNotBlank()) {
            return matched.name.trim()
        }
        return item.warehouseName.trim()
    }

    fun enrichItemsWarehouseDisplayNames(
        items: List<InventoryItem>,
        warehouses: List<Warehouse>,
    ): List<InventoryItem> {
        if (warehouses.isEmpty() || items.isEmpty()) return items
        return items.map { item ->
            val matched = resolveWarehouseForItem(item, warehouses)
            val resolvedName = matched?.name?.trim().orEmpty()
            if (resolvedName.isNotBlank() && resolvedName != item.warehouseName) {
                item.copy(warehouseName = resolvedName)
            } else {
                item
            }
        }
    }

    fun itemMatchesWarehouseFilter(
        item: InventoryItem,
        targetWarehouseId: String?,
        warehouses: List<Warehouse>,
        batchesForItem: List<StockBatch> = emptyList(),
    ): Boolean {
        if (targetWarehouseId == null) return true
        val cleanTarget = targetWarehouseId.trim()

        // Empty string filter targets explicitly unassigned items only
        if (cleanTarget.isBlank()) {
            val primaryMatched = resolveWarehouseForItem(item, warehouses)
            val hasPrimaryWh = primaryMatched != null ||
                item.warehouseId.isNotBlank() ||
                item.warehouseName.isNotBlank()
            val hasLocationWh = item.locationCounts.any { loc ->
                resolveWarehouseForLocation(loc, warehouses) != null ||
                    loc.warehouseId.isNotBlank() ||
                    loc.warehouseName.isNotBlank()
            }
            val hasBatchWh = batchesForItem.any { lot ->
                resolveWarehouseForBatch(lot, warehouses) != null ||
                    lot.warehouseId.isNotBlank() ||
                    lot.warehouseName.isNotBlank()
            }
            return !hasPrimaryWh && !hasLocationWh && !hasBatchWh
        }

        val targetWh = warehouses.firstOrNull { it.id.trim() == cleanTarget }
        val targetName = targetWh?.name?.trim().orEmpty()
        val targetCode = targetWh?.code?.trim().orEmpty()

        val primaryMatched = resolveWarehouseForItem(item, warehouses)
        if (item.warehouseId.trim() == cleanTarget || primaryMatched?.id?.trim() == cleanTarget) {
            return true
        }
        if (targetName.isNotBlank() && item.warehouseName.trim().equals(targetName, ignoreCase = true)) {
            return true
        }
        if (targetCode.isNotBlank() && item.warehouseId.trim().equals(targetCode, ignoreCase = true)) {
            return true
        }

        if (item.locationCounts.any { loc ->
                loc.warehouseId.trim() == cleanTarget ||
                    resolveWarehouseForLocation(loc, warehouses)?.id?.trim() == cleanTarget ||
                    (targetName.isNotBlank() && loc.warehouseName.trim().equals(targetName, ignoreCase = true))
            }
        ) {
            return true
        }

        if (batchesForItem.any { lot ->
                lot.warehouseId.trim() == cleanTarget ||
                    resolveWarehouseForBatch(lot, warehouses)?.id?.trim() == cleanTarget ||
                    (targetName.isNotBlank() && lot.warehouseName.trim().equals(targetName, ignoreCase = true))
            }
        ) {
            return true
        }

        return false
    }

    fun computeWarehouseAggregates(
        items: List<InventoryItem>,
        warehouses: List<Warehouse>,
    ): WarehouseAggregates {
        val counts = linkedMapOf<String, Int>()
        val stockByWh = linkedMapOf<String, Double>()
        var unassigned = 0

        items.forEach { item ->
            val resolved = resolveWarehouseForItem(item, warehouses)
            if (resolved == null) {
                unassigned += 1
            } else {
                val whId = resolved.id
                counts[whId] = (counts[whId] ?: 0) + 1
                stockByWh[whId] = roundQty3((stockByWh[whId] ?: 0.0) + item.inStockQty)
            }
        }

        return WarehouseAggregates(
            itemCountByWarehouse = counts,
            stockUnitsByWarehouse = stockByWh,
            unassignedItemsCount = unassigned,
        )
    }

    /**
     * Resolves initial dropdown selection for AssignWarehouseDialog.
     * NEVER silently falls back to the default ("Main Warehouse").
     */
    fun resolveDialogWarehouseSelection(
        currentWarehouseId: String?,
        currentWarehouseName: String?,
        warehouses: List<Warehouse>,
    ): Warehouse? = resolveWarehouseByIdOrName(
        rawId = currentWarehouseId.orEmpty(),
        rawName = currentWarehouseName.orEmpty(),
        warehouses = warehouses,
    )

    /**
     * Returns the shared (warehouseId, warehouseName) ONLY when all selected items belong
     * to the same warehouse; returns (null, null) when mixed or unassigned so bulk assignment
     * never accidentally moves separate-warehouse items into Main Warehouse.
     */
    fun resolveCommonWarehouseForBulk(
        items: List<InventoryItem>,
        warehouses: List<Warehouse>,
    ): Pair<String?, String?> {
        if (items.isEmpty()) return null to null
        val keys = items.map { item ->
            val resolved = resolveWarehouseForItem(item, warehouses)
            if (resolved != null) {
                "id:${resolved.id}"
            } else {
                val cleanName = item.warehouseName.trim().lowercase(Locale.US)
                val cleanId = item.warehouseId.trim()
                when {
                    cleanId.isNotBlank() -> "rawId:$cleanId"
                    cleanName.isNotBlank() -> "rawName:$cleanName"
                    else -> "unassigned"
                }
            }
        }.distinct()
        if (keys.size != 1 || keys.first() == "unassigned") {
            return null to null
        }
        val first = items.first()
        val resolved = resolveWarehouseForItem(first, warehouses)
        return if (resolved != null) {
            resolved.id to resolved.name
        } else {
            first.warehouseId.trim().takeIf { it.isNotBlank() } to
                first.warehouseName.trim().takeIf { it.isNotBlank() }
        }
    }

    fun dashboardBucketKey(
        warehouseId: String,
        warehouseName: String,
        warehouses: List<Warehouse>,
    ): Triple<String, String, String> {
        val matched = resolveWarehouseByIdOrName(warehouseId, warehouseName, warehouses)
        if (matched != null) {
            val resolvedName = matched.name.trim().ifBlank { warehouseName.trim().ifBlank { "Warehouse ${matched.id}" } }
            return Triple("id:${matched.id}", matched.id, resolvedName)
        }
        val cleanId = warehouseId.trim()
        val cleanName = warehouseName.trim()
        return when {
            cleanId.isNotBlank() -> Triple(
                "rawId:$cleanId",
                cleanId,
                cleanName.ifBlank { "Warehouse $cleanId" },
            )
            cleanName.isNotBlank() -> Triple(
                "name:${cleanName.lowercase(Locale.US)}",
                "",
                cleanName,
            )
            else -> Triple("unassigned", "", "Unassigned Warehouse")
        }
    }

    fun itemMatchesDeletedWarehouse(
        item: InventoryItem,
        warehouse: Warehouse,
    ): Boolean = recordMatchesDeletedWarehouse(
        rawWarehouseId = item.warehouseId,
        rawWarehouseName = item.warehouseName,
        warehouse = warehouse,
    )

    fun batchMatchesDeletedWarehouse(
        batch: StockBatch,
        warehouse: Warehouse,
    ): Boolean = recordMatchesDeletedWarehouse(
        rawWarehouseId = batch.warehouseId,
        rawWarehouseName = batch.warehouseName,
        warehouse = warehouse,
    )

    private fun recordMatchesDeletedWarehouse(
        rawWarehouseId: String,
        rawWarehouseName: String,
        warehouse: Warehouse,
    ): Boolean {
        val cleanTargetId = warehouse.id.trim()
        val cleanTargetCode = warehouse.code.trim()
        val cleanId = rawWarehouseId.trim()
        if (cleanId.isNotBlank()) {
            return (cleanTargetId.isNotBlank() && cleanId == cleanTargetId) ||
                (cleanTargetCode.isNotBlank() && cleanId.equals(cleanTargetCode, ignoreCase = true))
        }
        return resolveWarehouseByIdOrName(
            rawId = "",
            rawName = rawWarehouseName,
            warehouses = listOf(warehouse),
        ) != null
    }
}
