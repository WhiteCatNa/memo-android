package com.example.memoapp

import com.example.memoapp.data.NoteCopy
import com.example.memoapp.ui.ReminderPresets
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class NoteFeaturesTest {
    @Test
    fun copiedTitleAddsSuffixAndKeepsBlank() {
        assertEquals("周末计划 副本", NoteCopy.copiedTitle("  周末计划  "))
        assertEquals("", NoteCopy.copiedTitle("   "))
    }

    @Test
    fun oneHourLaterAddsSixtyMinutes() {
        assertEquals(3_600_000L, ReminderPresets.oneHourLater(0L))
    }

    @Test
    fun eveningUsesTodayBeforeTheHourAndTomorrowAfter() {
        val morning = calendarAt(hour = 9)
        val tonight = Calendar.getInstance().apply { timeInMillis = ReminderPresets.nextEvening(morning) }
        assertEquals(morning.get(Calendar.DAY_OF_YEAR), tonight.get(Calendar.DAY_OF_YEAR))
        assertEquals(20, tonight.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, tonight.get(Calendar.MINUTE))
        assertEquals("今晚 20:00", ReminderPresets.eveningLabel(morning))

        val late = calendarAt(hour = 21)
        val tomorrowEvening = Calendar.getInstance().apply { timeInMillis = ReminderPresets.nextEvening(late) }
        val expectedEvening = (late.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }
        assertEquals(expectedEvening.get(Calendar.YEAR), tomorrowEvening.get(Calendar.YEAR))
        assertEquals(expectedEvening.get(Calendar.DAY_OF_YEAR), tomorrowEvening.get(Calendar.DAY_OF_YEAR))
        assertEquals("明天 20:00", ReminderPresets.eveningLabel(late))
    }

    @Test
    fun tomorrowMorningIsNineOnTheNextDay() {
        val afternoon = calendarAt(hour = 15)
        val morning = Calendar.getInstance().apply { timeInMillis = ReminderPresets.tomorrowMorning(afternoon) }
        val expected = (afternoon.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }
        assertEquals(expected.get(Calendar.YEAR), morning.get(Calendar.YEAR))
        assertEquals(expected.get(Calendar.DAY_OF_YEAR), morning.get(Calendar.DAY_OF_YEAR))
        assertEquals(9, morning.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, morning.get(Calendar.MINUTE))
    }

    private fun calendarAt(hour: Int): Calendar =
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 30)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
}
