package com.example.memoapp

import com.example.memoapp.reminder.ReminderScheduler
import org.junit.Assert.assertEquals
import org.junit.Test

class ReminderSchedulerTest {
    @Test
    fun workNameUsesNoteId() {
        assertEquals("note_reminder_42", ReminderScheduler.workName(42))
    }

    @Test
    fun pastReminderIsDueImmediately() {
        assertEquals(0L, ReminderScheduler.delayMillis(reminderAt = 1_000L, now = 5_000L))
    }

    @Test
    fun futureReminderKeepsRemainingDelay() {
        assertEquals(4_000L, ReminderScheduler.delayMillis(reminderAt = 5_000L, now = 1_000L))
    }
}
