package com.example.memoapp.reminder

import android.content.Context
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.memoapp.data.NoteEntity
import java.util.concurrent.TimeUnit

class AndroidReminderScheduler(
    context: Context,
) : ReminderScheduler {
    private val workManager = WorkManager.getInstance(context.applicationContext)

    override fun schedule(note: NoteEntity) {
        val reminderAt = note.reminderAt ?: return cancel(note.id)
        val delay = reminderAt - System.currentTimeMillis()
        if (delay <= 0L) return cancel(note.id)

        val request = OneTimeWorkRequestBuilder<NoteReminderWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(
                Data.Builder()
                    .putLong(NoteReminderWorker.KEY_NOTE_ID, note.id)
                    .build()
            )
            .build()

        workManager.enqueueUniqueWork(
            ReminderScheduler.workName(note.id),
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    override fun cancel(noteId: Long) {
        workManager.cancelUniqueWork(ReminderScheduler.workName(noteId))
    }
}
