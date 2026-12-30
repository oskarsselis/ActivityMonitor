package com.example.activitycounter

import android.app.Application
import com.example.activitycounter.data.ActivityDatabase
import com.example.activitycounter.data.AppSettings
import com.example.activitycounter.notifications.ReminderNotifier
import com.example.activitycounter.notifications.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch

class ActivityCounterApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        ReminderNotifier.createChannels(this)

        // Re-plan reminders whenever tasks, activities or the notification setting change,
        // so no screen has to remember to do it
        appScope.launch {
            val db = ActivityDatabase.getDatabase(this@ActivityCounterApp)
            combine(
                db.taskDao().getAllTasks(),
                db.activityDao().getAllActivities(),
                AppSettings.get(this@ActivityCounterApp).notificationsEnabled
            ) { _, _, _ -> }
                // One pass at a time, each run to the end; changes during a pass lead to one more
                .conflate()
                .collect { ReminderScheduler.sync(this@ActivityCounterApp) }
        }
    }
}
