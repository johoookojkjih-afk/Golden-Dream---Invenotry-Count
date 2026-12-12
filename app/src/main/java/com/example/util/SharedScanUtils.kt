package com.example.util

import com.example.data.local.AttachedScanItemEntity
import com.example.data.local.ScannedDocumentWithItems
import com.example.data.model.InventoryItem
import com.example.data.model.SharedScanItemRef
import com.example.data.model.StockBatch
import com.example.data.model.TeamMessage
import kotlin.math.abs

data class CompressedScanPage(
    val jpegBytes: ByteArray,
    val width: Int,
    val height: Int,
    val qualityUsed: Int,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CompressedScanPage) return false
        return jpegBytes.contentEquals(other.jpegBytes) &&
            width == other.width &&
            height == other.height &&
            qualityUsed == other.qualityUsed
    }

    override fun hashCode(): Int {
        var result = jpegBytes.contentHashCode()
        result = 31 * result + width
        result = 31 * result + height
        result = 31 * result + qualityUsed
        return result
    }
}

data class SharedScanPageInput(
    val documentId: String,
    val title: String,
    val imageFile: java.io.File,
    val attachedItems: List<AttachedScanItemEntity> = emptyList(),
)

object SharedScanUtils {
    const val MAX_SHARED_SCAN_PAGES = 5
    const val MAX_SHARED_SCAN_PAGE_BYTES = 700_000
    const val SHARED_SCAN_LONG_EDGE_PX = 1280
    const val SHARED_SCAN_TTL_DAYS = 30L
    const val MAX_ATTACHED_SCAN_REFS = 30
    const val MAX_EXPIRED_CLEANUP_MESSAGES = 10
    val SHARE_JPEG_QUALITY_STEPS: List<Int> = listOf(75, 65, 55, 45, 35, 25, 15)

    private val MULTI_PAGE_TITLE_REGEX = Regex("""^(.*)\s+\((\d+)/(\d+)\)$""")
    private val PAREN_SKU_REGEX = Regex(""".*\(([^()]+)\)\s*$""")
    private const val MULTI_PAGE_GROUP_WINDOW_MS = 5 * 60 * 1000L

    /**
     * Steps down JPEG quality starting from 75 until encoded output is strictly under [maxBytes].
     * Returns [Result.failure] if no quality step fits under [maxBytes].
     */
    fun compressJpegUnderLimit(
        qualities: List<Int> = SHARE_JPEG_QUALITY_STEPS,
        maxBytes: Int = MAX_SHARED_SCAN_PAGE_BYTES,
        encodeAtQuality: (Int) -> ByteArray,
    ): Result<Pair<ByteArray, Int>> {
        var lastBytesCount = 0
        for (quality in qualities) {
            val encoded = encodeAtQuality(quality)
            lastBytesCount = encoded.size
            if (encoded.isNotEmpty() && encoded.size < maxBytes) {
                return Result.success(encoded to quality)
            }
        }
        val sizeKb = (lastBytesCount + 1023) / 1024
        return Result.failure(
            IllegalArgumentException(
                "Scan page is too large (${sizeKb} KB) to fit under 700 KB even after compression and cannot be shared.",
            ),
        )
    }

    /**
     * Resolves sibling pages from a multi-page ML Kit scan session ("Title (1/8)" .. "Title (8/8)")
     * so scans with >5 pages can prompt the user to pick up to 5 pages.
     */
    fun resolveSharePageGroup(
        selected: ScannedDocumentWithItems,
        allScans: List<ScannedDocumentWithItems>,
    ): List<ScannedDocumentWithItems> {
        val match = MULTI_PAGE_TITLE_REGEX.matchEntire(selected.document.title.trim())
            ?: return listOf(selected)
        val baseTitle = match.groupValues[1].trim()
        val totalCount = match.groupValues[3].toIntOrNull() ?: 1
        if (baseTitle.isEmpty() || totalCount <= 1) return listOf(selected)

        val siblings = allScans.mapNotNull { candidate ->
            val candMatch = MULTI_PAGE_TITLE_REGEX.matchEntire(candidate.document.title.trim())
                ?: return@mapNotNull null
            val candBase = candMatch.groupValues[1].trim()
            val candPage = candMatch.groupValues[2].toIntOrNull() ?: return@mapNotNull null
            val candTotal = candMatch.groupValues[3].toIntOrNull() ?: return@mapNotNull null
            val timeClose = abs(candidate.document.createdAt - selected.document.createdAt) <=
                MULTI_PAGE_GROUP_WINDOW_MS
            if (candBase == baseTitle && candTotal == totalCount && timeClose) {
                candPage to candidate
            } else {
                null
            }
        }
            .sortedWith(compareBy<Pair<Int, ScannedDocumentWithItems>> { it.first }.thenBy { it.second.document.createdAt })
            .map { it.second }
            .distinctBy { it.document.id }

        if (siblings.size <= 1) return listOf(selected)
        return if (siblings.any { it.document.id == selected.document.id }) {
            siblings
        } else {
            listOf(selected) + siblings
        }
    }

    fun deriveSharedScanTitle(pages: List<ScannedDocumentWithItems>): String {
        val firstTitle = pages.firstOrNull()?.document?.title?.trim().orEmpty()
        if (pages.size <= 1) {
            return firstTitle.ifBlank { "Shared Scan" }.take(120)
        }
        val match = MULTI_PAGE_TITLE_REGEX.matchEntire(firstTitle)
        val base = match?.groupValues?.getOrNull(1)?.trim().orEmpty()
        return base.ifBlank { firstTitle }.ifBlank { "Shared Scan" }.take(120)
    }

