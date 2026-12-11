package com.example.util

import com.example.data.model.AbcPriorityClass
import com.example.data.model.BatchExpiryStatus
import com.example.data.model.CountHistory
import com.example.data.model.CountVarianceStatus
import com.example.data.model.InventoryItem
import com.example.data.model.StockBatch
import com.example.data.model.Warehouse
import com.example.data.model.Workspace
import com.example.util.QuantityAndSortUtils.formatDisplayQty
import com.example.util.QuantityAndSortUtils.isZeroQty
import com.example.util.QuantityAndSortUtils.naturalSkuComparator
import com.example.util.QuantityAndSortUtils.roundQty3
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

data class DashboardCategorySummary(
    val category: String,
    val skuCount: Int,
    val countedSkus: Int,
    val matchedSkus: Int,
    val shortageSkus: Int,
    val overageSkus: Int,
    val closingUnits: Double,
    val countedUnits: Double,
    val netVariance: Double,
)

data class BatchHealthCounts(
    val validCount: Int,
    val expiringSoonCount: Int,
    val expiredCount: Int,
    val noExpiryCount: Int,
) {
    val totalCount: Int
        get() = validCount + expiringSoonCount + expiredCount + noExpiryCount
}

data class MiniReconciliationFractions(
    val closingFraction: Float,
    val physicalFraction: Float?,
    val scaleMax: Double,
)

data class DistributionSegment(
    val label: String,
    val quantity: Double,
    val percentage: Int,
)

data class WarehouseAccuracySummary(
    val warehouseId: String,
    val warehouseName: String,
    val countedSkus: Int,
    val matchedSkus: Int,
    val minorVarianceSkus: Int,
    val majorVarianceSkus: Int,
    val accuracyPercent: Double,
)

data class InventoryAccuracySummary(
    val totalCountedSkus: Int = 0,
    val matchedSkus: Int = 0,
    val minorVarianceSkus: Int = 0,
    val majorVarianceSkus: Int = 0,
    val overallAccuracyPercent: Double = 0.0,
    val exactFraction: Float = 0f,
    val minorFraction: Float = 0f,
    val majorFraction: Float = 0f,
    val warehouseAccuracies: List<WarehouseAccuracySummary> = emptyList(),
)

data class DailyAuditTrendPoint(
    val dayKey: String,
    val shortLabel: String,
    val auditCount: Int,
    val matchedCount: Int,
    val varianceCount: Int,
    val accuracyPercent: Double,
)

data class VarianceTornadoEntry(
    val itemId: String,
    val sku: String,
    val itemName: String,
    val uom: String,
    val closingQty: Double,
    val physicalQty: Double,
    val variance: Double,
)

data class AbcClassAnalytics(
    val abcClass: AbcPriorityClass,
    val skuCount: Int = 0,
    val countedSkus: Int = 0,
    val matchedSkus: Int = 0,
    val completionPercent: Double = 0.0,
    val accuracyPercent: Double = 0.0,
    val closingUnits: Double = 0.0,
    val countedUnits: Double = 0.0,
    val netVariance: Double = 0.0,
)

data class LocationStockSummary(
    val locationName: String,
    val warehouseName: String = "",
    val skuCount: Int = 0,
    val countedSkus: Int = 0,
    val stockUnits: Double = 0.0,
    val shortageSkus: Int = 0,
    val overageSkus: Int = 0,
)

data class OperatorAuditSummary(
    val operatorName: String,
    val auditCount: Int = 0,
    val matchedCount: Int = 0,
    val accuracyPercent: Double = 0.0,
    val totalUnitsCounted: Double = 0.0,
)

data class ConditionSplitSummary(
    val goodUnits: Double = 0.0,
    val damagedUnits: Double = 0.0,
    val countedUnits: Double = 0.0,
    val usablePercent: Double = 100.0,
    val itemsWithDamage: Int = 0,
)

data class ReorderAlertEntry(
    val itemId: String,
    val sku: String,
    val itemName: String,
    val warehouseName: String,
    val uom: String,
    val currentQty: Double,
    val minOrderQty: Double,
    val deficitQty: Double,
    val usesPhysicalCount: Boolean,
)

