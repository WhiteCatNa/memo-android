package com.example.memoapp.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.memoapp.data.AppDatabase
import com.example.memoapp.data.ReminderRepeatRule
import com.example.memoapp.widget.MemoWidgetRefresher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 接收 AlarmManager 准点提醒广播及通知栏快捷动作（「延后 15 分钟」/「标记已完成」）。
 */
class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val noteId = intent.getLongExtra(NoteReminderWorker.KEY_NOTE_ID, -1L)
        if (noteId <= 0L) return

        val appContext = context.applicationContext
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    ACTION_FIRE_REMINDER -> ReminderNotificationHelper.fireReminderIfDue(appContext, noteId)
                    ACTION_SNOOZE_15M -> {
                        ReminderNotificationHelper.cancelNotification(appContext, noteId)
                        val dao = AppDatabase.getInstance(appContext).noteDao()
                        val existing = dao.getNote(noteId)
                        if (existing != null && !existing.isTrashed && !existing.isArchived) {
                            val now = System.currentTimeMillis()
                            val nextAt = now + 15 * 60_000L
                            dao.updateReminderWithRepeat(
                                noteId = noteId,
                                reminderAt = nextAt,
                                reminderDone = false,
                                reminderRepeat = existing.reminderRepeat,
                                updatedAt = now,
                            )
                            AndroidReminderScheduler(appContext).schedule(
                                existing.copy(reminderAt = nextAt, reminderDone = false),
                            )
                            MemoWidgetRefresher.refreshAll(appContext)
                        }
                    }
                    ACTION_MARK_DONE -> {
                        ReminderNotificationHelper.cancelNotification(appContext, noteId)
                        val dao = AppDatabase.getInstance(appContext).noteDao()
                        val existing = dao.getNote(noteId)
                        if (existing != null && existing.repeatRule == ReminderRepeatRule.NONE) {
                            dao.updateReminderDone(noteId, true)
                        }
                        MemoWidgetRefresher.refreshAll(appContext)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_FIRE_REMINDER = "com.example.memoapp.reminder.ACTION_FIRE_REMINDER"
        const val ACTION_SNOOZE_15M = "com.example.memoapp.reminder.ACTION_SNOOZE_15M"
        const val ACTION_MARK_DONE = "com.example.memoapp.reminder.ACTION_MARK_DONE"
    }
}
