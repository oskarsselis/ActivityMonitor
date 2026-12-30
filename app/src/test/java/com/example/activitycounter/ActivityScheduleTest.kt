package com.example.activitycounter

import com.example.activitycounter.model.ActivityItem
import com.example.activitycounter.model.ActivityStatus.COMPLETED
import com.example.activitycounter.model.ActivityStatus.LATE
import com.example.activitycounter.model.ActivityStatus.MISSED
import com.example.activitycounter.model.ActivityStatus.PENDING
import com.example.activitycounter.model.daysLeftInPeriod
import com.example.activitycounter.model.periodLabel
import com.example.activitycounter.model.periodName
import com.example.activitycounter.model.sortedByUrgency
import com.example.activitycounter.model.startOfCurrentWeekMillis
import com.example.activitycounter.model.status
import com.example.activitycounter.model.toggleCompleted
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

// October 2026: Mon 5, Wed 7, Thu 8, Mon 12, Thu 15, Thu 22, Sun 25 (DST ends), Thu 29.
// Periods run from the day an activity was created or last completed, not from Monday.
class ActivityScheduleTest {
    private val tz = TimeZone.getTimeZone("Europe/Riga")

    private fun at(month: Int, day: Int, hour: Int = 12, minute: Int = 0): Long =
        Calendar.getInstance(tz).apply {
            clear()
            set(2026, month - 1, day, hour, minute)
        }.timeInMillis

    private fun activity(periodDays: Int, createdAt: Long, lastCompletedAt: Long = 0L) =
        ActivityItem(name = "Test", periodDays = periodDays, createdAt = createdAt, lastCompletedAt = lastCompletedAt)

    @Test
    fun weekly_neverCompleted_countsWeeksFromTheDayItWasCreated() {
        // Created on a Wednesday: neutral until Tuesday, yellow for a week, then red
        val a = activity(7, createdAt = at(10, 7))
        assertEquals(PENDING, a.status(at(10, 7, 12, 1), tz))
        assertEquals(PENDING, a.status(at(10, 13, 23, 59), tz))
        assertEquals(LATE, a.status(at(10, 14, 0, 1), tz))
        assertEquals(LATE, a.status(at(10, 20, 23, 59), tz))
        assertEquals(MISSED, a.status(at(10, 21, 0, 1), tz))
        assertEquals(MISSED, a.status(at(11, 30), tz))
    }

    @Test
    fun weekly_completedOnThursday_isDueAgainNextThursday_notOnMonday() {
        val a = activity(7, createdAt = at(10, 5), lastCompletedAt = at(10, 8, 18))
        assertEquals(COMPLETED, a.status(at(10, 8, 18, 1), tz))
        // Monday comes and goes; it stays done
        assertEquals(COMPLETED, a.status(at(10, 12), tz))
        assertEquals(COMPLETED, a.status(at(10, 14, 23, 59), tz))
        // The next Thursday it's due again, at midnight whatever time it was completed
        assertEquals(PENDING, a.status(at(10, 15, 0, 1), tz))
        assertEquals(PENDING, a.status(at(10, 21, 23, 59), tz))
        assertEquals(LATE, a.status(at(10, 22, 0, 1), tz))
        // The week with the daylight saving change is still seven days
        assertEquals(LATE, a.status(at(10, 28, 23, 59), tz))
        assertEquals(MISSED, a.status(at(10, 29, 0, 1), tz))
    }

    @Test
    fun completingLate_startsTheNewPeriodFromThatDay() {
        // Red by 21 Oct; completed on Saturday 24 Oct
        val a = activity(7, createdAt = at(10, 7)).toggleCompleted(at(10, 24), tz)
        assertEquals(COMPLETED, a.status(at(10, 30, 23, 59), tz))
        assertEquals(PENDING, a.status(at(10, 31, 0, 1), tz))
    }

    @Test
    fun undo_restoresRed() {
        val now = at(10, 21)
        val missed = activity(7, createdAt = at(10, 7))
        assertEquals(MISSED, missed.status(now, tz))

        val completed = missed.toggleCompleted(now, tz)
        assertEquals(COMPLETED, completed.status(now, tz))
        assertEquals(MISSED, completed.toggleCompleted(now, tz).status(now, tz))
    }

    @Test
    fun undo_restoresYellowWithEarlierCompletion() {
        // Completed 8 Oct: due again from the 15th, yellow from the 22nd
        val now = at(10, 23)
        val late = activity(7, createdAt = at(10, 7), lastCompletedAt = at(10, 8))
        assertEquals(LATE, late.status(now, tz))

        val undone = late.toggleCompleted(now, tz).toggleCompleted(now, tz)
        assertEquals(LATE, undone.status(now, tz))
        assertEquals(at(10, 8), undone.lastCompletedAt)
    }

    @Test
    fun threeDays_countFromCreationThenFromCompletion() {
        // Created 7 Oct: neutral 7-9, yellow 10-12, red from the 13th
        val a = activity(3, createdAt = at(10, 7, 15))
        assertEquals(PENDING, a.status(at(10, 9, 23, 59), tz))
        assertEquals(LATE, a.status(at(10, 10, 0, 1), tz))
        assertEquals(MISSED, a.status(at(10, 13, 0, 1), tz))

        // Completed on the 11th: done 11-13, due again 14-16, yellow from the 17th
        val done = a.copy(lastCompletedAt = at(10, 11))
        assertEquals(COMPLETED, done.status(at(10, 13, 23, 59), tz))
        assertEquals(PENDING, done.status(at(10, 14, 0, 1), tz))
        assertEquals(LATE, done.status(at(10, 17, 0, 1), tz))
    }