data class ExpiryAlertEntry(
    val batchId: String,
    val itemId: String,
    val sku: String,
    val itemName: String,
    val batchNumber: String,
    val warehouseName: String,
    val expiryDate: String,
    val daysUntilExpiry: Long?,
    val status: BatchExpiryStatus,
    val quantity: Double,
    val uom: String,
)

data class ReorderAndExpiryAlertsSummary(
    val lowStockItems: List<ReorderAlertEntry> = emptyList(),
    val expiryAlertBatches: List<ExpiryAlertEntry> = emptyList(),
) {
    val totalAlerts: Int
        get() = lowStockItems.size + expiryAlertBatches.size
}

data class TeamPerformanceRow(
    val uid: String,
    val staffName: String,
    val skusCounted: Int,
    val matchedSkus: Int,
    val accuracyPercent: Double,
    val lastActiveAtMillis: Long?,
)

object DashboardAnalyticsUtils {

    private class MutableCategoryAgg(val category: String) {
        var skuCount: Int = 0
        var countedSkus: Int = 0
        var matchedSkus: Int = 0
        var shortageSkus: Int = 0
        var overageSkus: Int = 0
        var closingUnits: Double = 0.0
        var countedUnits: Double = 0.0
        var netVariance: Double = 0.0
    }

    fun computeCategorySummaries(items: List<InventoryItem>): List<DashboardCategorySummary> {
        if (items.isEmpty()) return emptyList()
        val map = linkedMapOf<String, MutableCategoryAgg>()
        items.forEach { item ->
            val cat = item.category.trim().ifBlank { "General" }
            val agg = map.getOrPut(cat) { MutableCategoryAgg(cat) }
            agg.skuCount += 1
            agg.closingUnits = roundQty3(agg.closingUnits + item.inStockQty)
            if (item.isCounted) {
                agg.countedSkus += 1
                agg.countedUnits = roundQty3(agg.countedUnits + (item.physicalCountQty ?: 0.0))
                agg.netVariance = roundQty3(agg.netVariance + (item.countVariance ?: 0.0))
                when (item.varianceStatus) {
                    CountVarianceStatus.MATCH -> agg.matchedSkus += 1
                    CountVarianceStatus.SHORTAGE -> agg.shortageSkus += 1
                    CountVarianceStatus.OVERAGE -> agg.overageSkus += 1
                    CountVarianceStatus.UNCOUNTED -> Unit
                }
            }
        }
        return map.values
            .map { agg ->
                DashboardCategorySummary(
                    category = agg.category,
                    skuCount = agg.skuCount,
                    countedSkus = agg.countedSkus,
                    matchedSkus = agg.matchedSkus,
                    shortageSkus = agg.shortageSkus,
                    overageSkus = agg.overageSkus,
                    closingUnits = roundQty3(agg.closingUnits),
                    countedUnits = roundQty3(agg.countedUnits),
                    netVariance = roundQty3(agg.netVariance),
                )
            }
            .sortedWith(
                compareByDescending<DashboardCategorySummary> { maxOf(it.closingUnits, it.countedUnits) }
                    .thenByDescending { abs(it.netVariance) }
                    .thenBy { it.category.lowercase() },
            )
    }

    fun computeBatchHealthCounts(batches: List<StockBatch>): BatchHealthCounts {
        var valid = 0
        var expiringSoon = 0
        var expired = 0
        var noExpiry = 0
        batches.forEach { batch ->
            when (batch.expiryStatus) {
                BatchExpiryStatus.VALID -> valid += 1
                BatchExpiryStatus.EXPIRING_SOON -> expiringSoon += 1
                BatchExpiryStatus.EXPIRED -> expired += 1
                BatchExpiryStatus.NO_EXPIRY -> noExpiry += 1
            }
        }
        return BatchHealthCounts(
            validCount = valid,
            expiringSoonCount = expiringSoon,
            expiredCount = expired,
            noExpiryCount = noExpiry,
        )
    }

    fun computeMiniReconciliationFractions(
        closingQty: Double,
        physicalQty: Double?,
    ): MiniReconciliationFractions {
        val safeClosing = closingQty.coerceAtLeast(0.0)
        val safePhysical = physicalQty?.coerceAtLeast(0.0)
        val maxVal = maxOf(safeClosing, safePhysical ?: 0.0, 1.0)
        return MiniReconciliationFractions(
            closingFraction = (safeClosing / maxVal).toFloat().coerceIn(0f, 1f),
            physicalFraction = safePhysical?.let { (it / maxVal).toFloat().coerceIn(0f, 1f) },
            scaleMax = maxVal,
        )
    }

