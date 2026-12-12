package com.example.util

import com.example.data.local.AttachedScanItemEntity
import com.example.data.local.ScannedDocumentEntity
import com.example.data.local.ScannedDocumentWithItems
import com.example.data.model.InventoryItem
import com.example.data.model.StockBatch
import com.example.data.model.TeamMessage
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class SharedScanUtilsTest {

    @Test
    fun `compressJpegUnderLimit steps down from quality 75 until under 700 KB`() {
        val triedQualities = mutableListOf<Int>()
        val result = SharedScanUtils.compressJpegUnderLimit { quality ->
            triedQualities += quality
            val size = when {
                quality >= 75 -> 820_000
                quality >= 65 -> 730_000
                else -> 540_000
            }
            ByteArray(size)
        }

        assertTrue(result.isSuccess)
        val (bytes, qualityUsed) = result.getOrThrow()
        assertEquals(55, qualityUsed)
        assertEquals(540_000, bytes.size)
        assertEquals(listOf(75, 65, 55), triedQualities)
    }

    @Test
    fun `compressJpegUnderLimit returns failure when page never fits under 700 KB`() {
        val result = SharedScanUtils.compressJpegUnderLimit {
            ByteArray(750_000)
        }

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("700 KB"))
    }

    @Test
    fun `resolveSharePageGroup groups multi-page scan siblings sorted by page index`() {
        val baseTime = 1_700_000_000_000L
        val pages = (1..7).map { idx ->
            ScannedDocumentWithItems(
                document = ScannedDocumentEntity(
                    id = "doc_$idx",
                    title = "Receiving Slip ($idx/7)",
                    imageFileName = "scan_$idx.jpg",
                    filterMode = "ORIGINAL",
                    createdAt = baseTime + idx,
                    updatedAt = baseTime + idx,
                ),
                attachedItems = emptyList(),
            )
        }
        val unrelated = ScannedDocumentWithItems(
            document = ScannedDocumentEntity(
                id = "other",
                title = "Other Invoice",
                imageFileName = "other.jpg",
                filterMode = "ORIGINAL",
                createdAt = baseTime + 10,
                updatedAt = baseTime + 10,
            ),
            attachedItems = emptyList(),
        )

        val resolved = SharedScanUtils.resolveSharePageGroup(
            selected = pages[2],
            allScans = (pages.reversed() + unrelated),
        )

        assertEquals(7, resolved.size)
        assertEquals((1..7).map { "doc_$it" }, resolved.map { it.document.id })
        assertEquals("Receiving Slip", SharedScanUtils.deriveSharedScanTitle(resolved))
    }

    @Test
    fun `buildAttachedScanItemRefs maps SKU warehouse batch and never copies inStockQty in blind mode`() {
        val invItem = InventoryItem(
            id = "item_lbl_400",
            sku = "lbl-400",
            name = "Thermal Labels",
            warehouseName = "Main Warehouse",
            uom = "rolls",
            inStockQty = 999.0,
        )
        val batch = StockBatch(
            id = "batch_1",
            itemId = "item_lbl_400",
            batchNumber = "LOT-2026A",
            expiryDate = "2027-01-31",
        )
        val attached = listOf(
            AttachedScanItemEntity(
                id = "att_1",
                documentId = "doc_1",
                itemName = "Thermal Labels (LBL-400)",
                quantityValue = "40",
                unitOfMeasure = "rolls",
                notes = "Batch LOT-2026A",
                isChecked = true,
                createdAt = 1L,
                updatedAt = 1L,
            ),
            AttachedScanItemEntity(
                id = "att_2",
                documentId = "doc_1",
                itemName = "Custom Pallet Wrap",
                quantityValue = "",
                unitOfMeasure = "pcs",
                notes = "",
                isChecked = false,
                createdAt = 2L,
                updatedAt = 2L,
            ),
        )

        val refs = SharedScanUtils.buildAttachedScanItemRefs(
            attachedItems = attached,
            inventoryItems = listOf(invItem),
            batches = listOf(batch),
            blindCountMode = true,
        )

        assertEquals(2, refs.size)
        assertEquals("item_lbl_400", refs[0].itemId)
        assertEquals("LBL-400", refs[0].sku)
        assertEquals("Thermal Labels", refs[0].itemName)
        assertEquals("40", refs[0].qty)
        assertEquals("rolls", refs[0].uom)
        assertEquals("Main Warehouse", refs[0].warehouseName)
        assertEquals("LOT-2026A", refs[0].batchNumber)
        assertEquals("2027-01-31", refs[0].expiryDate)

        assertEquals("", refs[1].itemId)
        assertEquals("", refs[1].sku)
        assertEquals("Custom Pallet Wrap", refs[1].itemName)
        assertEquals("", refs[1].qty)

        val taggedInBlindMode = SharedScanUtils.filterTaggedMapsForBlindMode(
            taggedMaps = listOf(mapOf("itemId" to "item_lbl_400", "erpClosingBalance" to 999.0)),
            blindCountMode = true,
        )
        assertTrue(taggedInBlindMode.isEmpty())
    }

    @Test
    fun `selectExpiredMessagesForCleanup filters expireAt before now sorts oldest first and caps at 10`() {
        val nowMs = 1_800_000_000_000L
        val messages = buildList {
            // 12 expired messages out of order
            for (idx in 12 downTo 1) {
                add(
                    TeamMessage(
                        id = "exp_$idx",
                        scanPageCount = 1,
                        expireAt = Timestamp(Date(nowMs - (13L - idx) * 60_000L)),
                    ),
                )
            }
            // Equal to now -> NOT expired
            add(TeamMessage(id = "exact_now", scanPageCount = 1, expireAt = Timestamp(Date(nowMs))))
            // Future -> active
            add(TeamMessage(id = "future", scanPageCount = 2, expireAt = Timestamp(Date(nowMs + 86_400_000L))))
            // Null expireAt -> normal text message, never selected
            add(TeamMessage(id = "plain_msg", expireAt = null))
            // Blank ID -> skipped
            add(TeamMessage(id = "", scanPageCount = 1, expireAt = Timestamp(Date(nowMs - 999_000L))))
        }

        val selected = SharedScanUtils.selectExpiredMessagesForCleanup(
            messages = messages,
            nowMillis = nowMs,
        )

        assertEquals(10, selected.size)
        // Oldest expired first: exp_1 (now - 12m) .. exp_10 (now - 3m)
        assertEquals((1..10).map { "exp_$it" }, selected.map { it.id })
    }
}
