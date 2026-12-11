package com.example.data.local

import org.junit.Assert.assertEquals
import org.junit.Test

class PrivateScanSearchUtilsTest {

    private fun sampleDoc(
        id: String,
        title: String,
        itemNames: List<String>,
        extractedText: String = "",
    ): ScannedDocumentWithItems = ScannedDocumentWithItems(
        document = ScannedDocumentEntity(
            id = id,
            title = title,
            imageFileName = "$id.jpg",
            filterMode = "MAGIC_COLOR",
            extractedText = extractedText,
            createdAt = 1_700_000_000_000L,
            updatedAt = 1_700_000_000_000L,
        ),
        attachedItems = itemNames.mapIndexed { idx, name ->
            AttachedScanItemEntity(
                id = "${id}_item_$idx",
                documentId = id,
                itemName = name,
                quantityValue = "${idx + 1} pcs",
                notes = "",
                isChecked = idx % 2 == 0,
                createdAt = 1_700_000_000_000L + idx,
                updatedAt = 1_700_000_000_000L + idx,
            )
        },
    )

    @Test
    fun formatLinkedItemsBadge_usesSingularAndPluralCorrectly() {
        assertEquals("0 Linked Items", PrivateScanSearchUtils.formatLinkedItemsBadge(0))
        assertEquals("1 Linked Item", PrivateScanSearchUtils.formatLinkedItemsBadge(1))
        assertEquals("3 Linked Items", PrivateScanSearchUtils.formatLinkedItemsBadge(3))
    }

    @Test
    fun filterDocuments_matchesTitleAttachedItemNamesOrExtractedTextCaseInsensitively() {
        val doc1 = sampleDoc(
            id = "doc1",
            title = "Delivery Receipt #104",
            itemNames = listOf("Titanium Dioxide", "Solvent X"),
            extractedText = "Supplier: Acme Chem\nInvoice No: INV-9981\nBatch: B442",
        )
        val doc2 = sampleDoc(
            id = "doc2",
            title = "Warehouse Gate Pass",
            itemNames = listOf("Resin Drum 200L"),
            extractedText = "Gate 4 Outbound\nDriver: Ali Khan",
        )
        val doc3 = sampleDoc(
            id = "doc3",
            title = "Blank Scan",
            itemNames = emptyList(),
        )
        val all = listOf(doc1, doc2, doc3)

        // Blank query returns all
        assertEquals(3, PrivateScanSearchUtils.filterDocuments(all, "   ").size)

        // Title match
        val byTitle = PrivateScanSearchUtils.filterDocuments(all, "receipt")
        assertEquals(listOf("doc1"), byTitle.map { it.documentWithItems.document.id })
        assertEquals(emptyList<String>(), byTitle.first().matchedAttachedItemNames)

        // Attached item match even though picture title doesn't mention it
        val byItem = PrivateScanSearchUtils.filterDocuments(all, "resin")
        assertEquals(listOf("doc2"), byItem.map { it.documentWithItems.document.id })
        assertEquals(listOf("Resin Drum 200L"), byItem.first().matchedAttachedItemNames)

        // Extracted OCR text match even when title and attached items don't contain it
        val byExtractedText = PrivateScanSearchUtils.filterDocuments(all, "INV-9981")
        assertEquals(listOf("doc1"), byExtractedText.map { it.documentWithItems.document.id })
        assertEquals("Invoice No: INV-9981", byExtractedText.first().matchedExtractedTextSnippet)
    }
}
