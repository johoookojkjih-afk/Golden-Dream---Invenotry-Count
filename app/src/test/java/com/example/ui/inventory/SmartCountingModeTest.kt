package com.example.ui.inventory

import org.junit.Assert.assertEquals
import org.junit.Test

class SmartCountingModeTest {

    @Test
    fun resolveSmartCountingMode_prefersBatchLotWhenBatchesExist() {
        assertEquals(
            SheetCountingMode.BATCH_LOT,
            resolveSmartCountingMode(hasBatches = true, hasLocations = false),
        )
        assertEquals(
            SheetCountingMode.BATCH_LOT,
            resolveSmartCountingMode(hasBatches = true, hasLocations = true),
        )
    }

    @Test
    fun resolveSmartCountingMode_selectsLocationWiseWhenOnlyLocationsExist() {
        assertEquals(
            SheetCountingMode.LOCATION_WISE,
            resolveSmartCountingMode(hasBatches = false, hasLocations = true),
        )
    }

    @Test
    fun resolveSmartCountingMode_defaultsToLocationWiseForUnbatchedWithoutLocations() {
        assertEquals(
            SheetCountingMode.LOCATION_WISE,
            resolveSmartCountingMode(hasBatches = false, hasLocations = false),
        )
        assertEquals(2, SheetCountingMode.entries.size)
    }
}
