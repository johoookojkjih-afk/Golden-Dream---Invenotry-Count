package com.example.util

import com.example.util.InventorySearchUtils.matchesSkuAndName
import com.example.util.InventorySearchUtils.searchAndSort
import com.example.util.InventorySearchUtils.searchSortedComparator
import com.example.util.InventorySearchUtils.skuAndNameMatchTier
import com.example.util.InventorySearchUtils.tokenizeSearchQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InventorySearchUtilsTest {

    private data class StubSkuItem(val sku: String, val name: String)

    @Test
    fun `tokenizeSearchQuery trims whitespace and handles multi-word queries`() {
        assertTrue(tokenizeSearchQuery("   ").isEmpty())
        assertEquals(listOf("aer00001"), tokenizeSearchQuery("  aer00001  "))
        assertEquals(listOf("brass", "valve", "1/2"), tokenizeSearchQuery("brass   valve\t1/2"))
    }

    @Test
    fun `matchesSkuAndName matches case-insensitively across SKU and Item Name tokens`() {
        val tokens = tokenizeSearchQuery("aer valve")
        assertTrue(matchesSkuAndName(sku = "AER00012", name = "Brass Ball Valve 1/2", tokens = tokens))
        assertFalse(matchesSkuAndName(sku = "AER00012", name = "Steel Hex Bolt", tokens = tokens))
        assertFalse(matchesSkuAndName(sku = "BGT00005", name = "Brass Ball Valve 1/2", tokens = tokens))
    }

    @Test
    fun `matchesSkuAndName supports partial numeric SKU lookups and multi-word item names`() {
        assertTrue(matchesSkuAndName("AER00145", "Hydraulic Hose", tokenizeSearchQuery("0145")))
        assertTrue(matchesSkuAndName("AER00145", "Hydraulic Hose High Pressure", tokenizeSearchQuery("pressure hose")))
    }

    @Test
    fun `searchSortedComparator ranks exact SKU, SKU prefix, Name prefix, then natural SKU order`() {
        val items = listOf(
            StubSkuItem("AER00100", "Valve Gasket"),
            StubSkuItem("AER00012", "AER001 Special Cap"),
            StubSkuItem("AER00010", "Standard Bolt"),
            StubSkuItem("AER001", "Primary Valve"),
            StubSkuItem("AER0010", "Secondary Valve"),
            StubSkuItem("AER0002", "Auxiliary Pipe"),
        )

        val sorted = items
            .filter { matchesSkuAndName(it.sku, it.name, tokenizeSearchQuery("AER001")) }
            .sortedWith(searchSortedComparator("AER001", { it.sku }, { it.name }))

        assertEquals(
            listOf("AER001", "AER0010", "AER00100", "AER00012"),
            sorted.map { it.sku },
        )
    }

    @Test
    fun `empty query preserves natural ascending SKU sorting`() {
        val items = listOf(
            StubSkuItem("AER00010", "Ten"),
            StubSkuItem("AER00002", "Two"),
            StubSkuItem("AER00001", "One"),
        )

        val sorted = items.sortedWith(searchSortedComparator("", { it.sku }, { it.name }))
        assertEquals(listOf("AER00001", "AER00002", "AER00010"), sorted.map { it.sku })
        assertEquals(0, skuAndNameMatchTier("AER00001", "One", ""))
    }

    @Test
    fun `searchAndSort preserves pre-sorted order on blank query and ranks matches on non-empty query`() {
        val preSorted = listOf(
            StubSkuItem("AER00001", "Alpha Seal"),
            StubSkuItem("AER00002", "Beta Valve"),
            StubSkuItem("AER00010", "Gamma Valve"),
            StubSkuItem("AER00100", "Valve Core"),
        )

        val unfiltered = searchAndSort(
            sortedBaseItems = preSorted,
            query = "   ",
            skuSelector = { it.sku },
            nameSelector = { it.name },
            predicate = { it.sku != "AER00002" },
        )
        assertEquals(listOf("AER00001", "AER00010", "AER00100"), unfiltered.map { it.sku })

        val searched = searchAndSort(
            sortedBaseItems = preSorted,
            query = "Valve",
            skuSelector = { it.sku },
            nameSelector = { it.name },
            predicate = { true },
        )
        // "Valve Core" starts with "Valve" (tier 2) before "Beta Valve" & "Gamma Valve" (tier 4)
        assertEquals(listOf("AER00100", "AER00002", "AER00010"), searched.map { it.sku })
    }
}
