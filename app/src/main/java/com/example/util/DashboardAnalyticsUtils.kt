package com.example.util

import com.example.data.model.BatchExpiryStatus
import com.example.data.model.CountHistory
import com.example.data.model.CountVarianceStatus
import com.example.data.model.InventoryItem
import com.example.data.model.StockBatch
import com.example.data.model.Warehouse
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

            val whId = item.warehouseId.trim()
            val resolvedWhName = when {
                whId.isNotBlank() -> whNameById[whId]?.takeIf { it.isNotBlank() }
                    ?: item.warehouseName.trim().ifBlank { "Warehouse $whId" }
                item.warehouseName.trim().isNotBlank() -> item.warehouseName.trim()
                else -> "Unassigned Warehouse"
            }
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
}
