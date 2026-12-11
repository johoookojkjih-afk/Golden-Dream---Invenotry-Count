package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflinePaginationUtilsTest {

    @Test
    fun sliceLocalPage_handlesEmptyZeroItemCacheOfflineAndOnline() {
        val offlineEmpty = OfflinePaginationUtils.sliceLocalPage(
            allFilteredItems = emptyList<String>(),
            visibleLimit = 20,
            hasMoreServer = true,
            isOnline = false,
        )
        assertTrue(offlineEmpty.visibleItems.isEmpty())
        assertEquals(0, offlineEmpty.totalFilteredCount)
        assertFalse(offlineEmpty.hasMoreLocal)
        assertFalse(offlineEmpty.hasMoreCloud)
        assertFalse(offlineEmpty.hasMoreItems)
        assertFalse(offlineEmpty.isOfflineCacheEnd)

        val onlineEmpty = OfflinePaginationUtils.sliceLocalPage(
            allFilteredItems = emptyList<String>(),
            visibleLimit = 20,
            hasMoreServer = true,
            isOnline = true,
        )
        assertTrue(onlineEmpty.visibleItems.isEmpty())
        assertTrue(onlineEmpty.hasMoreCloud)
        assertTrue(onlineEmpty.hasMoreItems)
    }

    @Test
    fun sliceLocalPage_handlesSubPageAndExactBoundaryOffline() {
        val twelveItems = (1..12).map { "SKU-$it" }
        val twelveOfflineComplete = OfflinePaginationUtils.sliceLocalPage(
            allFilteredItems = twelveItems,
            visibleLimit = 20,
            hasMoreServer = false,
            isOnline = false,
        )
        assertEquals(12, twelveOfflineComplete.visibleItems.size)
        assertFalse(twelveOfflineComplete.hasMoreItems)
        assertFalse(twelveOfflineComplete.isOfflineCacheEnd)

        val twelveOfflineWithMoreCloud = OfflinePaginationUtils.sliceLocalPage(
            allFilteredItems = twelveItems,
            visibleLimit = 20,
            hasMoreServer = true,
            isOnline = false,
        )
        assertEquals(12, twelveOfflineWithMoreCloud.visibleItems.size)
        assertFalse(twelveOfflineWithMoreCloud.hasMoreItems)
        assertTrue(twelveOfflineWithMoreCloud.isOfflineCacheEnd)

        val twentyItems = (1..20).map { "SKU-$it" }
        val twentyOffline = OfflinePaginationUtils.sliceLocalPage(
            allFilteredItems = twentyItems,
            visibleLimit = 20,
            hasMoreServer = false,
            isOnline = false,
        )
        assertEquals(20, twentyOffline.visibleItems.size)
        assertFalse(twentyOffline.hasMoreLocal)
        assertFalse(twentyOffline.hasMoreItems)
    }

    @Test
    fun offlinePagination_stepsThrough140CachedItems20AtATimeWithoutServerOrBloat() {
        val cached140 = (1..140).map { idx -> "SKU-${idx.toString().padStart(3, '0')}" }
        var visibleLimit = OfflinePaginationUtils.DEFAULT_PAGE_SIZE
        val collectedAll = mutableListOf<String>()
        val pageSizes = mutableListOf<Int>()

        while (true) {
            val slice = OfflinePaginationUtils.sliceLocalPage(
                allFilteredItems = cached140,
                visibleLimit = visibleLimit,
                hasMoreServer = true,
                isOnline = false,
            )
            pageSizes += slice.visibleItems.size
            if (!slice.hasMoreItems) {
                collectedAll.addAll(slice.visibleItems)
                assertTrue(slice.isOfflineCacheEnd)
                break
            }
            assertTrue(slice.hasMoreLocal)
            assertFalse(slice.hasMoreCloud)
            assertFalse(slice.isOfflineCacheEnd)

            val plan = OfflinePaginationUtils.planLoadMore(
                currentVisibleLimit = visibleLimit,
                totalFilteredCount = slice.totalFilteredCount,
                hasMoreServer = true,
                isOnline = false,
                isLoadingMore = false,
            )
            assertFalse(plan.shouldFetchFromServer)
            assertTrue(plan.updatedVisibleLimit > visibleLimit)
            visibleLimit = plan.updatedVisibleLimit
        }

        assertEquals(listOf(20, 40, 60, 80, 100, 120, 140), pageSizes)
        assertEquals(140, collectedAll.size)
        assertEquals(cached140, collectedAll)

        // Repeated calls at end of offline cache never bloat limit or attempt network calls
        val repeatedPlan = OfflinePaginationUtils.planLoadMore(
            currentVisibleLimit = visibleLimit,
            totalFilteredCount = 140,
            hasMoreServer = true,
            isOnline = false,
            isLoadingMore = false,
        )
        assertEquals(140, repeatedPlan.updatedVisibleLimit)
        assertFalse(repeatedPlan.shouldFetchFromServer)
    }

    @Test
    fun offlinePagination_handlesLarge2500ItemCacheCleanlyAndResumesCloudWhenOnline() {
        val large2500 = (1..2500).map { "ITEM-$it" }
        var limit = 20
        repeat(124) {
            val plan = OfflinePaginationUtils.planLoadMore(
                currentVisibleLimit = limit,
                totalFilteredCount = large2500.size,
                hasMoreServer = true,
                isOnline = false,
                isLoadingMore = false,
            )
            assertFalse(plan.shouldFetchFromServer)
            limit = plan.updatedVisibleLimit
        }
        assertEquals(2500, limit)
        val endOfflineSlice = OfflinePaginationUtils.sliceLocalPage(
            allFilteredItems = large2500,
            visibleLimit = limit,
            hasMoreServer = true,
            isOnline = false,
        )
        assertEquals(2500, endOfflineSlice.visibleItems.size)
        assertFalse(endOfflineSlice.hasMoreItems)
        assertTrue(endOfflineSlice.isOfflineCacheEnd)

        // Reconnect: now online -> same limit & state advertises cloud fetch readiness
        val reconnectedSlice = OfflinePaginationUtils.sliceLocalPage(
            allFilteredItems = large2500,
            visibleLimit = limit,
            hasMoreServer = true,
            isOnline = true,
        )
        assertTrue(reconnectedSlice.hasMoreCloud)
        assertTrue(reconnectedSlice.hasMoreItems)
        assertFalse(reconnectedSlice.isOfflineCacheEnd)

        val onlinePlan = OfflinePaginationUtils.planLoadMore(
            currentVisibleLimit = limit,
            totalFilteredCount = large2500.size,
            hasMoreServer = true,
            isOnline = true,
            isLoadingMore = false,
        )
        assertEquals(2520, onlinePlan.updatedVisibleLimit)
        assertTrue(onlinePlan.shouldFetchFromServer)
    }

    @Test
    fun planLoadMore_blocksDuplicateRequestsWhileLoadingAndClampsBelowPageSize() {
        val loadingPlan = OfflinePaginationUtils.planLoadMore(
            currentVisibleLimit = 20,
            totalFilteredCount = 20,
            hasMoreServer = true,
            isOnline = true,
            isLoadingMore = true,
        )
        assertEquals(20, loadingPlan.updatedVisibleLimit)
        assertFalse(loadingPlan.shouldFetchFromServer)

        val clampedPlan = OfflinePaginationUtils.planLoadMore(
            currentVisibleLimit = 5,
            totalFilteredCount = 45,
            hasMoreServer = false,
            isOnline = false,
            isLoadingMore = false,
        )
        assertEquals(40, clampedPlan.updatedVisibleLimit)
        assertFalse(clampedPlan.shouldFetchFromServer)
    }

    @Test
    fun planLoadMore_stopsWhenOnlineAndAllLocalAndServerPagesExhausted() {
        val exhaustedPlan = OfflinePaginationUtils.planLoadMore(
            currentVisibleLimit = 40,
            totalFilteredCount = 35,
            hasMoreServer = false,
            isOnline = true,
            isLoadingMore = false,
        )
        assertEquals(40, exhaustedPlan.updatedVisibleLimit)
        assertFalse(exhaustedPlan.shouldFetchFromServer)

        val clampedSlice = OfflinePaginationUtils.sliceLocalPage(
            allFilteredItems = (1..35).map { "SKU-$it" },
            visibleLimit = 5,
            hasMoreServer = false,
            isOnline = true,
        )
        assertEquals(20, clampedSlice.visibleItems.size)
        assertTrue(clampedSlice.hasMoreLocal)
        assertFalse(clampedSlice.hasMoreCloud)
        assertTrue(clampedSlice.hasMoreItems)
    }
}
