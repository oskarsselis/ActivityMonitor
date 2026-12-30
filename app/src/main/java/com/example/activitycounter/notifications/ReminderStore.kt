package com.example.activitycounter.notifications

import android.content.Context
import com.example.activitycounter.model.Reminder

// Remembers which reminders were already sent (or skipped), so each one goes out only once
class ReminderStore(context: Context) {
    private val prefs = context.getSharedPreferences("handled_reminders", Context.MODE_PRIVATE)

    // Reminder key -> the reminder time that was handled
    fun handled(): Map<String, Long> =
        prefs.all.mapNotNull { (key, value) -> (value as? Long)?.let { key to it } }.toMap()

    fun markHandled(reminders: List<Reminder>) {
        if (reminders.isEmpty()) return
        val editor = prefs.edit()
        reminders.forEach { editor.putLong(it.key, it.at) }
        editor.apply()
    }
}
