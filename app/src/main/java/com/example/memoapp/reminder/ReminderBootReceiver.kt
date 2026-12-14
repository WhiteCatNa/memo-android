package com.example.memoapp.reminder

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.memoapp.data.AppDatabase
import com.example.memoapp.data.NoteEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

internal data class BootRecoveryReport(
    val rescheduledIds: List<Long>,
    val firedIds: List<Long>,
    val skippedIds: List<Long>,
    val failedIds: List<Long>,
)

/**
 * 系统重启、时间/时区变更、应用升级或精确闹钟权限变化后自动重排所有未触发备忘录提醒；
 * 关机期间已过期或临近到点的提醒立即补发，重复提醒自动推进至下一未来触发时刻，避免永久失活。
 */
class ReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val isExactAlarmPermissionChanged = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        if (
            action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_TIME_CHANGED &&
            action != Intent.ACTION_TIMEZONE_CHANGED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            !isExactAlarmPermissionChanged
        ) {
            return
        }

        val appContext = context.applicationContext
        val pendingResult: PendingResult? = goAsync()
        var launched = false
        try {
            bootScope.launch {
                runWithBroadcastTimeout(
                    timeoutMs = BOOT_RECOVERY_TIMEOUT_MS,
                    onFinish = { pendingResult?.finish() },
                ) {
                    val scheduler = AndroidReminderScheduler(appContext)
                    val notes = AppDatabase.getInstance(appContext).noteDao().getPendingReminderNotes()
                    recoverPendingReminders(
                        notes = notes,
                        scheduleNote = { note -> scheduler.schedule(note) },
                        fireNote = { noteId -> ReminderNotificationHelper.fireReminderIfDue(appContext, noteId) },
                    )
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
        internal const val BOOT_RECOVERY_TIMEOUT_MS = 8_000L
        internal const val BOOT_SCHEDULE_MARGIN_MS = 2_000L

        private val bootScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /**
         * 逐条采样最新时间戳、隔离单条异常并在临近边界时回落立即触发，避免因陈旧时间戳或
         * schedule 内部 `delay <= 0` 取消逻辑导致到点提醒被静默丢弃。
         */
        internal suspend fun recoverPendingReminders(
            notes: List<NoteEntity>,
            scheduleNote: (NoteEntity) -> Unit,
            fireNote: suspend (Long) -> Unit,
            nowProvider: () -> Long = { System.currentTimeMillis() },
            scheduleMarginMs: Long = BOOT_SCHEDULE_MARGIN_MS,
        ): BootRecoveryReport {
            val rescheduledIds = mutableListOf<Long>()
            val firedIds = mutableListOf<Long>()
            val skippedIds = mutableListOf<Long>()
            val failedIds = mutableListOf<Long>()

            for (note in notes) {
                currentCoroutineContext().ensureActive()
                try {
                    val now = nowProvider()
                    when (ReminderTriggerEvaluator.evaluateBootAction(note, now)) {
                        ReminderTriggerDecision.Reschedule -> {
                            val reminderAt = note.reminderAt
                            if (reminderAt == null) {
                                skippedIds += note.id
                            } else if (reminderAt - now <= scheduleMarginMs) {
                                fireNote(note.id)
                                firedIds += note.id
                            } else {
                                scheduleNote(note)
                                if (reminderAt <= nowProvider()) {
                                    fireNote(note.id)
                                    firedIds += note.id
                                } else {
                                    rescheduledIds += note.id
                                }
                            }
                        }
                        ReminderTriggerDecision.Fire -> {
                            fireNote(note.id)
                            firedIds += note.id
                        }
                        ReminderTriggerDecision.Skip -> {
                            skippedIds += note.id
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Exception) {
                    failedIds += note.id
                }
            }

            return BootRecoveryReport(
                rescheduledIds = rescheduledIds,
                firedIds = firedIds,
                skippedIds = skippedIds,
                failedIds = failedIds,
            )
        }

        internal suspend fun runWithBroadcastTimeout(
            timeoutMs: Long = BOOT_RECOVERY_TIMEOUT_MS,
            onFinish: () -> Unit,
            block: suspend () -> Unit,
        ) {
            try {
                withTimeout(timeoutMs) {
                    block()
                }
            } catch (_: TimeoutCancellationException) {
                // 超出广播安全窗口时及时结束，避免触发 Broadcast ANR
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // 启动广播兜底，避免后台恢复异常导致进程崩溃
            } finally {
                withContext(NonCancellable) {
                    onFinish()
                }
            }
        }
    }
}