    private enum class AccuracyBucket {
        EXACT,
        MINOR,
        MAJOR,
    }

    private class MutableWarehouseAccuracyAgg(
        val warehouseId: String,
        val warehouseName: String,
    ) {
        var countedSkus: Int = 0
        var matchedSkus: Int = 0
        var minorVarianceSkus: Int = 0
        var majorVarianceSkus: Int = 0
    }

    fun computeInventoryAccuracy(
        items: List<InventoryItem>,
        warehouses: List<Warehouse> = emptyList(),
    ): InventoryAccuracySummary {
        val countedItems = items.filter { it.isCounted }
        if (countedItems.isEmpty()) return InventoryAccuracySummary()

        val whNameById = warehouses.associate { it.id to it.name }
        val whMap = linkedMapOf<String, MutableWarehouseAccuracyAgg>()

        var matched = 0
        var minor = 0
        var major = 0

        countedItems.forEach { item ->
            val variance = item.countVariance ?: 0.0
            val absVar = abs(variance)
            val bucket = when {
                isZeroQty(absVar) -> AccuracyBucket.EXACT
                item.inStockQty > 0.0 && (absVar / item.inStockQty) <= 0.02 + 1e-9 -> AccuracyBucket.MINOR
                else -> AccuracyBucket.MAJOR
            }
            when (bucket) {
                AccuracyBucket.EXACT -> matched += 1
                AccuracyBucket.MINOR -> minor += 1
                AccuracyBucket.MAJOR -> major += 1
            }

            val (_, whId, resolvedWhName) = WarehouseMatchUtils.dashboardBucketKey(
                warehouseId = item.warehouseId,
                warehouseName = item.warehouseName,
                warehouses = warehouses,
            )
            val key = if (whId.isNotBlank()) "id:$whId" else "name:${resolvedWhName.lowercase()}"
            val agg = whMap.getOrPut(key) {
                MutableWarehouseAccuracyAgg(
                    warehouseId = whId,
                    warehouseName = resolvedWhName,
                )
            }
            agg.countedSkus += 1
            when (bucket) {
                AccuracyBucket.EXACT -> agg.matchedSkus += 1
                AccuracyBucket.MINOR -> agg.minorVarianceSkus += 1
                AccuracyBucket.MAJOR -> agg.majorVarianceSkus += 1
            }
        }

        val total = countedItems.size
        val overallPct = roundPercent1((matched.toDouble() * 100.0) / total.toDouble())
        val whList = whMap.values
            .map { agg ->
                val whPct = roundPercent1((agg.matchedSkus.toDouble() * 100.0) / agg.countedSkus.toDouble())
                WarehouseAccuracySummary(
                    warehouseId = agg.warehouseId,
                    warehouseName = agg.warehouseName,
                    countedSkus = agg.countedSkus,
                    matchedSkus = agg.matchedSkus,
                    minorVarianceSkus = agg.minorVarianceSkus,
                    majorVarianceSkus = agg.majorVarianceSkus,
                    accuracyPercent = whPct,
                )
            }
            .sortedWith(
                compareByDescending<WarehouseAccuracySummary> { it.accuracyPercent }
                    .thenByDescending { it.countedSkus }
                    .thenBy { it.warehouseName.lowercase() },
            )

        return InventoryAccuracySummary(
            totalCountedSkus = total,
            matchedSkus = matched,
            minorVarianceSkus = minor,
            majorVarianceSkus = major,
            overallAccuracyPercent = overallPct,
            exactFraction = (matched.toFloat() / total.toFloat()).coerceIn(0f, 1f),
            minorFraction = (minor.toFloat() / total.toFloat()).coerceIn(0f, 1f),
            majorFraction = (major.toFloat() / total.toFloat()).coerceIn(0f, 1f),
            warehouseAccuracies = whList,
        )
    }

    private fun roundPercent1(value: Double): Double {
        if (!value.isFinite()) return 0.0
        return ((value.coerceIn(0.0, 100.0) * 10.0).roundToInt() / 10.0)
    }

