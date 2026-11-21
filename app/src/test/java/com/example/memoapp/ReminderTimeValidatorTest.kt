package com.example.memoapp

import com.example.memoapp.reminder.ReminderTimeValidator
import com.example.memoapp.reminder.ReminderValidationResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class ReminderTimeValidatorTest {
    private val utc = TimeZone.getTimeZone("UTC")

    private fun utcMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance(utc).apply {
            clear()
            set(year, month - 1, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    @Test
    fun acceptsValidFutureDateTime() {
        val now = utcMillis(2026, 5, 10, 10, 0)
        val result = ReminderTimeValidator.parseAndValidate(
            yearText = "2026",
            monthText = "5",
            dayText = "10",
            hourText = "11",
            minuteText = "30",
            nowMillis = now,
            timeZone = utc,
        )

        assertTrue(result is ReminderValidationResult.Valid)
        assertEquals(
            utcMillis(2026, 5, 10, 11, 30),
            (result as ReminderValidationResult.Valid).timeMillis,
        )
    }

    @Test
    fun rejectsNonExistentCalendarDateInsteadOfRollingOver() {
        val now = utcMillis(2026, 1, 1, 0, 0)
        val feb30 = ReminderTimeValidator.parseAndValidate(
            yearText = "2026",
            monthText = "2",
            dayText = "30",
            hourText = "9",
            minuteText = "0",
            nowMillis = now,
            timeZone = utc,
        )
        val apr31 = ReminderTimeValidator.parseAndValidate(
            yearText = "2026",
            monthText = "4",
            dayText = "31",
            hourText = "9",
            minuteText = "0",
            nowMillis = now,
            timeZone = utc,
        )

        assertTrue(feb30 is ReminderValidationResult.Invalid)
        assertTrue(apr31 is ReminderValidationResult.Invalid)
    }

    @Test
    fun acceptsLeapYearFeb29AndRejectsCommonYearFeb29() {
        val now = utcMillis(2026, 1, 1, 0, 0)
        val leapResult = ReminderTimeValidator.parseAndValidate(
            yearText = "2028",
            monthText = "2",
            dayText = "29",
            hourText = "8",
            minuteText = "0",
            nowMillis = now,
            timeZone = utc,
        )
        val commonResult = ReminderTimeValidator.parseAndValidate(
            yearText = "2026",
            monthText = "2",
            dayText = "29",
            hourText = "8",
            minuteText = "0",
            nowMillis = now,
            timeZone = utc,
        )

        assertTrue(leapResult is ReminderValidationResult.Valid)
        assertTrue(commonResult is ReminderValidationResult.Invalid)
    }

    @Test
    fun rejectsPastOrCurrentTime() {
        val now = utcMillis(2026, 5, 10, 10, 0)
        val past = ReminderTimeValidator.parseAndValidate(
            yearText = "2026",
            monthText = "5",
            dayText = "10",
            hourText = "9",
            minuteText = "59",
            nowMillis = now,
            timeZone = utc,
        )
        val equal = ReminderTimeValidator.parseAndValidate(
            yearText = "2026",
            monthText = "5",
            dayText = "10",
            hourText = "10",
            minuteText = "0",
            nowMillis = now,
            timeZone = utc,
        )

        assertTrue(past is ReminderValidationResult.Invalid)
        assertTrue(equal is ReminderValidationResult.Invalid)
    }

    @Test
    fun rejectsOutOfRangeFields() {
        val now = utcMillis(2026, 1, 1, 0, 0)
        assertTrue(
            ReminderTimeValidator.parseAndValidate("2026", "13", "1", "10", "0", now, utc)
                is ReminderValidationResult.Invalid,
        )
        assertTrue(
            ReminderTimeValidator.parseAndValidate("2026", "5", "1", "24", "0", now, utc)
                is ReminderValidationResult.Invalid,
        )
        assertTrue(
            ReminderTimeValidator.parseAndValidate("2026", "5", "1", "10", "60", now, utc)
                is ReminderValidationResult.Invalid,
        )
        assertTrue(
            ReminderTimeValidator.parseAndValidate("", "5", "1", "10", "0", now, utc)
                is ReminderValidationResult.Invalid,
        )
    }

    @Test
    fun presetsComputeExpectedFutureTimes() {
        val now = utcMillis(2026, 5, 10, 10, 20)
        assertEquals(
            utcMillis(2026, 5, 10, 10, 35),
            ReminderTimeValidator.plusMinutes(15, now, utc),
        )
        assertEquals(
            utcMillis(2026, 5, 11, 9, 0),
            ReminderTimeValidator.tomorrowAt(9, 0, now, utc),
        )
    }
}
