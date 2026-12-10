package com.example.memoapp.reminder

import java.util.Calendar
import java.util.TimeZone

/**
 * 提醒时间输入解析与校验结果。
 */
sealed interface ReminderValidationResult {
    data class Valid(val timeMillis: Long) : ReminderValidationResult
    data class Invalid(val message: String) : ReminderValidationResult
}

/**
 * 纯 Kotlin 提醒时间校验与快捷预设工具：
 * 1. 使用严格日历模式（isLenient = false）拒绝诸如 2 月 30 日、4 月 31 日等非法日期，
 *    防止 Calendar 自动静默进位。
 * 2. 校验目标时间必须严格晚于当前时间，避免写入无法触发的过去时间。
 */
object ReminderTimeValidator {
    fun parseAndValidate(
        yearText: String,
        monthText: String,
        dayText: String,
        hourText: String,
        minuteText: String,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): ReminderValidationResult {
        val year = yearText.trim().toIntOrNull()
            ?: return ReminderValidationResult.Invalid("请输入有效年份")
        val month = monthText.trim().toIntOrNull()
            ?: return ReminderValidationResult.Invalid("请输入有效月份")
        val day = dayText.trim().toIntOrNull()
            ?: return ReminderValidationResult.Invalid("请输入有效日期")
        val hour = hourText.trim().toIntOrNull()
            ?: return ReminderValidationResult.Invalid("请输入有效小时")
        val minute = minuteText.trim().toIntOrNull()
            ?: return ReminderValidationResult.Invalid("请输入有效分钟")

        if (year !in 2000..2100) {
            return ReminderValidationResult.Invalid("年份需在 2000 至 2100 之间")
        }
        if (month !in 1..12) {
            return ReminderValidationResult.Invalid("月份需在 1 至 12 之间")
        }
        if (hour !in 0..23) {
            return ReminderValidationResult.Invalid("小时需在 0 至 23 之间")
        }
        if (minute !in 0..59) {
            return ReminderValidationResult.Invalid("分钟需在 0 至 59 之间")
        }

        val calendar = Calendar.getInstance(timeZone).apply {
            isLenient = false
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val targetMillis = try {
            calendar.timeInMillis
        } catch (_: IllegalArgumentException) {
            return ReminderValidationResult.Invalid("${year}年${month}月没有${day}日")
        }

        if (targetMillis <= nowMillis) {
            return ReminderValidationResult.Invalid("提醒时间必须晚于当前时间")
        }

        return ReminderValidationResult.Valid(targetMillis)
    }

    fun plusMinutes(
        minutes: Int,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): Long = Calendar.getInstance(timeZone).apply {
        timeInMillis = nowMillis
        add(Calendar.MINUTE, minutes)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        if (timeInMillis <= nowMillis) {
            add(Calendar.MINUTE, 1)
        }
    }.timeInMillis

    fun tomorrowAt(
        hour: Int,
        minute: Int,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): Long = Calendar.getInstance(timeZone).apply {
        timeInMillis = nowMillis
        add(Calendar.DAY_OF_MONTH, 1)
        set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
        set(Calendar.MINUTE, minute.coerceIn(0, 59))
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun todayOrTomorrowAt(
        hour: Int,
        minute: Int,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): Long = Calendar.getInstance(timeZone).apply {
        timeInMillis = nowMillis
        set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
        set(Calendar.MINUTE, minute.coerceIn(0, 59))
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        if (timeInMillis <= nowMillis) {
            add(Calendar.DAY_OF_MONTH, 1)
        }
    }.timeInMillis

    fun nextWeekdayAt(
        dayOfWeek: Int,
        hour: Int,
        minute: Int,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): Long = Calendar.getInstance(timeZone).apply {
        timeInMillis = nowMillis
        set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
        set(Calendar.MINUTE, minute.coerceIn(0, 59))
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        while (get(Calendar.DAY_OF_WEEK) != dayOfWeek || timeInMillis <= nowMillis) {
            add(Calendar.DAY_OF_MONTH, 1)
        }
    }.timeInMillis
}
