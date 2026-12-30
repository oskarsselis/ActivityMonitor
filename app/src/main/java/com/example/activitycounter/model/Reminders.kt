package com.example.activitycounter.model

import java.util.TimeZone

enum class ReminderKind { TASK_DUE, ACTIVITY_TURNS_RED }

data class Reminder(
    val kind: ReminderKind,
    val itemId: Int,
    // The task's title or the activity's name
    val title: String,
    // When to notify
    val at: Long,
    // From this moment on the reminder is pointless and is dropped (null = never)
    val expiresAt: Long? = null
) {
    // Identifies the item. Together with [at] it identifies one occurrence, so each is sent once.
    val key: String get() = "${kind.name}:$itemId"
}

// Every reminder the current data calls for, whether in the past or the future:
// open tasks at their due time, and activities on the last day before they turn red
fun plannedReminders(
    tasks: List<TaskItem>,
    activities: List<ActivityItem>,
    tz: TimeZone = TimeZone.getDefault()
): List<Reminder> {
    val taskReminders = tasks.mapNotNull { task ->
        val dueAt = task.dueAt
        if (task.isDone || dueAt == null) null
        else Reminder(ReminderKind.TASK_DUE, task.id, task.title, at = dueAt)
    }
    val activityReminders = activities.map { activity ->
        Reminder(
            kind = ReminderKind.ACTIVITY_TURNS_RED,
            itemId = activity.id,
            title = activity.name,
            at = activity.redWarningAt(tz),
            expiresAt = activity.turnsRedAt(tz)
        )
    }
    return taskReminders + activityReminders
}

data class ReminderPlan(
    // To notify right now
    val dueNow: List<Reminder>,
    // When the next reminder comes up, if any
    val nextAt: Long?
)

// [handled] maps a reminder's key to the [Reminder.at] that was already notified (or skipped)
fun planReminders(planned: List<Reminder>, handled: Map<String, Long>, now: Long): ReminderPlan {
    val pending = planned.filter { handled[it.key] != it.at }
    return ReminderPlan(
        dueNow = pending.filter { it.at <= now && (it.expiresAt == null || now < it.expiresAt) },
        nextAt = pending.filter { it.at > now }.minOfOrNull { it.at }
    )
}
