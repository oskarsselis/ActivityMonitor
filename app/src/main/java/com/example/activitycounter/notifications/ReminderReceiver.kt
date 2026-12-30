package com.example.activitycounter.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

// Runs when the reminder alarm fires, and after a reboot, an app update or a clock or
// time zone change, which all clear or shift the alarm. Each case needs the same pass.
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                ReminderScheduler.sync(context)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
