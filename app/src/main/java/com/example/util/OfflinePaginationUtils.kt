package com.example.util

/**
 * Pure-Kotlin pagination and local cache slicing helpers shared by [InventoryViewModel]
 * across all paginated ERP screens (Inventory Master, Physical Stock Count, Batches,
 * Count History, and Activity Audit Log).
 */
object OfflinePaginationUtils {

    const val DEFAULT_PAGE_SIZE = 20

    data class PaginationSlice<T>(
        val visibleItems: List<T>,
        val totalFilteredCount: Int,
        val hasMoreLocal: Boolean,
        val hasMoreCloud: Boolean,
        val hasMoreItems: Boolean,
        val isOfflineCacheEnd: Boolean,
    )

    data class LoadMorePlan(
        val updatedVisibleLimit: Int,
        val shouldFetchFromServer: Boolean,
    )

    fun <T> sliceLocalPage(
        allFilteredItems: List<T>,
        visibleLimit: Int,
        hasMoreServer: Boolean,
        isOnline: Boolean,
        pageSize: Int = DEFAULT_PAGE_SIZE,
    ): PaginationSlice<T> {
        val total = allFilteredItems.size
        val effectiveLimit = visibleLimit.coerceAtLeast(pageSize)
        val visible = if (total <= effectiveLimit) {
            allFilteredItems
        } else {
            allFilteredItems.take(effectiveLimit)
        }
        val hasMoreLocal = total > visible.size
        val hasMoreCloud = hasMoreServer && isOnline
        val hasMoreItems = hasMoreLocal || hasMoreCloud
        val isOfflineCacheEnd = !isOnline && visible.isNotEmpty() && !hasMoreLocal && hasMoreServer
        return PaginationSlice(
            visibleItems = visible,
            totalFilteredCount = total,
            hasMoreLocal = hasMoreLocal,
            hasMoreCloud = hasMoreCloud,
            hasMoreItems = hasMoreItems,
            isOfflineCacheEnd = isOfflineCacheEnd,
        )
    }

    fun planLoadMore(
        currentVisibleLimit: Int,
        totalFilteredCount: Int,
        hasMoreServer: Boolean,
        isOnline: Boolean,
        isLoadingMore: Boolean,
        pageSize: Int = DEFAULT_PAGE_SIZE,
    ): LoadMorePlan {
        val safeCurrent = currentVisibleLimit.coerceAtLeast(pageSize)
        if (isLoadingMore) {
            return LoadMorePlan(
                updatedVisibleLimit = safeCurrent,
                shouldFetchFromServer = false,
            )
        }
        if (!isOnline) {
            val nextOfflineLimit = if (totalFilteredCount > safeCurrent) {
                (safeCurrent + pageSize).coerceAtMost(totalFilteredCount)
            } else {
                safeCurrent
            }
            return LoadMorePlan(
                updatedVisibleLimit = nextOfflineLimit,
                shouldFetchFromServer = false,
            )
        }
        val hasMoreLocal = totalFilteredCount > safeCurrent
        if (!hasMoreLocal && !hasMoreServer) {
            return LoadMorePlan(
                updatedVisibleLimit = safeCurrent,
                shouldFetchFromServer = false,
            )
        }
        val nextOnlineLimit = safeCurrent + pageSize
        val shouldFetch = nextOnlineLimit > totalFilteredCount && hasMoreServer
        return LoadMorePlan(
            updatedVisibleLimit = nextOnlineLimit,
            shouldFetchFromServer = shouldFetch,
        )
    }
}
