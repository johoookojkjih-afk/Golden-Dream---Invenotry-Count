package com.example.util

import com.example.data.model.BatchExpiryStatus
import com.example.data.model.CountVarianceStatus
import com.example.data.model.InventoryItem
import com.example.data.model.StockBatch
import com.example.util.QuantityAndSortUtils.roundQty3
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
    val safetyFraction: Float,
    val scaleMax: Double,
)

data class DistributionSegment(
    val label: String,
    val quantity: Double,
    val percentage: Int,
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
        safetyQty: Double,
    ): MiniReconciliationFractions {
        val safeClosing = closingQty.coerceAtLeast(0.0)
        val safePhysical = physicalQty?.coerceAtLeast(0.0)
        val safeThreshold = safetyQty.coerceAtLeast(0.0)
        val maxVal = maxOf(safeClosing, safePhysical ?: 0.0, safeThreshold, 1.0)
        return MiniReconciliationFractions(
            closingFraction = (safeClosing / maxVal).toFloat().coerceIn(0f, 1f),
            physicalFraction = safePhysical?.let { (it / maxVal).toFloat().coerceIn(0f, 1f) },
            safetyFraction = (safeThreshold / maxVal).toFloat().coerceIn(0f, 1f),
            scaleMax = maxVal,
        )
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
}
