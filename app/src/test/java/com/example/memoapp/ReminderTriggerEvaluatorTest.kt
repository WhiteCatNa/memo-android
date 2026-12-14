package com.example.memoapp

import com.example.memoapp.data.NoteEntity
import com.example.memoapp.data.ReminderRepeatRule
import com.example.memoapp.reminder.ReminderAlarmReceiver
import com.example.memoapp.reminder.ReminderBootReceiver
import com.example.memoapp.reminder.ReminderScheduler
import com.example.memoapp.reminder.ReminderSnoozeOutcome
import com.example.memoapp.reminder.ReminderTimeValidator
import com.example.memoapp.reminder.ReminderTriggerDecision
import com.example.memoapp.reminder.ReminderTriggerEvaluator
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Calendar
import java.util.TimeZone

class ReminderTriggerEvaluatorTest {
    private class FakeReminderScheduler : ReminderScheduler {
        val scheduled = mutableListOf<NoteEntity>()
        val canceled = mutableListOf<Long>()

        override fun schedule(note: NoteEntity) {
            scheduled += note
        }

        override fun cancel(noteId: Long) {
            canceled += noteId
        }
    }

    @Test
    fun evaluatesSkipRescheduleAndFireDecisionsAccurately() {
        val now = 1_760_000_000_000L

        assertEquals(ReminderTriggerDecision.Skip, ReminderTriggerEvaluator.evaluate(null, now))
        assertEquals(
            ReminderTriggerDecision.Skip,
            ReminderTriggerEvaluator.evaluate(NoteEntity(id = 1L, reminderAt = null), now),
        )
        assertEquals(
            ReminderTriggerDecision.Skip,
            ReminderTriggerEvaluator.evaluate(NoteEntity(id = 1L, reminderAt = now, reminderDone = true), now),
        )
        assertEquals(
            ReminderTriggerDecision.Skip,
            ReminderTriggerEvaluator.evaluate(NoteEntity(id = 1L, reminderAt = now, isArchived = true), now),
        )
        assertEquals(
            ReminderTriggerDecision.Skip,
            ReminderTriggerEvaluator.evaluate(NoteEntity(id = 1L, reminderAt = now, deletedAt = now - 10L), now),
        )

        // 提前超过 30 秒唤醒应重新调度，而不是静默丢失
        assertEquals(
            ReminderTriggerDecision.Reschedule,
            ReminderTriggerEvaluator.evaluate(
                NoteEntity(id = 1L, reminderAt = now + ReminderTriggerEvaluator.EARLY_TRIGGER_TOLERANCE_MS + 1_000L),
                now,
            ),
        )

        // 在容差窗口内或已到点均立即触发
        assertEquals(
            ReminderTriggerDecision.Fire,
            ReminderTriggerEvaluator.evaluate(
                NoteEntity(id = 1L, reminderAt = now + 5_000L),
                now,
            ),
        )
        assertEquals(
            ReminderTriggerDecision.Fire,
            ReminderTriggerEvaluator.evaluate(
                NoteEntity(id = 1L, reminderAt = now - 5_000L),
                now,
            ),
        )
    }

