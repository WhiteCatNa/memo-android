package com.example.memoapp

import com.example.memoapp.reminder.ReminderScheduler
import org.junit.Assert.assertEquals
import org.junit.Test

class ReminderSchedulerTest {
    @Test
    fun workNameUsesNoteId() {
        assertEquals("note_reminder_42", ReminderScheduler.workName(42))
    }
}
