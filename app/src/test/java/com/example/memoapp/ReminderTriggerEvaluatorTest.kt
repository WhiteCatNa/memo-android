package com.example.memoapp

import com.example.memoapp.data.NoteEntity
import com.example.memoapp.reminder.ReminderTimeValidator
import com.example.memoapp.reminder.ReminderTriggerDecision
import com.example.memoapp.reminder.ReminderTriggerEvaluator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class ReminderTriggerEvaluatorTest {
    @Test
    fun evaluatesSkipRescheduleAndFireDecisionsAccurately() {
        val now = 1_760_000_000_000L

        assertEquals(ReminderTriggerDecision.Skip, ReminderTriggerEvaluator.evaluate(null, now))
        assertEquals(
            ReminderTriggerDecision.Skip,
            ReminderTriggerEvaluator.evaluate(NoteEntity(id = 1L, reminderAt = null), now),
        )
        assertEquals(
            ReminderTriggerDecision.Skip,
            ReminderTriggerEvaluator.evaluate(NoteEntity(id = 1L, reminderAt = now, reminderDone = true), now),
        )
        assertEquals(
            ReminderTriggerDecision.Skip,
            ReminderTriggerEvaluator.evaluate(NoteEntity(id = 1L, reminderAt = now, isArchived = true), now),
        )
        assertEquals(
            ReminderTriggerDecision.Skip,
            ReminderTriggerEvaluator.evaluate(NoteEntity(id = 1L, reminderAt = now, deletedAt = now - 10L), now),
        )

        // 提前超过 30 秒唤醒应重新调度，而不是静默丢失
        assertEquals(
            ReminderTriggerDecision.Reschedule,
            ReminderTriggerEvaluator.evaluate(
                NoteEntity(id = 1L, reminderAt = now + ReminderTriggerEvaluator.EARLY_TRIGGER_TOLERANCE_MS + 1_000L),
                now,
            ),
        )

        // 在容差窗口内或已到点均立即触发
        assertEquals(
            ReminderTriggerDecision.Fire,
            ReminderTriggerEvaluator.evaluate(
                NoteEntity(id = 1L, reminderAt = now + 5_000L),
                now,
            ),
        )
        assertEquals(
            ReminderTriggerDecision.Fire,
            ReminderTriggerEvaluator.evaluate(
                NoteEntity(id = 1L, reminderAt = now - 5_000L),
                now,
            ),
        )
    }

    @Test
    fun todayOrTomorrowAndNextWeekdayPresetsAlwaysResolveInFuture() {
        val tz = TimeZone.getTimeZone("Asia/Shanghai")
        val cal = Calendar.getInstance(tz).apply {
            clear()
            set(2026, Calendar.NOVEMBER, 29, 18, 0, 0) // 周日 18:00
        }
        val now = cal.timeInMillis

        // 今晚 20:00 还未到，应落在当天 20:00
        val tonight = ReminderTimeValidator.todayOrTomorrowAt(hour = 20, minute = 0, nowMillis = now, timeZone = tz)
        val tonightCal = Calendar.getInstance(tz).apply { timeInMillis = tonight }
        assertEquals(29, tonightCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(20, tonightCal.get(Calendar.HOUR_OF_DAY))

        // 早上 09:00 已过，应自动顺延到次日 09:00
        val nextMorning = ReminderTimeValidator.todayOrTomorrowAt(hour = 9, minute = 0, nowMillis = now, timeZone = tz)
        val nextMorningCal = Calendar.getInstance(tz).apply { timeInMillis = nextMorning }
        assertEquals(30, nextMorningCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(9, nextMorningCal.get(Calendar.HOUR_OF_DAY))

        // 下周一 09:00 应为 2026-11-30 周一 09:00
        val nextMonday = ReminderTimeValidator.nextWeekdayAt(Calendar.MONDAY, hour = 9, minute = 0, nowMillis = now, timeZone = tz)
        val mondayCal = Calendar.getInstance(tz).apply { timeInMillis = nextMonday }
        assertTrue(nextMonday > now)
        assertEquals(Calendar.MONDAY, mondayCal.get(Calendar.DAY_OF_WEEK))
        assertEquals(30, mondayCal.get(Calendar.DAY_OF_MONTH))
    }
}
