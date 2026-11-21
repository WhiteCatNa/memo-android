package com.example.memoapp

import android.app.Application
import com.example.memoapp.data.AndroidMemoPreferences
import com.example.memoapp.data.AndroidNoteImageStorage
import com.example.memoapp.data.AppDatabase
import com.example.memoapp.data.MemoPreferences
import com.example.memoapp.data.MemoRepository
import com.example.memoapp.data.NoteImageStorage
import com.example.memoapp.reminder.AndroidReminderScheduler

class MemoApplication : Application() {
    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    val reminderScheduler: AndroidReminderScheduler by lazy { AndroidReminderScheduler(this) }
    val imageStorage: NoteImageStorage by lazy { AndroidNoteImageStorage(this) }
    val preferences: MemoPreferences by lazy { AndroidMemoPreferences(this) }
    val repository: MemoRepository by lazy {
        MemoRepository(database.noteDao(), reminderScheduler, imageStorage)
    }
}
