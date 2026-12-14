package com.example.memoapp

import com.example.memoapp.data.ReminderRepeatRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Calendar

class ReminderRepeatRuleTest {

    @Test
    fun noneRuleReturnsNull() {
        assertNull(ReminderRepeatRule.NONE.nextOccurrenceMillis(1_000_000L, 1_000_000L))
    }

    @Test
    fun dailyAndWeeklyAdvancePreservingClockTime() {
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 11, 9, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val base = cal.timeInMillis
        val nextDay = ReminderRepeatRule.DAILY.nextOccurrenceMillis(base, base + 1000L)
        assertNotNull(nextDay)
        val c1 = Calendar.getInstance().apply { timeInMillis = nextDay!! }
        assertEquals(Calendar.DECEMBER, c1.get(Calendar.MONTH))
        assertEquals(12, c1.get(Calendar.DAY_OF_MONTH))
        assertEquals(9, c1.get(Calendar.HOUR_OF_DAY))
        assertEquals(30, c1.get(Calendar.MINUTE))

        val nextWeek = ReminderRepeatRule.WEEKLY.nextOccurrenceMillis(base, base + 1000L)!!
        val c2 = Calendar.getInstance().apply { timeInMillis = nextWeek }
        assertEquals(18, c2.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun weekdaysSkipsSaturdayAndSunday() {
        // 2026-12-11 is Friday -> next weekday is Monday 2026-12-14
        val friday = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 11, 8, 45, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val next = ReminderRepeatRule.WEEKDAYS.nextOccurrenceMillis(friday, friday + 1000L)!!
        val c = Calendar.getInstance().apply { timeInMillis = next }
        assertEquals(Calendar.MONDAY, c.get(Calendar.DAY_OF_WEEK))
        assertEquals(14, c.get(Calendar.DAY_OF_MONTH))
        assertTrue(next > friday)
    }

    @Test
    fun handlesLeapYearYearBoundaryDstEarlyTriggerAndMultiDecadeOfflineGap() {
        val shanghai = ZoneId.of("Asia/Shanghai")

        // 1. 闰年 2028-02-28 -> 2028-02-29 -> 2028-03-01
        val feb28 = LocalDateTime.of(2028, 2, 28, 9, 0).atZone(shanghai).toInstant().toEpochMilli()
        val feb29 = ReminderRepeatRule.DAILY.nextOccurrenceMillis(feb28, feb28 + 1_000L, shanghai)!!
        val feb29Zdt = Instant.ofEpochMilli(feb29).atZone(shanghai)
        assertEquals(2, feb29Zdt.monthValue)
        assertEquals(29, feb29Zdt.dayOfMonth)
        assertEquals(9, feb29Zdt.hour)

        val mar1 = ReminderRepeatRule.DAILY.nextOccurrenceMillis(feb29, feb29 + 1_000L, shanghai)!!
        val mar1Zdt = Instant.ofEpochMilli(mar1).atZone(shanghai)
        assertEquals(3, mar1Zdt.monthValue)
        assertEquals(1, mar1Zdt.dayOfMonth)

        // 2. 跨年工作日：2027-12-31（周五） -> 2028-01-03（周一）
        val dec31Fri = LocalDateTime.of(2027, 12, 31, 8, 30).atZone(shanghai).toInstant().toEpochMilli()
        val nextWorkday = ReminderRepeatRule.WEEKDAYS.nextOccurrenceMillis(dec31Fri, dec31Fri + 1_000L, shanghai)!!
        val nextWorkZdt = Instant.ofEpochMilli(nextWorkday).atZone(shanghai)
        assertEquals(2028, nextWorkZdt.year)
        assertEquals(1, nextWorkZdt.monthValue)
        assertEquals(3, nextWorkZdt.dayOfMonth)
        assertEquals(DayOfWeek.MONDAY, nextWorkZdt.dayOfWeek)
        assertEquals(8, nextWorkZdt.hour)
        assertEquals(30, nextWorkZdt.minute)

        // 3. 提前容差窗口内触发（now < baseMillis）：仍应推进到下一周期而非停留在原时刻
        val earlyNext = ReminderRepeatRule.DAILY.nextOccurrenceMillis(feb28, feb28 - 15_000L, shanghai)!!
        assertEquals(feb29, earlyNext)

        // 4. 超过 4000 天（20 年）离线跨度：DAILY / WEEKDAYS / WEEKLY 均应 O(1) 返回严格晚于 now 的未来时刻
        val base2020 = LocalDateTime.of(2020, 1, 3, 9, 15).atZone(shanghai).toInstant().toEpochMilli() // 周五
        val now2040 = LocalDateTime.of(2040, 6, 16, 10, 0).atZone(shanghai).toInstant().toEpochMilli() // 周六

        val nextDaily2040 = ReminderRepeatRule.DAILY.nextOccurrenceMillis(base2020, now2040, shanghai)!!
        assertTrue(nextDaily2040 > now2040)
        assertEquals(9, Instant.ofEpochMilli(nextDaily2040).atZone(shanghai).hour)
        assertEquals(15, Instant.ofEpochMilli(nextDaily2040).atZone(shanghai).minute)

        val nextWeekday2040 = ReminderRepeatRule.WEEKDAYS.nextOccurrenceMillis(base2020, now2040, shanghai)!!
        val weekday2040Zdt = Instant.ofEpochMilli(nextWeekday2040).atZone(shanghai)
        assertTrue(nextWeekday2040 > now2040)
        assertEquals(DayOfWeek.MONDAY, weekday2040Zdt.dayOfWeek)
        assertEquals(9, weekday2040Zdt.hour)

        val nextWeekly2040 = ReminderRepeatRule.WEEKLY.nextOccurrenceMillis(base2020, now2040, shanghai)!!
        val weekly2040Zdt = Instant.ofEpochMilli(nextWeekly2040).atZone(shanghai)
        assertTrue(nextWeekly2040 > now2040)
        assertEquals(DayOfWeek.FRIDAY, weekly2040Zdt.dayOfWeek)
        assertEquals(9, weekly2040Zdt.hour)

        // 5. 夏令时跳变（America/New_York 2026-03-08 02:00 -> 03:00）保持本地墙钟时间 09:00
        val ny = ZoneId.of("America/New_York")
        val beforeDst = LocalDateTime.of(2026, 3, 7, 9, 0).atZone(ny).toInstant().toEpochMilli()
        val afterDst = ReminderRepeatRule.DAILY.nextOccurrenceMillis(beforeDst, beforeDst + 1_000L, ny)!!
        val afterDstZdt = Instant.ofEpochMilli(afterDst).atZone(ny)
        assertEquals(8, afterDstZdt.dayOfMonth)
        assertEquals(9, afterDstZdt.hour)
        assertEquals(0, afterDstZdt.minute)
    }
}
