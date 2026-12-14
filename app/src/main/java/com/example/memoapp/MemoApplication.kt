package com.example.memoapp

import android.app.Application
import androidx.room.withTransaction
import com.example.memoapp.ai.AiMemoService
import com.example.memoapp.ai.HttpAiMemoService
import com.example.memoapp.data.AndroidMemoPreferences
import com.example.memoapp.data.AndroidNoteImageStorage
import com.example.memoapp.data.AppDatabase
import com.example.memoapp.data.MemoPreferences
import com.example.memoapp.data.MemoRepository
import com.example.memoapp.data.NoteImageStorage
import com.example.memoapp.reminder.AndroidReminderScheduler
import com.example.memoapp.widget.MemoWidgetRefresher

class MemoApplication : Application() {
    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    val reminderScheduler: AndroidReminderScheduler by lazy { AndroidReminderScheduler(this) }
    val imageStorage: NoteImageStorage by lazy { AndroidNoteImageStorage(this) }
    val preferences: MemoPreferences by lazy { AndroidMemoPreferences(this) }
    val aiMemoService: AiMemoService by lazy { HttpAiMemoService() }
    val repository: MemoRepository by lazy {
        MemoRepository(
            dao = database.noteDao(),
            reminderScheduler = reminderScheduler,
            imageStorage = imageStorage,
            onDataChanged = { MemoWidgetRefresher.refreshAll(this) },
            transactionRunner = { block -> database.withTransaction { block() } },
        )
    }
}
