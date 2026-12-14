package com.example.memoapp.data

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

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
     * 基于原设定时间 [baseMillis] 计算严格晚于 [nowMillis] 且至少推进一个周期的下一次触发时间；
     * 采用 [ZonedDateTime] O(1) 跨日/跨周计算，安全跨越闰年、月底、跨年、夏令时与任意长离线间隔；
     * 若为 [NONE] 则返回 null。
     */
    fun nextOccurrenceMillis(
        baseMillis: Long,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Long? {
        if (this == NONE) return null
        val baseZdt = Instant.ofEpochMilli(baseMillis).atZone(zoneId)
        val nowZdt = Instant.ofEpochMilli(nowMillis).atZone(zoneId)

        val candidate = when (this) {
            NONE -> return null
            DAILY -> {
                val minNext = baseZdt.plusDays(1)
                if (minNext.toInstant().toEpochMilli() > nowMillis) {
                    minNext
                } else {
                    val daysDelta = ChronoUnit.DAYS.between(baseZdt.toLocalDate(), nowZdt.toLocalDate())
                        .coerceAtLeast(1L)
                    var next = baseZdt.plusDays(daysDelta)
                    while (next.toInstant().toEpochMilli() <= nowMillis) {
                        next = next.plusDays(1)
                    }
                    next
                }
            }
            WEEKDAYS -> {
                val minNext = skipWeekend(baseZdt.plusDays(1))
                if (minNext.toInstant().toEpochMilli() > nowMillis) {
                    minNext
                } else {
                    val daysDelta = ChronoUnit.DAYS.between(baseZdt.toLocalDate(), nowZdt.toLocalDate())
                        .coerceAtLeast(1L)
                    var next = baseZdt.plusDays(daysDelta)
                    while (next.toInstant().toEpochMilli() <= nowMillis) {
                        next = next.plusDays(1)
                    }
                    skipWeekend(next)
                }
            }
            WEEKLY -> {
                val minNext = baseZdt.plusWeeks(1)
                if (minNext.toInstant().toEpochMilli() > nowMillis) {
                    minNext
                } else {
                    val weeksDelta = ChronoUnit.WEEKS.between(baseZdt.toLocalDate(), nowZdt.toLocalDate())
                        .coerceAtLeast(1L)
                    var next = baseZdt.plusWeeks(weeksDelta)
                    while (next.toInstant().toEpochMilli() <= nowMillis) {
                        next = next.plusWeeks(1)
                    }
                    next
                }
            }
        }
        return candidate.toInstant().toEpochMilli()
    }

    private fun skipWeekend(zdt: ZonedDateTime): ZonedDateTime {
        var current = zdt
        while (current.dayOfWeek == DayOfWeek.SATURDAY || current.dayOfWeek == DayOfWeek.SUNDAY) {
            current = current.plusDays(1)
        }
        return current
    }

    companion object {
        fun fromName(raw: String?): ReminderRepeatRule =
            entries.firstOrNull { it.name == raw } ?: NONE
    }
}