    @Test
    fun daily_resetsAtMidnight() {
        val a = activity(1, createdAt = at(10, 7, 9), lastCompletedAt = at(10, 7, 20))
        assertEquals(COMPLETED, a.status(at(10, 7, 23, 59), tz))
        assertEquals(PENDING, a.status(at(10, 8, 0, 1), tz))
        assertEquals(LATE, a.status(at(10, 9, 0, 1), tz))
        assertEquals(MISSED, a.status(at(10, 10, 0, 1), tz))
    }

    @Test
    fun twoWeeks_countFromTheDayItWasCreated() {
        // Created Wed 7 Oct: neutral until Tue 20 Oct, yellow until Tue 3 Nov, then red
        val a = activity(14, createdAt = at(10, 7))
        assertEquals(PENDING, a.status(at(10, 20, 23, 59), tz))
        assertEquals(LATE, a.status(at(10, 21, 0, 1), tz))
        assertEquals(LATE, a.status(at(11, 3, 23, 59), tz))
        assertEquals(MISSED, a.status(at(11, 4, 0, 1), tz))
    }

    @Test
    fun changingPeriod_recalculatesFromLastCompletion() {
        val weekly = activity(7, createdAt = at(10, 7), lastCompletedAt = at(10, 8))
        assertEquals(COMPLETED, weekly.status(at(10, 11), tz))
        // Daily: done Oct 8, Oct 9 neutral, Oct 10 yellow, Oct 11 red
        assertEquals(MISSED, weekly.copy(periodDays = 1).status(at(10, 11), tz))
    }

    @Test
    fun daysLeft_countsTodayUntilTheNextChange() {
        // Created Wed 7 Oct: the neutral week is Wed 7 - Tue 13
        val weekly = activity(7, createdAt = at(10, 7))
        assertEquals(7, weekly.daysLeftInPeriod(at(10, 7, 12, 1), tz))
        assertEquals(6, weekly.daysLeftInPeriod(at(10, 8), tz))
        assertEquals(1, weekly.daysLeftInPeriod(at(10, 13, 23), tz)) // last day
        assertEquals(7, weekly.daysLeftInPeriod(at(10, 14, 0, 1), tz)) // the yellow week starts
        assertEquals(1, activity(1, createdAt = at(10, 7)).daysLeftInPeriod(at(10, 9), tz))

        // Done on Thu 8 Oct: six more days after the 9th until it's due again
        val done = weekly.copy(lastCompletedAt = at(10, 8))
        assertEquals(6, done.daysLeftInPeriod(at(10, 9), tz))
        assertEquals(1, done.daysLeftInPeriod(at(10, 14), tz))
    }

    @Test
    fun sortedByUrgency_statusThenShorterPeriodThenOriginalOrder() {
        val now = at(10, 20)
        val weeklyPending = activity(7, createdAt = at(10, 19)).copy(name = "weeklyPending")
        val dailyPending = activity(1, createdAt = at(10, 20)).copy(name = "dailyPending")
        // Completed 1 Oct: due again from the 8th, yellow from the 15th
        val weeklyLate = activity(7, createdAt = at(9, 28), lastCompletedAt = at(10, 1)).copy(name = "weeklyLate")
        val threeDayDone = activity(3, createdAt = at(10, 20), lastCompletedAt = at(10, 20)).copy(name = "threeDayDone")
        val dailyDone = activity(1, createdAt = at(10, 20), lastCompletedAt = at(10, 20)).copy(name = "dailyDone")
        val weeklyPending2 = activity(7, createdAt = at(10, 19)).copy(name = "weeklyPending2")

        val sorted = listOf(weeklyPending, dailyPending, weeklyLate, threeDayDone, dailyDone, weeklyPending2)
            .sortedByUrgency(now, tz)

        assertEquals(
            listOf("weeklyLate", "dailyPending", "weeklyPending", "weeklyPending2", "dailyDone", "threeDayDone"),
            sorted.map { it.first.name }
        )
    }

    @Test
    fun resetValues_makeActivityNeutral() {
        val now = at(10, 20)
        // Completed 20 Sep: red from 11 Oct
        val missed = activity(7, createdAt = at(9, 20), lastCompletedAt = at(9, 20))
        assertEquals(MISSED, missed.status(now, tz))
        // Same values the "reset all" query writes
        val reset = missed.copy(createdAt = now, lastCompletedAt = 0L, previousCompletedAt = 0L)
        assertEquals(PENDING, reset.status(now, tz))
        assertEquals(7, reset.daysLeftInPeriod(now, tz))
    }

    @Test
    fun startOfCurrentWeek_isMondayMidnight() {
        assertEquals(at(10, 5, 0), startOfCurrentWeekMillis(at(10, 11, 18), tz))
        assertEquals(at(10, 12, 0), startOfCurrentWeekMillis(at(10, 12, 0, 1), tz))
    }

    @Test
    fun periodNamesAndLabels() {
        assertEquals("1 day", periodName(1))
        assertEquals("3 days", periodName(3))
        assertEquals("1 week", periodName(7))
        assertEquals("2 weeks", periodName(14))
        assertEquals("Every day", periodLabel(1))
        assertEquals("Every 5 days", periodLabel(5))
        assertEquals("Every week", periodLabel(7))
        assertEquals("Every 3 weeks", periodLabel(21))
    }
}