    fun computeDistributionSegments(entries: List<Pair<String, Double>>): List<DistributionSegment> {
        if (entries.isEmpty()) return emptyList()
        val aggregated = linkedMapOf<String, Double>()
        entries.forEach { (rawLabel, rawQty) ->
            val label = rawLabel.trim().ifBlank { "Unassigned" }
            val qty = rawQty.coerceAtLeast(0.0)
            aggregated[label] = roundQty3((aggregated[label] ?: 0.0) + qty)
        }
        val positiveEntries = aggregated.entries
            .filter { it.value > 0.0 }
            .sortedByDescending { it.value }
        val total = positiveEntries.sumOf { it.value }
        if (total <= 0.0) return emptyList()

        return positiveEntries.map { (label, qty) ->
            DistributionSegment(
                label = label,
                quantity = roundQty3(qty),
                percentage = ((qty * 100.0) / total).roundToInt().coerceIn(0, 100),
            )
        }
    }

    fun computeDailyAuditTrend(
        history: List<CountHistory>,
        days: Int = 14,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): List<DailyAuditTrendPoint> {
        val safeDays = days.coerceIn(1, 31)
        val dayKeyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            this.timeZone = timeZone
        }
        val labelFormat = SimpleDateFormat("MMM d", Locale.US).apply {
            this.timeZone = timeZone
        }

