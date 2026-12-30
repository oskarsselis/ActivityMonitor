package com.example.activitycounter

import com.example.activitycounter.model.ActivityItem
import com.example.activitycounter.model.ActivityStatus.LATE
import com.example.activitycounter.model.ActivityStatus.MISSED
import com.example.activitycounter.model.Reminder
import com.example.activitycounter.model.ReminderKind
import com.example.activitycounter.model.TaskItem
import com.example.activitycounter.model.dueTimeOf
import com.example.activitycounter.model.localDayAsUtcMidnight
import com.example.activitycounter.model.nextFullHour
import com.example.activitycounter.model.planReminders
import com.example.activitycounter.model.plannedReminders
import com.example.activitycounter.model.redWarningAt
import com.example.activitycounter.model.status
import com.example.activitycounter.model.turnsRedAt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

// October 2026: Mon 5, Wed 7, Mon 12, Tue 20, Wed 21, Sun 25 (DST ends), Mon 26.
class ReminderTest {
    private val tz = TimeZone.getTimeZone("Europe/Riga")

    private fun at(month: Int, day: Int, hour: Int = 12, minute: Int = 0): Long =
        Calendar.getInstance(tz).apply {
            clear()
            set(2026, month - 1, day, hour, minute)
        }.timeInMillis

    private fun activity(periodDays: Int, createdAt: Long, lastCompletedAt: Long = 0L, id: Int = 1) =
        ActivityItem(id = id, name = "Gym", periodDays = periodDays, createdAt = createdAt, lastCompletedAt = lastCompletedAt)

    @Test
    fun weekly_turnsRedAfterTwoMissedWeeks_warningIsNineOnTheLastDay() {
        // Created Wed 7 Oct: neutral until Tue 13, yellow until Tue 20, red from Wed 21 Oct
        val a = activity(7, createdAt = at(10, 7))
        assertEquals(at(10, 21, 0), a.turnsRedAt(tz))
        assertEquals(at(10, 20, 9), a.redWarningAt(tz))
        // The red moment agrees with the status the screen shows
        assertEquals(LATE, a.status(a.turnsRedAt(tz) - 1, tz))
        assertEquals(MISSED, a.status(a.turnsRedAt(tz), tz))
    }

    @Test
    fun completing_movesTheRedDateOn() {
        // Completed Wed 14 Oct: done until Tue 20, due until Tue 27, yellow until Tue 3 Nov
        val a = activity(7, createdAt = at(10, 7), lastCompletedAt = at(10, 14))
        assertEquals(at(11, 4, 0), a.turnsRedAt(tz))
        // Tue 3 Nov at 9:00, after daylight saving time ended on 25 Oct
        assertEquals(at(11, 3, 9), a.redWarningAt(tz))
        assertEquals(LATE, a.status(a.redWarningAt(tz), tz))
    }

    @Test
    fun daily_warningComesOnTheYellowDay() {
        // Created 7 Oct: neutral that day, yellow on the 8th, red from the 9th
        val a = activity(1, createdAt = at(10, 7, 20))
        assertEquals(at(10, 9, 0), a.turnsRedAt(tz))
        assertEquals(at(10, 8, 9), a.redWarningAt(tz))
        assertEquals(LATE, a.status(a.redWarningAt(tz), tz))
    }

    @Test
    fun threeDays_warningIsTheDayBeforeRed() {
        // Cycles from 7 Oct: [7, 10) neutral, [10, 13) yellow, red from the 13th
        val a = activity(3, createdAt = at(10, 7))
        assertEquals(at(10, 13, 0), a.turnsRedAt(tz))
        assertEquals(at(10, 12, 9), a.redWarningAt(tz))
    }

    @Test
    fun warningAcrossDaylightSavingChange_staysAtNineLocalTime() {
        // Created Mon 12 Oct: yellow from Mon 19 Oct to Sun 25 Oct, the day the clocks change
        val a = activity(7, createdAt = at(10, 12))
        assertEquals(at(10, 26, 0), a.turnsRedAt(tz))
        assertEquals(at(10, 25, 9), a.redWarningAt(tz))
    }

