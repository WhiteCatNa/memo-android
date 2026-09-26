package com.example.memoapp.reminder

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.memoapp.MainActivity
import com.example.memoapp.MemoApplication
import com.example.memoapp.R

class NoteReminderWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val noteId = inputData.getLong(KEY_NOTE_ID, -1L)
        if (noteId <= 0L) return Result.success()

        val dao = (applicationContext as MemoApplication).database.noteDao()
        val note = dao.getNote(noteId) ?: return Result.success()
        val reminderAt = note.reminderAt ?: return Result.success()
        if (note.reminderDone || reminderAt > System.currentTimeMillis()) return Result.success()

        if (showNotification(note.id, note.title.ifBlank { "无标题备忘录" }, note.body)) {
            dao.updateReminderDone(note.id, true)
        }
        return Result.success()
    }

    private fun showNotification(noteId: Long, title: String, body: String): Boolean {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }

        val manager = NotificationManagerCompat.from(applicationContext)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "备忘录提醒",
                NotificationManager.IMPORTANCE_DEFAULT,
            )
            manager.createNotificationChannel(channel)
        }

        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_NOTE_ID, noteId)
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            noteId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_memo)
            .setContentTitle(title)
            .setContentText(body.ifBlank { "该看看这条备忘录了" })
            .setStyle(NotificationCompat.BigTextStyle().bigText(body.ifBlank { "该看看这条备忘录了" }))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        return runCatching {
            manager.notify(noteId.toInt(), notification)
            true
        }.getOrDefault(false)
    }

    companion object {
        const val KEY_NOTE_ID = "note_id"
        private const val CHANNEL_ID = "memo_reminders"
    }
}
