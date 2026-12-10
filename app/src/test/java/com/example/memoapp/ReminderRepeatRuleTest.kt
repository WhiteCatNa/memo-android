package com.example.memoapp

import com.example.memoapp.data.ReminderRepeatRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ReminderRepeatRuleTest {

    @Test
    fun noneRuleReturnsNull() {
        assertNull(ReminderRepeatRule.NONE.nextOccurrenceMillis(1_000_000L, 1_000_000L))
    }

    @Test
    fun dailyAndWeeklyAdvancePreservingClockTime() {
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 11, 9, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val base = cal.timeInMillis
        val nextDay = ReminderRepeatRule.DAILY.nextOccurrenceMillis(base, base + 1000L)
        assertNotNull(nextDay)
        val c1 = Calendar.getInstance().apply { timeInMillis = nextDay!! }
        assertEquals(Calendar.DECEMBER, c1.get(Calendar.MONTH))
        assertEquals(12, c1.get(Calendar.DAY_OF_MONTH))
        assertEquals(9, c1.get(Calendar.HOUR_OF_DAY))
        assertEquals(30, c1.get(Calendar.MINUTE))

        val nextWeek = ReminderRepeatRule.WEEKLY.nextOccurrenceMillis(base, base + 1000L)!!
        val c2 = Calendar.getInstance().apply { timeInMillis = nextWeek }
        assertEquals(18, c2.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun weekdaysSkipsSaturdayAndSunday() {
        // 2026-12-11 is Friday -> next weekday is Monday 2026-12-14
        val friday = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 11, 8, 45, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val next = ReminderRepeatRule.WEEKDAYS.nextOccurrenceMillis(friday, friday + 1000L)!!
        val c = Calendar.getInstance().apply { timeInMillis = next }
        assertEquals(Calendar.MONDAY, c.get(Calendar.DAY_OF_WEEK))
        assertEquals(14, c.get(Calendar.DAY_OF_MONTH))
        assertTrue(next > friday)
    }
}
