package com.example.data.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class StockBatchExpiryTest {

    private fun localTimeMillis(
        timeZone: TimeZone,
        year: Int,
        monthOneBased: Int,
        day: Int,
        hour: Int = 10,
    ): Long = Calendar.getInstance(timeZone).apply {
        clear()
        set(year, monthOneBased - 1, day, hour, 0, 0)
    }.timeInMillis

    @Test
    fun `expires today returns zero`() {
        val nyTz = TimeZone.getTimeZone("America/New_York")
        val nowMillis = localTimeMillis(nyTz, 2026, 6, 15, hour = 23)
        assertEquals(0L, StockBatch.computeDaysUntilExpiry("2026-06-15", nowMillis, nyTz))
    }

    @Test
    fun `expired yesterday returns minus one`() {
        val nyTz = TimeZone.getTimeZone("America/New_York")
        val nowMillis = localTimeMillis(nyTz, 2026, 6, 15, hour = 8)
        assertEquals(-1L, StockBatch.computeDaysUntilExpiry("2026-06-14", nowMillis, nyTz))
    }

    @Test
    fun `date range across spring-forward DST transition is exact`() {
        // US Eastern DST spring-forward happens on 2026-03-08 (23-hour day)
        val nyTz = TimeZone.getTimeZone("America/New_York")
        val dayBeforeDst = localTimeMillis(nyTz, 2026, 3, 7, hour = 0)
        assertEquals(2L, StockBatch.computeDaysUntilExpiry("2026-03-09", dayBeforeDst, nyTz))

        val dayAfterDst = localTimeMillis(nyTz, 2026, 3, 9, hour = 1)
        assertEquals(-1L, StockBatch.computeDaysUntilExpiry("2026-03-08", dayAfterDst, nyTz))
    }

    @Test
    fun `date range across fall-back DST transition is exact`() {
        // US Eastern DST fall-back happens on 2026-11-01 (25-hour day)
        val nyTz = TimeZone.getTimeZone("America/New_York")
        val dayBeforeFallback = localTimeMillis(nyTz, 2026, 10, 31, hour = 0)
        assertEquals(2L, StockBatch.computeDaysUntilExpiry("2026-11-02", dayBeforeFallback, nyTz))

        val dayAfterFallback = localTimeMillis(nyTz, 2026, 11, 2, hour = 0)
        assertEquals(-1L, StockBatch.computeDaysUntilExpiry("2026-11-01", dayAfterFallback, nyTz))
    }
}
