package com.example.ui.inventory

import com.example.data.model.InventoryItem
import org.junit.Assert.assertEquals
import org.junit.Test

class StockCountDraftSyncTest {

    private fun countedItem(
        goodQty: Double = 25.0,
        damagedQty: Double = 2.0,
        notes: String = "Synced warehouse note",
        varianceReason: String = "Damaged / Broken",
    ) = InventoryItem(
        id = "item-1",
        sku = "CHM-01",
        name = "Resin Drum",
        inStockQty = 30.0,
        physicalCountQty = goodQty + damagedQty,
        goodCountQty = goodQty,
        damagedCountQty = damagedQty,
        countNotes = notes,
        varianceReason = varianceReason,
    )

    @Test
    fun cleanDraftFieldsUpdateFromRemoteSnapshot() {
        val remote = countedItem()
        val initial = StockCountDraftState(
            goodText = "",
            damagedText = "0",
            notesText = "",
            selectedVarianceReason = "",
            isGoodDirty = false,
            isDamagedDirty = false,
            isNotesDirty = false,
            isVarianceReasonDirty = false,
        )

        val reconciled = reconcileStockCountDraftFromRemote(
            item = remote,
            current = initial,
            justSavedReveal = false,
        )

        assertEquals("25", reconciled.goodText)
        assertEquals("2", reconciled.damagedText)
        assertEquals("Synced warehouse note", reconciled.notesText)
        assertEquals("Damaged / Broken", reconciled.selectedVarianceReason)
    }

    @Test
    fun dirtyFieldsPreserveLocalEditsWhenRemoteSyncArrives() {
        val remote = countedItem(
            goodQty = 99.0,
            damagedQty = 4.0,
            notes = "Teammate overwrite",
            varianceReason = "Wrong Location",
        )
        val userEditing = StockCountDraftState(
            goodText = "12.5",
            damagedText = "1",
            notesText = "User typed note",
            selectedVarianceReason = "Short Shipped",
            isGoodDirty = true,
            isDamagedDirty = true,
            isNotesDirty = true,
            isVarianceReasonDirty = true,
        )

        val reconciled = reconcileStockCountDraftFromRemote(
            item = remote,
            current = userEditing,
            justSavedReveal = false,
        )

        assertEquals(userEditing, reconciled)
    }

    @Test
    fun mixedDirtyAndCleanFieldsOnlyUpdateCleanOnesWithoutOverwritingNonBlankNotes() {
        val remote = countedItem(
            goodQty = 40.0,
            damagedQty = 3.0,
            notes = "Remote note",
            varianceReason = "Unit / Pack Mismatch",
        )
        val mixed = StockCountDraftState(
            goodText = "18",
            damagedText = "0",
            notesText = "Existing typed note",
            selectedVarianceReason = "",
            isGoodDirty = true,
            isDamagedDirty = false,
            isNotesDirty = false,
            isVarianceReasonDirty = false,
        )

        val reconciled = reconcileStockCountDraftFromRemote(
            item = remote,
            current = mixed,
            justSavedReveal = false,
        )

        assertEquals("18", reconciled.goodText)
        assertEquals("3", reconciled.damagedText)
        assertEquals("Existing typed note", reconciled.notesText)
        assertEquals("Unit / Pack Mismatch", reconciled.selectedVarianceReason)
    }

    @Test
    fun justSavedRevealAndUncountedRemoteSkipOverwrite() {
        val remoteCounted = countedItem()
        val localDraft = StockCountDraftState(
            goodText = "10",
            damagedText = "1",
            notesText = "Draft",
            selectedVarianceReason = "Pending",
            isGoodDirty = false,
            isDamagedDirty = false,
            isNotesDirty = false,
            isVarianceReasonDirty = false,
        )

        val duringReveal = reconcileStockCountDraftFromRemote(
            item = remoteCounted,
            current = localDraft,
            justSavedReveal = true,
        )
        assertEquals(localDraft, duringReveal)

        val uncountedRemote = InventoryItem(
            id = "item-1",
            sku = "CHM-01",
            name = "Resin Drum",
            inStockQty = 30.0,
            physicalCountQty = null,
        )
        val whileUncounted = reconcileStockCountDraftFromRemote(
            item = uncountedRemote,
            current = localDraft,
            justSavedReveal = false,
        )
        assertEquals(localDraft, whileUncounted)
    }
}
