package com.example.memoapp.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.memoapp.data.AppDatabase
import com.example.memoapp.data.NoteDao
import com.example.memoapp.data.ReminderRepeatRule
import com.example.memoapp.widget.MemoWidgetRefresher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

internal sealed interface ReminderSnoozeOutcome {
    data object Skipped : ReminderSnoozeOutcome
    data class TransientRepeatingSnooze(
        val snoozeAtMillis: Long,
        val preservedReminderAtMillis: Long,
    ) : ReminderSnoozeOutcome
    data class RescheduledOneShot(
        val snoozeAtMillis: Long,
    ) : ReminderSnoozeOutcome
}

/**
 * 接收 AlarmManager 准点提醒广播、重复提醒临时延后广播及通知栏快捷动作（「延后 15 分钟」/「标记已完成」）。
 */
class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (
            action != ACTION_FIRE_REMINDER &&
            action != ACTION_FIRE_SNOOZE &&
            action != ACTION_SNOOZE_15M &&
            action != ACTION_MARK_DONE
        ) {
            return
        }

        val noteId = runCatching {
            intent.getLongExtra(NoteReminderWorker.KEY_NOTE_ID, -1L)
        }.getOrDefault(-1L)
        if (noteId <= 0L) return

        val expectedReminderAt = if (action == ACTION_FIRE_SNOOZE) {
            runCatching {
                intent.getLongExtra(EXTRA_EXPECTED_REMINDER_AT, -1L)
            }.getOrDefault(-1L)
        } else {
            -1L
        }

        val appContext = context.applicationContext
        val pendingResult: PendingResult? = goAsync()
        var launched = false
        try {
            receiverScope.launch {
                try {
                    withTimeout(BROADCAST_TIMEOUT_MS) {
                        actionMutex.withLock {
                            when (action) {
                                ACTION_FIRE_REMINDER -> {
                                    ReminderNotificationHelper.fireReminderIfDue(appContext, noteId)
                                }
                                ACTION_FIRE_SNOOZE -> {
                                    val dao = AppDatabase.getInstance(appContext).noteDao()
                                    handleFireSnooze(
                                        dao = dao,
                                        noteId = noteId,
                                        expectedReminderAt = expectedReminderAt,
                                        showNotification = { id, title, body, repeatRule ->
                                            ReminderNotificationHelper.showNotification(
                                                context = appContext,
                                                noteId = id,
                                                title = title,
                                                body = body,
                                                repeatRule = repeatRule,
                                            )
                                        },
                                    )
                                }
                                ACTION_SNOOZE_15M -> {
                                    val dao = AppDatabase.getInstance(appContext).noteDao()
                                    val scheduler = AndroidReminderScheduler(appContext)
                                    handleSnooze15m(
                                        dao = dao,
                                        scheduler = scheduler,
                                        noteId = noteId,
                                        cancelNotification = { id ->
                                            ReminderNotificationHelper.cancelNotification(appContext, id)
                                        },
                                        scheduleSnoozeAlarm = { id, snoozeAt, expectedAt ->
                                            scheduleSnoozeAlarm(appContext, id, snoozeAt, expectedAt)
                                        },
                                        cancelSnoozeAlarm = { id ->
                                            cancelSnoozeAlarm(appContext, id)
                                        },
                                        refreshWidgets = {
                                            MemoWidgetRefresher.refreshAll(appContext)
                                        },
                                    )
                                }
                                ACTION_MARK_DONE -> {
                                    val dao = AppDatabase.getInstance(appContext).noteDao()
                                    val scheduler = AndroidReminderScheduler(appContext)
                                    handleMarkDone(
                                        dao = dao,
                                        scheduler = scheduler,
                                        noteId = noteId,
                                        cancelNotification = { id ->
                                            ReminderNotificationHelper.cancelNotification(appContext, id)
                                        },
                                        cancelSnoozeAlarm = { id ->
                                            cancelSnoozeAlarm(appContext, id)
                                        },
                                        refreshWidgets = {
                                            MemoWidgetRefresher.refreshAll(appContext)
                                        },
                                    )
                                }
                            }
                        }
                    }
                } catch (_: TimeoutCancellationException) {
                    // 超出广播安全窗口时及时结束，避免触发 Broadcast ANR
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Exception) {
                    // 广播接收器后台异常兜底，避免未捕获异常触发应用进程崩溃
                } finally {
                    withContext(NonCancellable) {
                        pendingResult?.finish()
                    }
                }
            }
            launched = true
        } finally {
            if (!launched) {
                pendingResult?.finish()
            }
        }
    }

    companion object {
        const val ACTION_FIRE_REMINDER = "com.example.memoapp.reminder.ACTION_FIRE_REMINDER"
        const val ACTION_FIRE_SNOOZE = "com.example.memoapp.reminder.ACTION_FIRE_SNOOZE"
        const val ACTION_SNOOZE_15M = "com.example.memoapp.reminder.ACTION_SNOOZE_15M"
        const val ACTION_MARK_DONE = "com.example.memoapp.reminder.ACTION_MARK_DONE"
        const val EXTRA_EXPECTED_REMINDER_AT = "extra_expected_reminder_at"

        internal const val SNOOZE_DURATION_MS = 15 * 60_000L
        private const val BROADCAST_TIMEOUT_MS = 8_000L
        private const val SNOOZE_ALARM_REQ_OFFSET = 300_000

        private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val actionMutex = Mutex()

        /**
         * 处理通知栏「延后 15 分钟」动作：
         * - 已清空/已删除/已归档提醒直接忽略，防止点击陈旧通知复活已清除提醒；
         * - 重复提醒（DAILY/WEEKDAYS/WEEKLY）不覆写数据库中的基础循环时间与周期规则，
         *   也不替换既定下周期闹钟，仅注册独立的一次性延后闹钟（ACTION_FIRE_SNOOZE）；
         * - 单次提醒（NONE）正常更新 reminderAt 并重排常规提醒。
         */
        internal suspend fun handleSnooze15m(
            dao: NoteDao,
            scheduler: ReminderScheduler,
            noteId: Long,
            nowProvider: () -> Long = { System.currentTimeMillis() },
            cancelNotification: (Long) -> Unit,
            scheduleSnoozeAlarm: (noteId: Long, triggerAtMillis: Long, expectedReminderAt: Long) -> Unit,
            cancelSnoozeAlarm: (Long) -> Unit,
            refreshWidgets: () -> Unit,
        ): ReminderSnoozeOutcome {
            cancelNotification(noteId)
            val existing = dao.getNote(noteId)
            val baseReminderAt = existing?.reminderAt
            if (existing == null || existing.isTrashed || existing.isArchived || baseReminderAt == null) {
                cancelSnoozeAlarm(noteId)
                return ReminderSnoozeOutcome.Skipped
            }

            val now = nowProvider()
            val snoozeAt = now + SNOOZE_DURATION_MS
            if (existing.repeatRule != ReminderRepeatRule.NONE) {
                if (existing.reminderDone) {
                    cancelSnoozeAlarm(noteId)
                    return ReminderSnoozeOutcome.Skipped
                }
                scheduleSnoozeAlarm(noteId, snoozeAt, baseReminderAt)
                return ReminderSnoozeOutcome.TransientRepeatingSnooze(
                    snoozeAtMillis = snoozeAt,
                    preservedReminderAtMillis = baseReminderAt,
                )
            }

            cancelSnoozeAlarm(noteId)
            dao.updateReminderWithRepeat(
                noteId = noteId,
                reminderAt = snoozeAt,
                reminderDone = false,
                reminderRepeat = existing.reminderRepeat,
                updatedAt = now,
            )
            scheduler.schedule(
                existing.copy(reminderAt = snoozeAt, reminderDone = false),
            )
            refreshWidgets()
            return ReminderSnoozeOutcome.RescheduledOneShot(snoozeAtMillis = snoozeAt)
        }

        /**
         * 处理重复提醒的一次性延后闹钟（ACTION_FIRE_SNOOZE）：
         * 仅在提醒仍有效且未被修改/清除/推进至下一周期时弹出提醒通知，不修改数据库中的循环基准时间。
         */
        internal suspend fun handleFireSnooze(
            dao: NoteDao,
            noteId: Long,
            expectedReminderAt: Long,
            showNotification: (noteId: Long, title: String, body: String, repeatRule: ReminderRepeatRule) -> Unit,
        ): Boolean {
            val existing = dao.getNote(noteId) ?: return false
            val currentReminderAt = existing.reminderAt ?: return false
            if (existing.isTrashed || existing.isArchived || existing.reminderDone) {
                return false
            }
            if (existing.repeatRule == ReminderRepeatRule.NONE) {
                return false
            }
            if (expectedReminderAt > 0L && currentReminderAt != expectedReminderAt) {
                return false
            }
            showNotification(
                existing.id,
                existing.title.ifBlank { "无标题备忘录" },
                existing.body,
                existing.repeatRule,
            )
            return true
        }

        internal suspend fun handleMarkDone(
            dao: NoteDao,
            scheduler: ReminderScheduler,
            noteId: Long,
            cancelNotification: (Long) -> Unit,
            cancelSnoozeAlarm: (Long) -> Unit,
            refreshWidgets: () -> Unit,
        ) {
            cancelNotification(noteId)
            cancelSnoozeAlarm(noteId)
            val existing = dao.getNote(noteId)
            if (existing != null && existing.repeatRule == ReminderRepeatRule.NONE) {
                dao.updateReminderDone(noteId, true)
                scheduler.cancel(noteId)
            }
            refreshWidgets()
        }

        private fun scheduleSnoozeAlarm(
            appContext: Context,
            noteId: Long,
            triggerAtMillis: Long,
            expectedReminderAt: Long,
        ) {
            val manager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val pendingIntent = buildSnoozePendingIntent(appContext, noteId, expectedReminderAt)
            val canUseExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                runCatching { manager.canScheduleExactAlarms() }.getOrDefault(false)
            if (canUseExact) {
                val exactScheduled = try {
                    manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
                    true
                } catch (_: SecurityException) {
                    false
                } catch (_: RuntimeException) {
                    false
                }
                if (exactScheduled) return
            }
            runCatching {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            }
        }

        private fun cancelSnoozeAlarm(appContext: Context, noteId: Long) {
            val manager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val existing: PendingIntent? = PendingIntent.getBroadcast(
                appContext,
                snoozeRequestCode(noteId),
                buildSnoozeIntent(appContext, noteId, expectedReminderAt = -1L),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            )
            if (existing != null) {
                runCatching { manager.cancel(existing) }
                existing.cancel()
            }
        }

        private fun buildSnoozePendingIntent(
            appContext: Context,
            noteId: Long,
            expectedReminderAt: Long,
        ): PendingIntent = PendingIntent.getBroadcast(
            appContext,
            snoozeRequestCode(noteId),
            buildSnoozeIntent(appContext, noteId, expectedReminderAt),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        private fun buildSnoozeIntent(
            appContext: Context,
            noteId: Long,
            expectedReminderAt: Long,
        ): Intent = Intent(appContext, ReminderAlarmReceiver::class.java).apply {
            action = ACTION_FIRE_SNOOZE
            putExtra(NoteReminderWorker.KEY_NOTE_ID, noteId)
            if (expectedReminderAt > 0L) {
                putExtra(EXTRA_EXPECTED_REMINDER_AT, expectedReminderAt)
            }
        }

        private fun snoozeRequestCode(noteId: Long): Int =
            SNOOZE_ALARM_REQ_OFFSET + noteId.toInt()
    }
}
