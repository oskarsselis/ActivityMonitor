package com.example.activitycounter.model

import java.util.Calendar
import java.util.TimeZone

// Declared in urgency order so the list can be sorted by status directly.
enum class ActivityStatus {
    MISSED,    // red: two or more periods passed without completion
    LATE,      // yellow: one period passed without completion
    PENDING,   // neutral: current period, not completed yet
    COMPLETED  // green: completed in the current period
}

val PERIOD_OPTIONS_DAYS = listOf(1, 2, 3, 4, 5, 6, 7, 14, 21, 28)

fun periodName(days: Int): String =
    if (days % 7 == 0) pluralize(days / 7, "week") else pluralize(days, "day")

fun periodLabel(days: Int): String {
    val (n, unit) = if (days % 7 == 0) days / 7 to "week" else days to "day"
    return if (n == 1) "Every $unit" else "Every $n ${unit}s"
}

private fun pluralize(n: Int, unit: String) = if (n == 1) "1 $unit" else "$n ${unit}s"

private const val DAY_MILLIS = 24 * 60 * 60 * 1000L

// Days since 1970-01-01 in the given time zone (DST-aware).
private fun epochDay(millis: Long, tz: TimeZone): Long =
    (millis + tz.getOffset(millis)).floorDiv(DAY_MILLIS)

private fun startOfDayMillis(epochDay: Long, tz: TimeZone): Long = timeOnDay(epochDay, hour = 0, tz)

// The given wall-clock hour on that day, also across daylight saving changes
private fun timeOnDay(epochDay: Long, hour: Int, tz: TimeZone): Long =
    Calendar.getInstance(tz).apply {
        clear()
        set(1970, Calendar.JANUARY, 1, hour, 0)
        add(Calendar.DAY_OF_YEAR, epochDay.toInt())
    }.timeInMillis

// 1970-01-01 was a Thursday, so +3 makes Monday = 0.
private fun mondayOf(epochDay: Long): Long = epochDay - (epochDay + 3).mod(7L)

// Only the database upgrade from the old counter still thinks in calendar weeks
fun startOfCurrentWeekMillis(now: Long, tz: TimeZone = TimeZone.getDefault()): Long =
    startOfDayMillis(mondayOf(epochDay(now, tz)), tz)

// The first day on which the activity is due again: the day it was created, or one period after
// the day it was last completed. Periods are counted from that day, so a weekly activity
// completed on a Thursday is done until the next Thursday, whatever day the week starts on.
// Days change at midnight.
private fun ActivityItem.dueFromDay(tz: TimeZone): Long =
    if (lastCompletedAt > 0L) epochDay(lastCompletedAt, tz) + periodDays else epochDay(createdAt, tz)

// Whole periods that have passed since it became due; negative while it's still done
private fun ActivityItem.periodsSinceDue(now: Long, tz: TimeZone): Long =
    (epochDay(now, tz) - dueFromDay(tz)).floorDiv(periodDays.toLong())

fun ActivityItem.status(now: Long, tz: TimeZone = TimeZone.getDefault()): ActivityStatus {
    val periods = periodsSinceDue(now, tz)
    return when {
        periods < 0L -> if (lastCompletedAt > 0L) ActivityStatus.COMPLETED else ActivityStatus.PENDING
        periods == 0L -> ActivityStatus.PENDING
        periods == 1L -> ActivityStatus.LATE
        else -> ActivityStatus.MISSED
    }
}

// First day on which the activity is red, unless it's completed before then
private fun ActivityItem.redDay(tz: TimeZone): Long = dueFromDay(tz) + 2 * periodDays

fun ActivityItem.turnsRedAt(tz: TimeZone = TimeZone.getDefault()): Long = startOfDayMillis(redDay(tz), tz)

const val RED_WARNING_HOUR = 9

// When to warn that it's about to turn red: in the morning of the last day before that
fun ActivityItem.redWarningAt(tz: TimeZone = TimeZone.getDefault()): Long =
    timeOnDay(redDay(tz) - 1, RED_WARNING_HOUR, tz)

// Days left before the status changes next, counting today (1 = today is the last day)
fun ActivityItem.daysLeftInPeriod(now: Long, tz: TimeZone = TimeZone.getDefault()): Int {
    val periods = periodsSinceDue(now, tz)
    // While it's done, the next change is the day it becomes due again
    val nextChangeDay = if (periods < 0L) dueFromDay(tz) else dueFromDay(tz) + (periods + 1) * periodDays
    return (nextChangeDay - epochDay(now, tz)).toInt()
}

// Most urgent first; within the same status, shorter periods first, then original order.
fun List<ActivityItem>.sortedByUrgency(
    now: Long,
    tz: TimeZone = TimeZone.getDefault()
): List<Pair<ActivityItem, ActivityStatus>> =
    map { it to it.status(now, tz) }
        .sortedWith(compareBy({ it.second }, { it.first.periodDays }))

// Completes the activity, which starts a new period from today, or undoes that if it's done.
fun ActivityItem.toggleCompleted(now: Long, tz: TimeZone = TimeZone.getDefault()): ActivityItem =
    if (status(now, tz) == ActivityStatus.COMPLETED) {
        copy(lastCompletedAt = previousCompletedAt)
    } else {
        copy(previousCompletedAt = lastCompletedAt, lastCompletedAt = now)
    }