    @Test
    fun plannedReminders_openTasksWithDueDate_andEveryActivity() {
        val tasks = listOf(
            TaskItem(id = 1, title = "Renew passport", dueAt = at(10, 20, 14, 30)),
            TaskItem(id = 2, title = "No due date"),
            TaskItem(id = 3, title = "Done already", isDone = true, dueAt = at(10, 20, 15))
        )
        val planned = plannedReminders(tasks, listOf(activity(7, createdAt = at(10, 7), id = 4)), tz)

        assertEquals(
            listOf(
                Reminder(ReminderKind.TASK_DUE, 1, "Renew passport", at = at(10, 20, 14, 30)),
                Reminder(ReminderKind.ACTIVITY_TURNS_RED, 4, "Gym", at = at(10, 20, 9), expiresAt = at(10, 21, 0))
            ),
            planned
        )
    }

    private val task = Reminder(ReminderKind.TASK_DUE, 1, "Task", at = 1_000L)
    private val warning = Reminder(ReminderKind.ACTIVITY_TURNS_RED, 1, "Gym", at = 2_000L, expiresAt = 3_000L)

    @Test
    fun plan_beforeAnythingIsDue_onlySchedulesTheEarliest() {
        val plan = planReminders(listOf(warning, task), handled = emptyMap(), now = 500L)
        assertTrue(plan.dueNow.isEmpty())
        assertEquals(1_000L, plan.nextAt)
    }

    @Test
    fun plan_dueReminderIsSentOnce() {
        val first = planReminders(listOf(task, warning), handled = emptyMap(), now = 1_000L)
        assertEquals(listOf(task), first.dueNow)
        assertEquals(2_000L, first.nextAt)

        val again = planReminders(listOf(task, warning), handled = mapOf(task.key to task.at), now = 1_500L)
        assertTrue(again.dueNow.isEmpty())
        assertEquals(2_000L, again.nextAt)
    }

    @Test
    fun plan_changedTimeCountsAsANewReminder() {
        // The task's due date was moved after its first reminder went out
        val moved = task.copy(at = 5_000L)
        val plan = planReminders(listOf(moved), handled = mapOf(task.key to task.at), now = 1_500L)
        assertTrue(plan.dueNow.isEmpty())
        assertEquals(5_000L, plan.nextAt)
    }

    @Test
    fun plan_lateTaskReminderIsStillSent_expiredWarningIsDropped() {
        // e.g. the phone was off
        val plan = planReminders(listOf(task, warning), handled = emptyMap(), now = 10_000L)
        assertEquals(listOf(task), plan.dueNow)
        assertNull(plan.nextAt)
    }

    @Test
    fun plan_warningIsSentAnyTimeBeforeTheActivityTurnsRed() {
        val plan = planReminders(listOf(warning), handled = emptyMap(), now = 2_999L)
        assertEquals(listOf(warning), plan.dueNow)
    }

    @Test
    fun taskAndActivityWithTheSameId_haveSeparateKeys() {
        assertTrue(task.key != warning.key)
    }

    @Test
    fun pickedDayAndTime_becomeALocalMoment() {
        val utc = TimeZone.getTimeZone("UTC")
        val pickedDay = Calendar.getInstance(utc).apply {
            clear()
            set(2026, Calendar.OCTOBER, 20)
        }.timeInMillis

        assertEquals(at(10, 20, 14, 30), dueTimeOf(pickedDay, 14, 30, tz))
        // And back: any moment of that local day maps to the day the picker shows
        assertEquals(pickedDay, localDayAsUtcMidnight(at(10, 20, 0, 5), tz))
        assertEquals(pickedDay, localDayAsUtcMidnight(at(10, 20, 23, 55), tz))
    }

    @Test
    fun nextFullHour_roundsUp_alsoPastMidnight() {
        assertEquals(at(10, 20, 15), nextFullHour(at(10, 20, 14, 30), tz))
        assertEquals(at(10, 21, 0), nextFullHour(at(10, 20, 23, 10), tz))
    }
}
