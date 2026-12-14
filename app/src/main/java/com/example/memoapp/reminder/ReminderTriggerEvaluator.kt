package com.example.memoapp.reminder

import com.example.memoapp.data.NoteEntity

sealed interface ReminderTriggerDecision {
    data object Fire : ReminderTriggerDecision
    data object Reschedule : ReminderTriggerDecision
    data object Skip : ReminderTriggerDecision
}

/**
 * 评估后台提醒 Worker 唤醒时的状态：
 * - 笔记不存在、已取消提醒、已触发、已归档或位于回收站 -> Skip
 * - 系统提前唤醒超过容差窗口（30 秒） -> Reschedule 重新入队，避免静默丢提醒
 * - 到点或已过期 -> Fire 立即弹出提醒通知
 */
object ReminderTriggerEvaluator {
    const val EARLY_TRIGGER_TOLERANCE_MS = 30_000L

    fun evaluate(note: NoteEntity?, nowMillis: Long): ReminderTriggerDecision {
        if (note == null) return ReminderTriggerDecision.Skip
        val reminderAt = note.reminderAt ?: return ReminderTriggerDecision.Skip
        if (note.reminderDone || note.isArchived || note.isTrashed) {
            return ReminderTriggerDecision.Skip
        }
        return if (reminderAt - nowMillis > EARLY_TRIGGER_TOLERANCE_MS) {
            ReminderTriggerDecision.Reschedule
        } else {
            ReminderTriggerDecision.Fire
        }
    }

    /**
     * 评估设备重启、时间/时区变更、应用升级或精确闹钟权限变化时的恢复策略：
     * - 未来提醒 -> Reschedule 重新注册闹钟与 WorkManager；
     * - 关机/离线期间已过期的未完成提醒 -> Fire 立即补发通知，并在重复规则下推进到下一未来周期。
     */
    fun evaluateBootAction(note: NoteEntity?, nowMillis: Long): ReminderTriggerDecision {
        if (note == null) return ReminderTriggerDecision.Skip
        val reminderAt = note.reminderAt ?: return ReminderTriggerDecision.Skip
        if (note.reminderDone || note.isArchived || note.isTrashed) {
            return ReminderTriggerDecision.Skip
        }
        return if (reminderAt > nowMillis) {
            ReminderTriggerDecision.Reschedule
        } else {
            ReminderTriggerDecision.Fire
        }
    }
}
