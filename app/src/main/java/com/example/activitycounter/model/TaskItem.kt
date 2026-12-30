package com.example.activitycounter.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.Calendar
import java.util.TimeZone

// A one-off task; it stays on the list until it's ticked off
@Entity(tableName = "tasks")
data class TaskItem(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val title: String,
    val isDone: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    // When the task was ticked off, 0 while it's open; orders the Completed section
    val completedAt: Long = 0L,
    // null = not in a group
    val groupId: Int? = null,
    // Optional due date and time; a notification is sent when it's reached
    val dueAt: Long? = null
)

// Material's date picker reports the chosen day as midnight UTC. These convert between that
// and a moment in the user's time zone.
fun localDayAsUtcMidnight(millis: Long, tz: TimeZone = TimeZone.getDefault()): Long {
    val local = Calendar.getInstance(tz).apply { timeInMillis = millis }
    return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH))
    }.timeInMillis
}

fun dueTimeOf(utcMidnight: Long, hour: Int, minute: Int, tz: TimeZone = TimeZone.getDefault()): Long {
    val day = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcMidnight }
    return Calendar.getInstance(tz).apply {
        clear()
        set(day.get(Calendar.YEAR), day.get(Calendar.MONTH), day.get(Calendar.DAY_OF_MONTH), hour, minute)
    }.timeInMillis
}

// Suggested due time for a task that has none yet: the next full hour
fun nextFullHour(now: Long, tz: TimeZone = TimeZone.getDefault()): Long =
    Calendar.getInstance(tz).apply {
        timeInMillis = now
        add(Calendar.HOUR_OF_DAY, 1)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

fun TaskItem.withDone(done: Boolean, now: Long): TaskItem =
    copy(isDone = done, completedAt = if (done) now else 0L)

// Open tasks newest first, and completed tasks most recently completed first
fun List<TaskItem>.splitByDone(): Pair<List<TaskItem>, List<TaskItem>> {
    val (done, open) = partition { it.isDone }
    return open.sortedWith(compareByDescending<TaskItem> { it.createdAt }.thenByDescending { it.id }) to
        done.sortedWith(compareByDescending<TaskItem> { it.completedAt }.thenByDescending { it.id })
}
