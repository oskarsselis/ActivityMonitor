package com.example.activitycounter.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class AppSettings private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _notificationsEnabled = MutableStateFlow(prefs.getBoolean(KEY_NOTIFICATIONS, false))
    val notificationsEnabled: StateFlow<Boolean> = _notificationsEnabled

    fun setNotificationsEnabled(enabled: Boolean) {
        if (enabled && !_notificationsEnabled.value) skipPastRemindersOnce()
        prefs.edit().putBoolean(KEY_NOTIFICATIONS, enabled).apply()
        _notificationsEnabled.value = enabled
    }

    // Reminders that came up while notifications were off are skipped, rather than all
    // arriving at once when notifications come back on
    fun skipPastRemindersOnce() {
        prefs.edit().putBoolean(KEY_SKIP_PAST, true).apply()
    }

    fun consumeSkipPastReminders(): Boolean {
        val skip = prefs.getBoolean(KEY_SKIP_PAST, false)
        if (skip) prefs.edit().putBoolean(KEY_SKIP_PAST, false).apply()
        return skip
    }

    companion object {
        private const val KEY_NOTIFICATIONS = "notifications_enabled"
        private const val KEY_SKIP_PAST = "skip_past_reminders"

        @Volatile
        private var INSTANCE: AppSettings? = null

        fun get(context: Context): AppSettings =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: AppSettings(context.applicationContext).also { INSTANCE = it }
            }
    }
}
