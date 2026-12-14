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
import com.example.memoapp.MainActivity
import com.example.memoapp.R
import com.example.memoapp.data.AppDatabase
import com.example.memoapp.data.ReminderRepeatRule
import com.example.memoapp.widget.MemoWidgetRefresher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 统一提醒触发、通知投递与重复提醒自动顺延工具（供 AlarmReceiver 与 WorkManager 共用）。
 */
object ReminderNotificationHelper {
    private const val CHANNEL_ID = "memo_reminders_v2"
    private const val SNOOZE_REQ_OFFSET = 100_000
    private const val DONE_REQ_OFFSET = 200_000
    private val fireMutex = Mutex()

    suspend fun fireReminderIfDue(context: Context, noteId: Long) {
        val appContext = context.applicationContext
        fireMutex.withLock {
            val dao = AppDatabase.getInstance(appContext).noteDao()
            val note = dao.getNote(noteId)
            val now = System.currentTimeMillis()
            when (ReminderTriggerEvaluator.evaluate(note, now)) {
                ReminderTriggerDecision.Skip -> Unit
                ReminderTriggerDecision.Reschedule -> {
                    if (note != null) {
                        AndroidReminderScheduler(appContext).schedule(note)
                    }
                }
                ReminderTriggerDecision.Fire -> {
                    val target = requireNotNull(note)
                    val repeatRule = target.repeatRule
                    val scheduler = AndroidReminderScheduler(appContext)
                    if (repeatRule != ReminderRepeatRule.NONE && target.reminderAt != null) {
                        val nextAt = repeatRule.nextOccurrenceMillis(target.reminderAt, now)
                        if (nextAt != null) {
                            dao.updateReminderWithRepeat(
                                noteId = target.id,
                                reminderAt = nextAt,
                                reminderDone = false,
                                reminderRepeat = repeatRule.name,
                                updatedAt = now,
                            )
                            scheduler.schedule(
                                target.copy(reminderAt = nextAt, reminderDone = false),
                            )
                        } else {
                            dao.updateReminderDone(target.id, true)
                            scheduler.cancel(target.id)
                        }
                    } else {
                        dao.updateReminderDone(target.id, true)
                        scheduler.cancel(target.id)
                    }
                    showNotification(
                        context = appContext,
                        noteId = target.id,
                        title = target.title.ifBlank { "无标题备忘录" },
                        body = target.body,
                        repeatRule = repeatRule,
                    )
                    MemoWidgetRefresher.refreshAll(appContext)
                }
            }
        }
    }

    fun showNotification(
        context: Context,
        noteId: Long,
        title: String,
        body: String,
        repeatRule: ReminderRepeatRule,
    ) {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val manager = NotificationManagerCompat.from(context)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "备忘录准点提醒",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "用于备忘录设定时刻的准点通知与快捷处理"
        }
        manager.createNotificationChannel(channel)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_NOTE_ID, noteId)
        }
        val contentPending = PendingIntent.getActivity(
            context,
            noteId.toInt(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val snoozeIntent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            action = ReminderAlarmReceiver.ACTION_SNOOZE_15M
            putExtra(NoteReminderWorker.KEY_NOTE_ID, noteId)
        }
        val snoozePending = PendingIntent.getBroadcast(
            context,
            SNOOZE_REQ_OFFSET + noteId.toInt(),
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val doneIntent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            action = ReminderAlarmReceiver.ACTION_MARK_DONE
            putExtra(NoteReminderWorker.KEY_NOTE_ID, noteId)
        }
        val donePending = PendingIntent.getBroadcast(
            context,
            DONE_REQ_OFFSET + noteId.toInt(),
            doneIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val displayTitle = if (repeatRule != ReminderRepeatRule.NONE) {
            "$title（${repeatRule.label}）"
        } else {
            title
        }
        val displayBody = body.ifBlank { "该看看这条备忘录了" }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(displayTitle)
            .setContentText(displayBody)
            .setStyle(NotificationCompat.BigTextStyle().bigText(displayBody))
            .setContentIntent(contentPending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(0, "延后 15 分钟", snoozePending)
            .addAction(0, "标记已完成", donePending)
            .build()

        runCatching {
            manager.notify(noteId.toInt(), notification)
        }
    }

    fun cancelNotification(context: Context, noteId: Long) {
        NotificationManagerCompat.from(context).cancel(noteId.toInt())
    }
}