        val groupedByDay = mutableMapOf<String, MutableList<CountHistory>>()
        history.forEach { entry ->
            val date = entry.countedAt?.toDate() ?: return@forEach
            val key = dayKeyFormat.format(date)
            groupedByDay.getOrPut(key) { mutableListOf() }.add(entry)
        }

        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, -(safeDays - 1))
        }

        val points = ArrayList<DailyAuditTrendPoint>(safeDays)
        repeat(safeDays) {
            val date = cal.time
            val dayKey = dayKeyFormat.format(date)
            val shortLabel = labelFormat.format(date)
            val entries = groupedByDay[dayKey].orEmpty()
            val auditCount = entries.size
            val matchedCount = entries.count { it.varianceStatus == CountVarianceStatus.MATCH }
            val varianceCount = (auditCount - matchedCount).coerceAtLeast(0)
            val accuracyPercent = if (auditCount > 0) {
                roundPercent1((matchedCount.toDouble() * 100.0) / auditCount.toDouble())
            } else {
                0.0
            }
            points.add(
                DailyAuditTrendPoint(
                    dayKey = dayKey,
                    shortLabel = shortLabel,
                    auditCount = auditCount,
                    matchedCount = matchedCount,
                    varianceCount = varianceCount,
                    accuracyPercent = accuracyPercent,
                )
            )
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return points
    }

    fun computeTopVarianceTornado(
        items: List<InventoryItem>,
        limit: Int = 8,
    ): List<VarianceTornadoEntry> {
        if (items.isEmpty() || limit <= 0) return emptyList()
        val skuComparator = naturalSkuComparator<VarianceTornadoEntry>({ it.sku }, { it.itemName })
        return items
            .asSequence()
            .filter { it.isCounted }
            .mapNotNull { item ->
                val rawVar = item.countVariance ?: return@mapNotNull null
                val roundedVar = roundQty3(rawVar)
                if (isZeroQty(roundedVar)) return@mapNotNull null
                VarianceTornadoEntry(
                    itemId = item.id,
                    sku = item.sku,
                    itemName = item.name,
                    uom = item.uom,
                    closingQty = roundQty3(item.inStockQty),
                    physicalQty = roundQty3(item.physicalCountQty ?: 0.0),
                    variance = roundedVar,
                )
            }
            .sortedWith(
                Comparator { a, b ->
                    val absCmp = abs(b.variance).compareTo(abs(a.variance))
                    if (absCmp != 0) absCmp else skuComparator.compare(a, b)
                }
            )
            .take(limit)
            .toList()
    }

    private class MutableAbcAgg(val abcClass: AbcPriorityClass) {
        var skuCount: Int = 0
        var countedSkus: Int = 0
        var matchedSkus: Int = 0
        var closingUnits: Double = 0.0
        var countedUnits: Double = 0.0
        var netVariance: Double = 0.0
    }

    fun computeAbcClassAnalytics(items: List<InventoryItem>): List<AbcClassAnalytics> {
        val map = linkedMapOf(
            AbcPriorityClass.A to MutableAbcAgg(AbcPriorityClass.A),
            AbcPriorityClass.B to MutableAbcAgg(AbcPriorityClass.B),
            AbcPriorityClass.C to MutableAbcAgg(AbcPriorityClass.C),
        )
        items.forEach { item ->
            val agg = map.getValue(item.resolvedAbcClass)
            agg.skuCount += 1
            agg.closingUnits = roundQty3(agg.closingUnits + item.inStockQty)
            if (item.isCounted) {
                agg.countedSkus += 1
                agg.countedUnits = roundQty3(agg.countedUnits + (item.physicalCountQty ?: 0.0))
                agg.netVariance = roundQty3(agg.netVariance + (item.countVariance ?: 0.0))
                if (item.varianceStatus == CountVarianceStatus.MATCH) {
                    agg.matchedSkus += 1
                }
            }
        }
        return AbcPriorityClass.entries.map { abc ->
            val agg = map.getValue(abc)
            val completionPct = if (agg.skuCount > 0) {
                roundPercent1((agg.countedSkus.toDouble() * 100.0) / agg.skuCount.toDouble())
            } else {
                0.0
            }
            val accuracyPct = if (agg.countedSkus > 0) {
                roundPercent1((agg.matchedSkus.toDouble() * 100.0) / agg.countedSkus.toDouble())
            } else {
                0.0
            }
            AbcClassAnalytics(
                abcClass = abc,
                skuCount = agg.skuCount,
                countedSkus = agg.countedSkus,
                matchedSkus = agg.matchedSkus,
                completionPercent = completionPct,
                accuracyPercent = accuracyPct,
                closingUnits = roundQty3(agg.closingUnits),
                countedUnits = roundQty3(agg.countedUnits),
                netVariance = roundQty3(agg.netVariance),
            )
        }
    }

    private class MutableLocationAgg(val locationName: String) {
        var warehouseName: String = ""
        val skuIds = mutableSetOf<String>()
        val countedSkuIds = mutableSetOf<String>()
        val shortageSkuIds = mutableSetOf<String>()
        val overageSkuIds = mutableSetOf<String>()
        var stockUnits: Double = 0.0
    }

    fun computeTopLocations(
        items: List<InventoryItem>,
        limit: Int = 6,
    ): List<LocationStockSummary> {
        if (items.isEmpty() || limit <= 0) return emptyList()
        val map = linkedMapOf<String, MutableLocationAgg>()

        fun recordLocation(
            rawLocation: String,
            warehouseName: String,
            item: InventoryItem,
            qty: Double,
        ) {
            val loc = rawLocation.trim()
            if (loc.isBlank()) return
            val key = loc.lowercase(Locale.US)
            val agg = map.getOrPut(key) { MutableLocationAgg(loc) }
            if (agg.warehouseName.isBlank() && warehouseName.isNotBlank()) {
                agg.warehouseName = warehouseName.trim()
            }
            agg.skuIds.add(item.id.ifBlank { "${item.sku}:${item.name}" })
            if (item.isCounted) {
                agg.countedSkuIds.add(item.id.ifBlank { "${item.sku}:${item.name}" })
                when (item.varianceStatus) {
                    CountVarianceStatus.SHORTAGE -> agg.shortageSkuIds.add(item.id.ifBlank { "${item.sku}:${item.name}" })
                    CountVarianceStatus.OVERAGE -> agg.overageSkuIds.add(item.id.ifBlank { "${item.sku}:${item.name}" })
                    else -> Unit
                }
            }
            agg.stockUnits = roundQty3(agg.stockUnits + qty.coerceAtLeast(0.0))
        }

        items.forEach { item ->
            if (item.locationCounts.isNotEmpty()) {
                item.locationCounts.forEach { locEntry ->
                    recordLocation(
                        rawLocation = locEntry.locationName.ifBlank { item.location },
                        warehouseName = locEntry.warehouseName.ifBlank { item.warehouseName },
                        item = item,
                        qty = locEntry.quantity,
                    )
                }
            } else if (item.location.isNotBlank()) {
                recordLocation(
                    rawLocation = item.location,
                    warehouseName = item.warehouseName,
                    item = item,
                    qty = item.physicalCountQty ?: item.inStockQty,
                )
            }
        }

        return map.values
            .map { agg ->
                LocationStockSummary(
                    locationName = agg.locationName,
                    warehouseName = agg.warehouseName,
                    skuCount = agg.skuIds.size,
                    countedSkus = agg.countedSkuIds.size,
                    stockUnits = roundQty3(agg.stockUnits),
                    shortageSkus = agg.shortageSkuIds.size,
                    overageSkus = agg.overageSkuIds.size,
                )
            }
            .sortedWith(
                compareByDescending<LocationStockSummary> { it.stockUnits }
                    .thenByDescending { it.skuCount }
                    .thenBy { it.locationName.lowercase(Locale.US) }
            )
            .take(limit)
    }

    private class MutableOperatorAgg(val operatorName: String) {
        var auditCount: Int = 0
        var matchedCount: Int = 0
        var totalUnitsCounted: Double = 0.0
    }

    fun computeOperatorAuditSummaries(
        history: List<CountHistory>,
        limit: Int = 5,
    ): List<OperatorAuditSummary> {
        if (history.isEmpty() || limit <= 0) return emptyList()
        val map = linkedMapOf<String, MutableOperatorAgg>()
        history.forEach { entry ->
            val name = entry.countedByName.trim().ifBlank { "Operator" }
            val key = name.lowercase(Locale.US)
            val agg = map.getOrPut(key) { MutableOperatorAgg(name) }
            agg.auditCount += 1
            if (entry.varianceStatus == CountVarianceStatus.MATCH) {
                agg.matchedCount += 1
            }
            agg.totalUnitsCounted = roundQty3(agg.totalUnitsCounted + entry.physicalCountQty.coerceAtLeast(0.0))
        }
        return map.values
            .map { agg ->
                val acc = if (agg.auditCount > 0) {
                    roundPercent1((agg.matchedCount.toDouble() * 100.0) / agg.auditCount.toDouble())
                } else {
                    0.0
                }
                OperatorAuditSummary(
                    operatorName = agg.operatorName,
                    auditCount = agg.auditCount,
                    matchedCount = agg.matchedCount,
                    accuracyPercent = acc,
                    totalUnitsCounted = roundQty3(agg.totalUnitsCounted),
                )
            }
            .sortedWith(
                compareByDescending<OperatorAuditSummary> { it.auditCount }
                    .thenByDescending { it.accuracyPercent }
                    .thenBy { it.operatorName.lowercase(Locale.US) }
            )
            .take(limit)
    }

    fun computeConditionSplit(items: List<InventoryItem>): ConditionSplitSummary {
        val counted = items.filter { it.isCounted }
        if (counted.isEmpty()) return ConditionSplitSummary()
        var good = 0.0
        var damaged = 0.0
        var damagedSkus = 0
        counted.forEach { item ->
            val g = (item.effectiveGoodCountQty ?: 0.0).coerceAtLeast(0.0)
            val d = (item.effectiveDamagedCountQty ?: 0.0).coerceAtLeast(0.0)
            good = roundQty3(good + g)
            damaged = roundQty3(damaged + d)
            if (d > 0.0005) {
                damagedSkus += 1
            }
        }
        val total = roundQty3(good + damaged)
        val usablePct = if (total > 0.0) roundPercent1((good * 100.0) / total) else 100.0
        return ConditionSplitSummary(
            goodUnits = good,
            damagedUnits = damaged,
            countedUnits = total,
            usablePercent = usablePct,
            itemsWithDamage = damagedSkus,
        )
    }

    fun computeReorderAndExpiryAlerts(
        items: List<InventoryItem>,
        batches: List<StockBatch>,
    ): ReorderAndExpiryAlertsSummary {
        val lowStock = items
            .asSequence()
            .filter { it.isLowStockForReorder }
            .map { item ->
                val current = item.effectiveStockForReorder
                val minQty = roundQty3(item.minOrderQty)
                val deficit = roundQty3((minQty - current).coerceAtLeast(0.0))
                ReorderAlertEntry(
                    itemId = item.id,
                    sku = item.sku,
                    itemName = item.name,
                    warehouseName = item.warehouseName,
                    uom = item.uom.ifBlank { "pcs" },
                    currentQty = current,
                    minOrderQty = minQty,
                    deficitQty = deficit,
                    usesPhysicalCount = item.isCounted,
                )
            }
            .sortedWith(
                compareByDescending<ReorderAlertEntry> {
                    if (it.minOrderQty > 0.0) it.deficitQty / it.minOrderQty else 0.0
                }
                    .thenByDescending { it.deficitQty }
                    .thenBy { it.sku.uppercase(Locale.US) },
            )
            .toList()

        val expiringBatches = batches
            .asSequence()
            .filter { batch ->
                batch.quantity > 0.0 &&
                    !isZeroQty(batch.quantity) &&
                    (batch.expiryStatus == BatchExpiryStatus.EXPIRED ||
                        batch.expiryStatus == BatchExpiryStatus.EXPIRING_SOON)
            }
            .map { batch ->
                ExpiryAlertEntry(
                    batchId = batch.id,
                    itemId = batch.itemId,
                    sku = batch.sku,
                    itemName = batch.itemName,
                    batchNumber = batch.batchNumber,
                    warehouseName = batch.warehouseName,
                    expiryDate = batch.expiryDate,
                    daysUntilExpiry = batch.daysUntilExpiry,
                    status = batch.expiryStatus,
                    quantity = roundQty3(batch.quantity),
                    uom = batch.uom.ifBlank { "kg" },
                )
            }
            .sortedWith(
                compareBy<ExpiryAlertEntry> { it.daysUntilExpiry ?: Long.MAX_VALUE }
                    .thenBy { it.expiryDate }
                    .thenBy { it.sku.uppercase(Locale.US) },
            )
            .toList()

        return ReorderAndExpiryAlertsSummary(
            lowStockItems = lowStock,
            expiryAlertBatches = expiringBatches,
        )
    }

    fun formatReorderShareText(
        workspaceName: String,
        summary: ReorderAndExpiryAlertsSummary,
        maxEntriesPerSection: Int = 25,
    ): String = buildString {
        appendLine("Markhor ERP — Reorder & Expiry Alert List")
        if (workspaceName.isNotBlank()) {
            appendLine("Workspace: $workspaceName")
        }
        appendLine("Generated: ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(java.util.Date())}")
        appendLine()

        if (summary.lowStockItems.isEmpty()) {
            appendLine("LOW STOCK ITEMS: None below Reorder Level")
        } else {
            appendLine("LOW STOCK ITEMS (${summary.lowStockItems.size}):")
            summary.lowStockItems.take(maxEntriesPerSection).forEachIndexed { idx, entry ->
                val basis = if (entry.usesPhysicalCount) "Count" else "ERP"
                val skuPrefix = entry.sku.takeIf { it.isNotBlank() }?.let { "[$it] " }.orEmpty()
                val wh = entry.warehouseName.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
                appendLine(
                    "${idx + 1}. $skuPrefix${entry.itemName}$wh — $basis: ${formatDisplayQty(entry.currentQty)} ${entry.uom} / Min: ${formatDisplayQty(entry.minOrderQty)} ${entry.uom} (Order +${formatDisplayQty(entry.deficitQty)} ${entry.uom})"
                )
            }
            if (summary.lowStockItems.size > maxEntriesPerSection) {
                appendLine("... +${summary.lowStockItems.size - maxEntriesPerSection} more low-stock SKUs")
            }
        }

        if (summary.expiryAlertBatches.isNotEmpty()) {
            appendLine()
            appendLine("EXPIRING / EXPIRED BATCHES <= 30 DAYS (${summary.expiryAlertBatches.size}):")
            summary.expiryAlertBatches.take(maxEntriesPerSection).forEachIndexed { idx, lot ->
                val daysTag = when {
                    lot.daysUntilExpiry == null -> lot.status.label
                    lot.daysUntilExpiry < 0L -> "EXPIRED ${abs(lot.daysUntilExpiry)}d ago"
                    lot.daysUntilExpiry == 0L -> "EXPIRES TODAY"
                    else -> "${lot.daysUntilExpiry}d left"
                }
                val skuPrefix = lot.sku.takeIf { it.isNotBlank() }?.let { "[$it] " }.orEmpty()
                appendLine(
                    "${idx + 1}. $skuPrefix${lot.itemName} · Lot ${lot.batchNumber} (${lot.expiryDate} · $daysTag) — ${formatDisplayQty(lot.quantity)} ${lot.uom}"
                )
            }
            if (summary.expiryAlertBatches.size > maxEntriesPerSection) {
                appendLine("... +${summary.expiryAlertBatches.size - maxEntriesPerSection} more batches")
            }
        }
    }.trim()

    private class MutableTeamPerfAgg(
        val uid: String,
        var staffName: String,
    ) {
        val countedItemIds = mutableSetOf<String>()
        val matchedItemIds = mutableSetOf<String>()
        var lastActiveAtMillis: Long? = null
    }

    /**
     * Computes per-worker SKUs Counted, Accuracy %, and Last Active Time for the active Count Session
     * from current session items plus session-matching CountHistory timestamps/activity.
     */
    fun computeSessionTeamPerformance(
        items: List<InventoryItem>,
        history: List<CountHistory>,
        workspace: Workspace? = null,
    ): List<TeamPerformanceRow> {
        val activeSessionId = workspace?.activeSessionId?.trim().orEmpty()
        val aggMap = linkedMapOf<String, MutableTeamPerfAgg>()

        fun keyAndName(uid: String, rawName: String): Pair<String, String> {
            val cleanUid = uid.trim()
            val resolvedName = rawName.trim().takeIf { it.isNotBlank() }
                ?: cleanUid.takeIf { it.isNotBlank() }?.let { workspace?.memberDisplayName(it) }
                ?: "Worker"
            val key = cleanUid.ifBlank { "name:${resolvedName.lowercase(Locale.US)}" }
            return key to resolvedName
        }

        val sessionItems = items.filter { item ->
            item.isCounted &&
                (activeSessionId.isBlank() ||
                    item.countSessionId.isBlank() ||
                    item.countSessionId == activeSessionId)
        }

        sessionItems.forEach { item ->
            val (key, name) = keyAndName(item.countedByUid, item.countedByName)
            val agg = aggMap.getOrPut(key) { MutableTeamPerfAgg(item.countedByUid.trim(), name) }
            if (name != "Worker") agg.staffName = name
            val itemKey = item.id.ifBlank { "${item.sku}:${item.name}" }
            agg.countedItemIds.add(itemKey)
            if (item.varianceStatus == CountVarianceStatus.MATCH) {
                agg.matchedItemIds.add(itemKey)
            }
            val countedMs = item.lastCountedAt?.toDate()?.time
            val prevCountedMs = agg.lastActiveAtMillis
            if (countedMs != null && (prevCountedMs == null || countedMs > prevCountedMs)) {
                agg.lastActiveAtMillis = countedMs
            }
        }

        val sessionHistory = history.filter { entry ->
            activeSessionId.isBlank() ||
                entry.sessionId.isBlank() ||
                entry.sessionId == activeSessionId
        }
        sessionHistory.forEach { entry ->
            val (key, name) = keyAndName(entry.countedByUid, entry.countedByName)
            val agg = aggMap[key] ?: MutableTeamPerfAgg(entry.countedByUid.trim(), name).also {
                aggMap[key] = it
            }
            if (agg.countedItemIds.isEmpty()) {
                val itemKey = entry.itemId.ifBlank { "${entry.sku}:${entry.itemName}" }
                agg.countedItemIds.add(itemKey)
                if (entry.varianceStatus == CountVarianceStatus.MATCH) {
                    agg.matchedItemIds.add(itemKey)
                }
            }
            val ts = entry.countedAt?.toDate()?.time
            val prevActiveMs = agg.lastActiveAtMillis
            if (ts != null && (prevActiveMs == null || ts > prevActiveMs)) {
                agg.lastActiveAtMillis = ts
            }
        }

        return aggMap.values
            .map { agg ->
                val total = agg.countedItemIds.size
                val matched = agg.matchedItemIds.size
                val accuracy = if (total > 0) {
                    roundPercent1((matched.toDouble() * 100.0) / total.toDouble())
                } else {
                    0.0
                }
                TeamPerformanceRow(
                    uid = agg.uid,
                    staffName = agg.staffName,
                    skusCounted = total,
                    matchedSkus = matched,
                    accuracyPercent = accuracy,
                    lastActiveAtMillis = agg.lastActiveAtMillis,
                )
            }
            .sortedWith(
                compareByDescending<TeamPerformanceRow> { it.skusCounted }
                    .thenByDescending { it.accuracyPercent }
                    .thenByDescending { it.lastActiveAtMillis ?: 0L }
                    .thenBy { it.staffName.lowercase(Locale.US) },
            )
    }
}


