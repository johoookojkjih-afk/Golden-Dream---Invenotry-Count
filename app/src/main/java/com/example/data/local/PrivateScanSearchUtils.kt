package com.example.data.local

import com.example.util.ScanTextExtractor

data class ScannedDocumentSearchResult(
    val documentWithItems: ScannedDocumentWithItems,
    val matchedAttachedItemNames: List<String>,
    val matchedExtractedTextSnippet: String? = null,
)

object PrivateScanSearchUtils {
    fun formatLinkedItemsBadge(count: Int): String = when (count) {
        1 -> "1 Linked Item"
        else -> "${count.coerceAtLeast(0)} Linked Items"
    }

    fun filterDocuments(
        documents: List<ScannedDocumentWithItems>,
        rawQuery: String,
    ): List<ScannedDocumentSearchResult> {
        val query = rawQuery.trim()
        if (query.isEmpty()) {
            return documents.map { doc ->
                ScannedDocumentSearchResult(
                    documentWithItems = doc,
                    matchedAttachedItemNames = emptyList(),
                    matchedExtractedTextSnippet = null,
                )
            }
        }

        val needle = query.lowercase()
        return documents.mapNotNull { entry ->
            val titleMatches = entry.document.title.lowercase().contains(needle)
            val matchedItems = entry.attachedItems
                .filter { it.itemName.lowercase().contains(needle) }
                .map { it.itemName }
            val textSnippet = ScanTextExtractor.extractMatchingSnippet(
                text = entry.document.extractedText,
                rawQuery = query,
            )

            if (titleMatches || matchedItems.isNotEmpty() || textSnippet != null) {
                ScannedDocumentSearchResult(
                    documentWithItems = entry,
                    matchedAttachedItemNames = matchedItems,
                    matchedExtractedTextSnippet = textSnippet,
                )
            } else {
                null
            }
        }
    }
}
