package com.example.memoapp.reminder

import com.example.memoapp.data.NoteEntity

interface ReminderScheduler {
    fun schedule(note: NoteEntity)
    fun cancel(noteId: Long)

    companion object {
        fun workName(noteId: Long): String = "note_reminder_$noteId"
    }
}
