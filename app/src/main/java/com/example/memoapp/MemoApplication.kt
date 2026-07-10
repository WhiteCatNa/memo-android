package com.example.memoapp

import android.app.Application
import com.example.memoapp.data.AppDatabase
import com.example.memoapp.data.MemoRepository
import com.example.memoapp.reminder.AndroidReminderScheduler

class MemoApplication : Application() {
    val database: AppDatabase by lazy { AppDatabase.create(this) }
    val reminderScheduler: AndroidReminderScheduler by lazy { AndroidReminderScheduler(this) }
    val repository: MemoRepository by lazy {
        MemoRepository(database.noteDao(), reminderScheduler)
    }
}
