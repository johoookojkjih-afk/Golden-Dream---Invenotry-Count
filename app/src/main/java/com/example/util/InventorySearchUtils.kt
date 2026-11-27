package com.example.util

import com.example.util.QuantityAndSortUtils.naturalSkuComparator

/**
 * Pure, allocation-light real-time SKU & Item Name search utilities for large ERP inventories.
 */
object InventorySearchUtils {

    private val whitespaceRegex = Regex("\\s+")

    /**
     * Splits a raw user query into normalized non-blank search tokens.
     */
    fun tokenizeSearchQuery(query: String): List<String> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        return trimmed.split(whitespaceRegex).filter { it.isNotEmpty() }
    }

    /**
     * Returns true when every query token matches either the item's SKU or Item Name (case-insensitive).
     * Supports single SKU substrings (e.g. "AER00012", "0012"), item names ("valve"), and
     * multi-token queries spanning SKU and/or Name (e.g. "aer valve", "brass 1/2").
     */
    fun matchesSkuAndName(
        sku: String,
        name: String,
        tokens: List<String>,
    ): Boolean {
        if (tokens.isEmpty()) return true
        for (token in tokens) {
            if (!sku.contains(token, ignoreCase = true) &&
                !name.contains(token, ignoreCase = true)
            ) {
                return false
            }
        }
        return true
    }

    /**
     * Ranks search hits so exact SKU matches appear first, followed by SKU prefixes,
     * Item Name prefixes, SKU substrings, and general matches.
     */
    fun skuAndNameMatchTier(
        sku: String,
        name: String,
        normalizedQuery: String,
    ): Int {
        if (normalizedQuery.isEmpty()) return 0
        val trimmedSku = sku.trim()
        val trimmedName = name.trim()
        return when {
            trimmedSku.equals(normalizedQuery, ignoreCase = true) -> 0
            trimmedSku.startsWith(normalizedQuery, ignoreCase = true) -> 1
            trimmedName.startsWith(normalizedQuery, ignoreCase = true) -> 2
            trimmedSku.contains(normalizedQuery, ignoreCase = true) -> 3
            else -> 4
        }
    }

    /**
     * Comparator that preserves ascending natural SKU order when idle, and ranks exact/prefix
     * SKU & Item Name hits first (breaking ties with natural SKU order) when searching.
     */
    fun <T> searchSortedComparator(
        query: String,
        skuSelector: (T) -> String,
        nameSelector: (T) -> String,
    ): Comparator<T> {
        val baseSkuComparator = naturalSkuComparator(skuSelector, nameSelector)
        val normalizedQuery = query.trim()
        if (normalizedQuery.isEmpty()) return baseSkuComparator

        return Comparator { a, b ->
            val tierA = skuAndNameMatchTier(skuSelector(a), nameSelector(a), normalizedQuery)
            val tierB = skuAndNameMatchTier(skuSelector(b), nameSelector(b), normalizedQuery)
            if (tierA != tierB) {
                tierA.compareTo(tierB)
            } else {
                baseSkuComparator.compare(a, b)
            }
        }
    }

    /**
     * Filters [sortedBaseItems] (assumed pre-sorted in ascending natural SKU order) by SKU/Name
     * query tokens and [predicate]. Preserves the existing natural SKU order in O(N) when [query]
     * is blank, and ranks relevant matches first when [query] is non-empty.
     */
    fun <T> searchAndSort(
        sortedBaseItems: List<T>,
        query: String,
        skuSelector: (T) -> String,
        nameSelector: (T) -> String,
        predicate: (T) -> Boolean,
    ): List<T> {
        val normalizedQuery = query.trim()
        val tokens = tokenizeSearchQuery(normalizedQuery)
        val filtered = sortedBaseItems.filter { item ->
            matchesSkuAndName(skuSelector(item), nameSelector(item), tokens) && predicate(item)
        }
        return if (normalizedQuery.isEmpty()) {
            filtered
        } else {
            filtered.sortedWith(searchSortedComparator(normalizedQuery, skuSelector, nameSelector))
        }
    }
}
