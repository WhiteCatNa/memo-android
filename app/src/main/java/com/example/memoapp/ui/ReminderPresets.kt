package com.example.memoapp.ui

import java.util.Calendar

object ReminderPresets {
    fun oneHourLater(nowMillis: Long): Long = nowMillis + 60 * 60 * 1000

    fun nextEvening(now: Calendar, hour: Int = 20): Long =
        nextClockTime(now, hour)

    fun tomorrowMorning(now: Calendar, hour: Int = 9): Long {
        val target = (now.clone() as Calendar).apply {
            add(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return target.timeInMillis
    }

    fun eveningLabel(now: Calendar, hour: Int = 20): String {
        val clock = "%02d:00".format(hour)
        return if (now.get(Calendar.HOUR_OF_DAY) < hour) "今晚 $clock" else "明天 $clock"
    }

    private fun nextClockTime(now: Calendar, hour: Int): Long {
        val target = (now.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (!target.after(now)) {
            target.add(Calendar.DAY_OF_MONTH, 1)
        }
        return target.timeInMillis
    }
}
