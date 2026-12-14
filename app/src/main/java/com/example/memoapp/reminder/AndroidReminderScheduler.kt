package com.example.memoapp.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.memoapp.data.NoteEntity
import java.util.concurrent.TimeUnit

/**
 * 双保险提醒调度器：
 * 1. 优先使用 AlarmManager 精准唤醒（拥有精确闹钟权限时 `setExactAndAllowWhileIdle`，否则 `setAndAllowWhileIdle`）；
 * 2. 同时挂载 WorkManager 任务兜底，保障重启/省电模式下仍能可靠触发。
 */
class AndroidReminderScheduler(
    context: Context,
) : ReminderScheduler {
    private val appContext = context.applicationContext
    private val workManager = WorkManager.getInstance(appContext)
    private val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager

    override fun schedule(note: NoteEntity) {
        val reminderAt = note.reminderAt ?: return cancel(note.id)
        val delay = reminderAt - System.currentTimeMillis()
        if (delay <= 0L) return cancel(note.id)

        scheduleAlarm(note.id, reminderAt)

        val request = OneTimeWorkRequestBuilder<NoteReminderWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(
                Data.Builder()
                    .putLong(NoteReminderWorker.KEY_NOTE_ID, note.id)
                    .build(),
            )
            .build()

        workManager.enqueueUniqueWork(
            ReminderScheduler.workName(note.id),
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    override fun cancel(noteId: Long) {
        alarmManager?.cancel(buildAlarmPendingIntent(noteId))
        workManager.cancelUniqueWork(ReminderScheduler.workName(noteId))
    }

    private fun scheduleAlarm(noteId: Long, triggerAtMillis: Long) {
        val manager = alarmManager ?: return
        val pendingIntent = buildAlarmPendingIntent(noteId)
        val canUseExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            runCatching { manager.canScheduleExactAlarms() }.getOrDefault(false)
        if (canUseExact) {
            val exactScheduled = try {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
                true
            } catch (_: SecurityException) {
                false
            } catch (_: Throwable) {
                false
            }
            if (exactScheduled) return
        }
        runCatching {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
        }
    }

    private fun buildAlarmPendingIntent(noteId: Long): PendingIntent {
        val intent = Intent(appContext, ReminderAlarmReceiver::class.java).apply {
            action = ReminderAlarmReceiver.ACTION_FIRE_REMINDER
            putExtra(NoteReminderWorker.KEY_NOTE_ID, noteId)
        }
        return PendingIntent.getBroadcast(
            appContext,
            noteId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
