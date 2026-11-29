package com.example.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class WeeklyReminderScheduleTest {

    private val utc = TimeZone.getTimeZone("UTC")

    private fun calAt(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long {
        return Calendar.getInstance(utc).apply {
            set(year, month, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun computeNextMondayNineAmMillis_beforeNineOnMonday_schedulesSameDay() {
        // 2026-11-30 is Monday
        val monday859 = calAt(2026, Calendar.NOVEMBER, 30, 8, 59)
        val next = WeeklyStockReminderManager.computeNextMondayNineAmMillis(monday859, utc)

        val resultCal = Calendar.getInstance(utc).apply { timeInMillis = next }
        assertEquals(Calendar.MONDAY, resultCal.get(Calendar.DAY_OF_WEEK))
        assertEquals(2026, resultCal.get(Calendar.YEAR))
        assertEquals(Calendar.NOVEMBER, resultCal.get(Calendar.MONTH))
        assertEquals(30, resultCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(9, resultCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, resultCal.get(Calendar.MINUTE))
        assertEquals(0, resultCal.get(Calendar.SECOND))
    }

    @Test
    fun computeNextMondayNineAmMillis_atOrAfterNineOnMonday_schedulesFollowingMonday() {
        // 2026-11-30 09:00 Monday -> next Monday 2026-12-07 09:00
        val monday900 = calAt(2026, Calendar.NOVEMBER, 30, 9, 0)
        val next = WeeklyStockReminderManager.computeNextMondayNineAmMillis(monday900, utc)

        val resultCal = Calendar.getInstance(utc).apply { timeInMillis = next }
        assertEquals(Calendar.MONDAY, resultCal.get(Calendar.DAY_OF_WEEK))
        assertEquals(Calendar.DECEMBER, resultCal.get(Calendar.MONTH))
        assertEquals(7, resultCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(9, resultCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, resultCal.get(Calendar.MINUTE))
    }

    @Test
    fun computeNextMondayNineAmMillis_onSundayOrMidweek_schedulesUpcomingMonday() {
        // 2026-11-29 is Sunday -> 2026-11-30 09:00
        val sunday = calAt(2026, Calendar.NOVEMBER, 29, 14, 30)
        val nextFromSunday = WeeklyStockReminderManager.computeNextMondayNineAmMillis(sunday, utc)
        val sunRes = Calendar.getInstance(utc).apply { timeInMillis = nextFromSunday }
        assertEquals(Calendar.MONDAY, sunRes.get(Calendar.DAY_OF_WEEK))
        assertEquals(30, sunRes.get(Calendar.DAY_OF_MONTH))
        assertEquals(9, sunRes.get(Calendar.HOUR_OF_DAY))

        // 2026-12-03 is Thursday -> 2026-12-07 09:00
        val thursday = calAt(2026, Calendar.DECEMBER, 3, 11, 15)
        val nextFromThursday = WeeklyStockReminderManager.computeNextMondayNineAmMillis(thursday, utc)
        val thuRes = Calendar.getInstance(utc).apply { timeInMillis = nextFromThursday }
        assertEquals(Calendar.MONDAY, thuRes.get(Calendar.DAY_OF_WEEK))
        assertEquals(7, thuRes.get(Calendar.DAY_OF_MONTH))
        assertEquals(9, thuRes.get(Calendar.HOUR_OF_DAY))
        assertTrue(nextFromThursday > thursday)
    }
}