    @Test
    fun todayOrTomorrowAndNextWeekdayPresetsAlwaysResolveInFuture() {
        val tz = TimeZone.getTimeZone("Asia/Shanghai")
        val cal = Calendar.getInstance(tz).apply {
            clear()
            set(2026, Calendar.NOVEMBER, 29, 18, 0, 0) // 周日 18:00
        }
        val now = cal.timeInMillis

        // 今晚 20:00 还未到，应落在当天 20:00
        val tonight = ReminderTimeValidator.todayOrTomorrowAt(hour = 20, minute = 0, nowMillis = now, timeZone = tz)
        val tonightCal = Calendar.getInstance(tz).apply { timeInMillis = tonight }
        assertEquals(29, tonightCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(20, tonightCal.get(Calendar.HOUR_OF_DAY))

        // 早上 09:00 已过，应自动顺延到次日 09:00
        val nextMorning = ReminderTimeValidator.todayOrTomorrowAt(hour = 9, minute = 0, nowMillis = now, timeZone = tz)
        val nextMorningCal = Calendar.getInstance(tz).apply { timeInMillis = nextMorning }
        assertEquals(30, nextMorningCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(9, nextMorningCal.get(Calendar.HOUR_OF_DAY))

        // 下周一 09:00 应为 2026-11-30 周一 09:00
        val nextMonday = ReminderTimeValidator.nextWeekdayAt(Calendar.MONDAY, hour = 9, minute = 0, nowMillis = now, timeZone = tz)
        val mondayCal = Calendar.getInstance(tz).apply { timeInMillis = nextMonday }
        assertTrue(nextMonday > now)
        assertEquals(Calendar.MONDAY, mondayCal.get(Calendar.DAY_OF_WEEK))
        assertEquals(30, mondayCal.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun evaluateBootActionReschedulesFutureAndFiresMissedReminders() {
        val now = 1_760_000_000_000L

        assertEquals(
            ReminderTriggerDecision.Reschedule,
            ReminderTriggerEvaluator.evaluateBootAction(
                NoteEntity(id = 1L, reminderAt = now + 5_000L, reminderDone = false),
                now,
            ),
        )
        assertEquals(
            ReminderTriggerDecision.Fire,
            ReminderTriggerEvaluator.evaluateBootAction(
                NoteEntity(id = 2L, reminderAt = now - 60_000L, reminderDone = false, reminderRepeat = "DAILY"),
                now,
            ),
        )
        assertEquals(
            ReminderTriggerDecision.Skip,
            ReminderTriggerEvaluator.evaluateBootAction(
                NoteEntity(id = 3L, reminderAt = now - 60_000L, reminderDone = true),
                now,
            ),
        )
        assertEquals(
            ReminderTriggerDecision.Skip,
            ReminderTriggerEvaluator.evaluateBootAction(
                NoteEntity(id = 4L, reminderAt = now + 60_000L, isArchived = true),
                now,
            ),
        )
    }

    @Test
    fun snoozingRepeatingReminderPreservesDailyAndWeeklyAnchorWithoutOverwritingDb() = runTest {
        val shanghai = ZoneId.of("Asia/Shanghai")
        val dao = FakeNoteDao()
        val scheduler = FakeReminderScheduler()

        // 1. 每天 09:00 触发后数据库已推进到次日 09:00，用户在当天 10:00 点击延后 15 分钟
        val nextDailyAt = LocalDateTime.of(2026, 12, 15, 9, 0).atZone(shanghai).toInstant().toEpochMilli()
        val snoozeTapDaily = LocalDateTime.of(2026, 12, 14, 10, 0).atZone(shanghai).toInstant().toEpochMilli()
        val dailyId = dao.insertNote(
            NoteEntity(
                title = "每日例会",
                body = "同步进展",
                reminderAt = nextDailyAt,
                reminderDone = false,
                reminderRepeat = ReminderRepeatRule.DAILY.name,
            ),
        )

        val scheduledSnoozes = mutableListOf<Triple<Long, Long, Long>>()
        val canceledNotifications = mutableListOf<Long>()
        var widgetRefreshes = 0

        val dailyOutcome = ReminderAlarmReceiver.handleSnooze15m(
            dao = dao,
            scheduler = scheduler,
            noteId = dailyId,
            nowProvider = { snoozeTapDaily },
            cancelNotification = { canceledNotifications += it },
            scheduleSnoozeAlarm = { id, triggerAt, expectedAt ->
                scheduledSnoozes += Triple(id, triggerAt, expectedAt)
            },
            cancelSnoozeAlarm = {},
            refreshWidgets = { widgetRefreshes++ },
        )

        assertEquals(
            ReminderSnoozeOutcome.TransientRepeatingSnooze(
                snoozeAtMillis = snoozeTapDaily + ReminderAlarmReceiver.SNOOZE_DURATION_MS,
                preservedReminderAtMillis = nextDailyAt,
            ),
            dailyOutcome,
        )
        assertEquals(listOf(dailyId), canceledNotifications)
        assertTrue(scheduler.scheduled.isEmpty())
        assertEquals(0, widgetRefreshes)
        assertEquals(
            listOf(Triple(dailyId, snoozeTapDaily + ReminderAlarmReceiver.SNOOZE_DURATION_MS, nextDailyAt)),
            scheduledSnoozes,
        )

        // 15 分钟后触发临时延后通知：展示通知，但数据库基准仍停留在次日 09:00
        val shownNotifications = mutableListOf<Pair<Long, ReminderRepeatRule>>()
        val firedDaily = ReminderAlarmReceiver.handleFireSnooze(
            dao = dao,
            noteId = dailyId,
            expectedReminderAt = nextDailyAt,
            showNotification = { id, _, _, rule -> shownNotifications += id to rule },
        )
        assertTrue(firedDaily)
        assertEquals(listOf(dailyId to ReminderRepeatRule.DAILY), shownNotifications)
        val dailyAfter = dao.getNote(dailyId)!!
        assertEquals(nextDailyAt, dailyAfter.reminderAt)
        assertEquals(ReminderRepeatRule.DAILY, dailyAfter.repeatRule)
        assertFalse(dailyAfter.reminderDone)

        // 2. 每周一 09:00 触发后数据库已推进到下周一 09:00；用户在周一 23:50 跨日延后至周二 00:05
        val nextMondayAt = LocalDateTime.of(2026, 12, 21, 9, 0).atZone(shanghai).toInstant().toEpochMilli()
        val mondayLateNight = LocalDateTime.of(2026, 12, 14, 23, 50).atZone(shanghai).toInstant().toEpochMilli()
        val weeklyId = dao.insertNote(
            NoteEntity(
                title = "周报提交",
                reminderAt = nextMondayAt,
                reminderDone = false,
                reminderRepeat = ReminderRepeatRule.WEEKLY.name,
            ),
        )

        val weeklyOutcome = ReminderAlarmReceiver.handleSnooze15m(
            dao = dao,
            scheduler = scheduler,
            noteId = weeklyId,
            nowProvider = { mondayLateNight },
            cancelNotification = {},
            scheduleSnoozeAlarm = { id, triggerAt, expectedAt ->
                scheduledSnoozes += Triple(id, triggerAt, expectedAt)
            },
            cancelSnoozeAlarm = {},
            refreshWidgets = {},
        )
        assertEquals(
            ReminderSnoozeOutcome.TransientRepeatingSnooze(
                snoozeAtMillis = mondayLateNight + ReminderAlarmReceiver.SNOOZE_DURATION_MS,
                preservedReminderAtMillis = nextMondayAt,
            ),
            weeklyOutcome,
        )
        assertTrue(
            ReminderAlarmReceiver.handleFireSnooze(
                dao = dao,
                noteId = weeklyId,
                expectedReminderAt = nextMondayAt,
                showNotification = { id, _, _, rule -> shownNotifications += id to rule },
            ),
        )
        val weeklyAfterZdt = Instant.ofEpochMilli(dao.getNote(weeklyId)!!.reminderAt!!).atZone(shanghai)
        assertEquals(DayOfWeek.MONDAY, weeklyAfterZdt.dayOfWeek)
        assertEquals(9, weeklyAfterZdt.hour)
        assertEquals(0, weeklyAfterZdt.minute)
    }

    @Test
    fun snoozeSkipsClearedOrInactiveNotesReschedulesOneShotAndInvalidatesStaleSnooze() = runTest {
        val dao = FakeNoteDao()
        val scheduler = FakeReminderScheduler()
        val now = 1_760_000_000_000L

        val clearedId = dao.insertNote(NoteEntity(title = "已清除提醒", reminderAt = null))
        val trashedId = dao.insertNote(NoteEntity(title = "回收站提醒", reminderAt = now + 60_000L, deletedAt = now))
        val archivedId = dao.insertNote(NoteEntity(title = "归档提醒", reminderAt = now + 60_000L, isArchived = true))
        val oneShotId = dao.insertNote(
            NoteEntity(
                title = "单次提醒",
                reminderAt = now - 5_000L,
                reminderDone = true,
                reminderRepeat = ReminderRepeatRule.NONE.name,
            ),
        )

        val snoozeAlarms = mutableListOf<Long>()
        val canceledSnoozes = mutableListOf<Long>()
        var refreshCount = 0

        assertEquals(
            ReminderSnoozeOutcome.Skipped,
            ReminderAlarmReceiver.handleSnooze15m(
                dao = dao,
                scheduler = scheduler,
                noteId = clearedId,
                nowProvider = { now },
                cancelNotification = {},
                scheduleSnoozeAlarm = { id, _, _ -> snoozeAlarms += id },
                cancelSnoozeAlarm = { canceledSnoozes += it },
                refreshWidgets = { refreshCount++ },
            ),
        )
        assertEquals(null, dao.getNote(clearedId)?.reminderAt)

        assertEquals(
            ReminderSnoozeOutcome.Skipped,
            ReminderAlarmReceiver.handleSnooze15m(
                dao = dao,
                scheduler = scheduler,
                noteId = trashedId,
                nowProvider = { now },
                cancelNotification = {},
                scheduleSnoozeAlarm = { id, _, _ -> snoozeAlarms += id },
                cancelSnoozeAlarm = { canceledSnoozes += it },
                refreshWidgets = { refreshCount++ },
            ),
        )
        assertEquals(
            ReminderSnoozeOutcome.Skipped,
            ReminderAlarmReceiver.handleSnooze15m(
                dao = dao,
                scheduler = scheduler,
                noteId = archivedId,
                nowProvider = { now },
                cancelNotification = {},
                scheduleSnoozeAlarm = { id, _, _ -> snoozeAlarms += id },
                cancelSnoozeAlarm = { canceledSnoozes += it },
                refreshWidgets = { refreshCount++ },
            ),
        )
        assertTrue(snoozeAlarms.isEmpty())
        assertTrue(scheduler.scheduled.isEmpty())

        // 单次已触发提醒延后 15 分钟仍正常重排
        val oneShotOutcome = ReminderAlarmReceiver.handleSnooze15m(
            dao = dao,
            scheduler = scheduler,
            noteId = oneShotId,
            nowProvider = { now },
            cancelNotification = {},
            scheduleSnoozeAlarm = { id, _, _ -> snoozeAlarms += id },
            cancelSnoozeAlarm = { canceledSnoozes += it },
            refreshWidgets = { refreshCount++ },
        )
        val expectedOneShotAt = now + ReminderAlarmReceiver.SNOOZE_DURATION_MS
        assertEquals(ReminderSnoozeOutcome.RescheduledOneShot(expectedOneShotAt), oneShotOutcome)
        assertEquals(expectedOneShotAt, dao.getNote(oneShotId)?.reminderAt)
        assertFalse(dao.getNote(oneShotId)!!.reminderDone)
        assertEquals(1, scheduler.scheduled.size)
        assertEquals(1, refreshCount)

        // 若用户在延后期间改期了重复提醒，旧的临时延后广播必须自动失效
        val repeatingId = dao.insertNote(
            NoteEntity(
                title = "改期后的重复提醒",
                reminderAt = now + 3_600_000L,
                reminderDone = false,
                reminderRepeat = ReminderRepeatRule.DAILY.name,
            ),
        )
        var shownCount = 0
        assertFalse(
            ReminderAlarmReceiver.handleFireSnooze(
                dao = dao,
                noteId = repeatingId,
                expectedReminderAt = now + 1_800_000L,
                showNotification = { _, _, _, _ -> shownCount++ },
            ),
        )
        assertEquals(0, shownCount)

        // 标记完成后单次提醒置为已完成并取消延后与常规闹钟
        ReminderAlarmReceiver.handleMarkDone(
            dao = dao,
            scheduler = scheduler,
            noteId = oneShotId,
            cancelNotification = {},
            cancelSnoozeAlarm = { canceledSnoozes += it },
            refreshWidgets = { refreshCount++ },
        )
        assertTrue(dao.getNote(oneShotId)!!.reminderDone)
        assertTrue(oneShotId in scheduler.canceled)
        assertTrue(oneShotId in canceledSnoozes)
    }

    @Test
    fun bootRecoveryUsesFreshTimestampPerNoteAndFiresNearDueInsteadOfDropping() = runTest {
        var clock = 1_760_000_000_000L
        val notes = listOf(
            // 1. 已过期：触发耗时 200ms 推动时钟前进
            NoteEntity(id = 1L, reminderAt = clock - 1_000L, reminderDone = false),
            // 2. 初始仅领先 50ms：若复用陈旧 now 会误判 Reschedule 后被 delay<=0 取消；采样新 clock 后应立即补发
            NoteEntity(id = 2L, reminderAt = clock + 50L, reminderDone = false),
            // 3. 处于安全余量窗口（<= 2000ms）内：直接补发，避免调度竞态丢失
            NoteEntity(id = 3L, reminderAt = clock + 1_000L, reminderDone = false),
            // 4. 调度期间发生卡顿导致时钟跨过 reminderAt：回落立即补发
            NoteEntity(id = 4L, reminderAt = clock + 5_000L, reminderDone = false),
            // 5. 充足未来时间：正常重排
            NoteEntity(id = 5L, reminderAt = clock + 60_000L, reminderDone = false),
        )

        val scheduledIds = mutableListOf<Long>()
        val firedIds = mutableListOf<Long>()
        val report = ReminderBootReceiver.recoverPendingReminders(
            notes = notes,
            scheduleNote = { note ->
                scheduledIds += note.id
                if (note.id == 4L) {
                    clock += 6_000L
                }
            },
            fireNote = { noteId ->
                firedIds += noteId
                if (noteId == 1L) {
                    clock += 200L
                }
            },
            nowProvider = { clock },
        )

        assertEquals(listOf(1L, 2L, 3L, 4L), firedIds)
        assertEquals(listOf(1L, 2L, 3L, 4L), report.firedIds)
        assertEquals(listOf(5L), report.rescheduledIds)
        assertTrue(report.failedIds.isEmpty())
        assertEquals(listOf(4L, 5L), scheduledIds)
    }

    @Test
    fun bootRecoveryIsolatesPerNoteFailuresAndGuardsTimeoutWithNonCancellableFinish() = runTest {
        val now = 1_760_000_000_000L
        val notes = listOf(
            NoteEntity(id = 1L, reminderAt = now - 5_000L, reminderDone = false),
            NoteEntity(id = 2L, reminderAt = now + 60_000L, reminderDone = false),
            NoteEntity(id = 3L, reminderAt = now - 1_000L, reminderDone = false),
        )

        val report = ReminderBootReceiver.recoverPendingReminders(
            notes = notes,
            scheduleNote = {},
            fireNote = { noteId ->
                if (noteId == 1L) throw IllegalStateException("simulated per-note failure")
            },
            nowProvider = { now },
        )

        assertEquals(listOf(1L), report.failedIds)
        assertEquals(listOf(2L), report.rescheduledIds)
        assertEquals(listOf(3L), report.firedIds)

        // 验证超时保护不会吞掉 CancellationException，且始终通过 NonCancellable 完成 finish()
        var finishCalls = 0
        var secondNoteReached = false
        ReminderBootReceiver.runWithBroadcastTimeout(
            timeoutMs = 200L,
            onFinish = { finishCalls++ },
        ) {
            ReminderBootReceiver.recoverPendingReminders(
                notes = listOf(
                    NoteEntity(id = 10L, reminderAt = now - 1_000L, reminderDone = false),
                    NoteEntity(id = 11L, reminderAt = now - 500L, reminderDone = false),
                ),
                scheduleNote = {},
                fireNote = { noteId ->
                    if (noteId == 10L) {
                        delay(5_000L)
                    } else {
                        secondNoteReached = true
                    }
                },
                nowProvider = { now },
            )
        }
        assertEquals(1, finishCalls)
        assertFalse(secondNoteReached)
    }
}
