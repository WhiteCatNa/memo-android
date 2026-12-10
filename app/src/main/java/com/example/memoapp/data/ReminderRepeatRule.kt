package com.example.memoapp.data

import java.util.Calendar

/**
 * 备忘录提醒重复规则：支持单次、每天、工作日（周一至周五）与每周重复。
 */
enum class ReminderRepeatRule(val label: String) {
    NONE("不重复"),
    DAILY("每天"),
    WEEKDAYS("工作日"),
    WEEKLY("每周"),
    ;

    /**
     * 基于原设定时间 [baseMillis] 计算严格晚于 [nowMillis] 的下一次触发时间；
     * 若为 [NONE] 则返回 null。
     */
    fun nextOccurrenceMillis(baseMillis: Long, nowMillis: Long): Long? {
        if (this == NONE) return null
        val cal = Calendar.getInstance().apply {
            timeInMillis = baseMillis
        }
        val stepDays = if (this == WEEKLY) 7 else 1
        var guard = 0
        do {
            cal.add(Calendar.DAY_OF_YEAR, stepDays)
            if (this == WEEKDAYS) {
                while (
                    cal.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY ||
                    cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY
                ) {
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                }
            }
            guard++
        } while (cal.timeInMillis <= nowMillis && guard < 4000)
        return cal.timeInMillis
    }

    companion object {
        fun fromName(raw: String?): ReminderRepeatRule =
            entries.firstOrNull { it.name == raw } ?: NONE
    }
}