    fun deriveSharedScanTitleFromInputs(pages: List<SharedScanPageInput>): String {
        val firstTitle = pages.firstOrNull()?.title?.trim().orEmpty()
        if (pages.size <= 1) {
            return firstTitle.ifBlank { "Shared Scan" }.take(120)
        }
        val match = MULTI_PAGE_TITLE_REGEX.matchEntire(firstTitle)
        val base = match?.groupValues?.getOrNull(1)?.trim().orEmpty()
        return base.ifBlank { firstTitle }.ifBlank { "Shared Scan" }.take(120)
    }

    /**
     * Converts scan-attached checklist items into Firestore [SharedScanItemRef] entries.
     * Respects [blindCountMode] by never falling back to ERP stock balances (`inStockQty`).
     */
    fun buildAttachedScanItemRefs(
        attachedItems: List<AttachedScanItemEntity>,
        inventoryItems: List<InventoryItem>,
        batches: List<StockBatch> = emptyList(),
        blindCountMode: Boolean = false,
    ): List<SharedScanItemRef> {
        if (attachedItems.isEmpty()) return emptyList()
        // Keep blindCountMode parameter explicit so callers & tests verify ERP balances are never injected.
        @Suppress("UNUSED_VARIABLE")
        val hideErpBalance = blindCountMode

        val seenKeys = LinkedHashSet<String>()
        val result = ArrayList<SharedScanItemRef>(minOf(attachedItems.size, MAX_ATTACHED_SCAN_REFS))

        for (attached in attachedItems) {
            val rawName = attached.itemName.trim()
            if (rawName.isBlank()) continue

            val parenSku = PAREN_SKU_REGEX.matchEntire(rawName)?.groupValues?.getOrNull(1)?.trim()
            val matchedItem = inventoryItems.firstOrNull { inv ->
                inv.sku.isNotBlank() && "${inv.name} (${inv.sku})".equals(rawName, ignoreCase = true)
            } ?: inventoryItems.firstOrNull { inv ->
                inv.name.equals(rawName, ignoreCase = true)
            } ?: if (!parenSku.isNullOrBlank()) {
                inventoryItems.firstOrNull { inv -> inv.sku.equals(parenSku, ignoreCase = true) }
            } else {
                null
            }

            val itemBatches = if (matchedItem != null) {
                batches.filter { it.itemId == matchedItem.id }
            } else {
                emptyList()
            }
            val matchedBatch = when {
                itemBatches.isEmpty() -> null
                attached.notes.isNotBlank() -> itemBatches.firstOrNull { b ->
                    b.batchNumber.isNotBlank() &&
                        attached.notes.contains(b.batchNumber, ignoreCase = true)
                } ?: itemBatches.singleOrNull()
                else -> itemBatches.singleOrNull()
            }

            val resolvedItemId = matchedItem?.id?.trim()?.take(128).orEmpty()
            val resolvedSku = matchedItem?.sku?.trim()?.uppercase()?.take(32)
                ?: parenSku?.uppercase()?.take(32).orEmpty()
            val resolvedName = matchedItem?.name?.trim()?.ifBlank { rawName }?.take(120)
                ?: rawName.take(120)
            val resolvedQty = attached.quantityValue.trim().take(32)
            val resolvedUom = attached.unitOfMeasure.trim()
                .ifBlank { matchedItem?.uom?.trim().orEmpty() }
                .take(24)
            val resolvedWarehouse = matchedItem?.warehouseName?.trim()?.take(60).orEmpty()
            val resolvedBatchNumber = matchedBatch?.batchNumber?.trim()?.take(64).orEmpty()
            val resolvedExpiryDate = matchedBatch?.expiryDate?.trim()?.take(32).orEmpty()

            val dedupeKey = listOf(
                resolvedItemId,
                resolvedSku,
                resolvedName.lowercase(),
                resolvedQty,
                resolvedUom.lowercase(),
                resolvedBatchNumber,
            ).joinToString("|")
            if (!seenKeys.add(dedupeKey)) continue

            result += SharedScanItemRef(
                itemId = resolvedItemId,
                sku = resolvedSku,
                itemName = resolvedName,
                qty = resolvedQty,
                uom = resolvedUom,
                warehouseName = resolvedWarehouse,
                batchNumber = resolvedBatchNumber,
                expiryDate = resolvedExpiryDate,
            )
            if (result.size >= MAX_ATTACHED_SCAN_REFS) break
        }
        return result
    }

    /**
     * Ensures tagged-item maps attached to a shared scan message respect [blindCountMode].
     * When [blindCountMode] is true, any entry containing `erpClosingBalance` is omitted.
     */
    fun filterTaggedMapsForBlindMode(
        taggedMaps: List<Map<String, Any?>>,
        blindCountMode: Boolean,
    ): List<Map<String, Any?>> =
        if (blindCountMode) {
            emptyList()
        } else {
            taggedMaps
        }

    /**
     * Selects up to [maxMessages] messages whose `expireAt` is strictly before [nowMillis],
     * ordered oldest-expired-first so small-batch client cleanup deletes stale docs deterministically.
     */
    fun selectExpiredMessagesForCleanup(
        messages: List<TeamMessage>,
        nowMillis: Long,
        maxMessages: Int = MAX_EXPIRED_CLEANUP_MESSAGES,
    ): List<TeamMessage> {
        if (messages.isEmpty() || maxMessages <= 0) return emptyList()
        return messages
            .asSequence()
            .filter { msg ->
                val exp = msg.expireAt
                msg.id.isNotBlank() && exp != null && exp.toDate().time < nowMillis
            }
            .sortedBy { it.expireAt?.toDate()?.time ?: Long.MAX_VALUE }
            .take(maxMessages)
            .toList()
    }
}
