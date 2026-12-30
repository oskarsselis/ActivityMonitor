package com.example.activitycounter.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.activitycounter.data.ActivityDatabase
import com.example.activitycounter.data.AppSettings
import com.example.activitycounter.model.planReminders
import com.example.activitycounter.model.plannedReminders
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

object ReminderScheduler {
    private const val ACTION_REMINDER_ALARM = "com.example.activitycounter.REMINDER_ALARM"

    private val mutex = Mutex()

    // Outlives any screen, so a pass that has started is never cut short
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // Runs a pass in the background; for callers that don't need to wait for it
    fun requestSync(context: Context) {
        val appContext = context.applicationContext
        scope.launch { sync(appContext) }
    }

    // Sends every reminder that has come up and sets one alarm for the next one. It always works
    // from the current data, so it's safe to call at any time: when tasks, activities or the
    // setting change, when the alarm fires, after a reboot, and when the app is opened or left.
    suspend fun sync(context: Context) = mutex.withLock {
        val appContext = context.applicationContext
        val settings = AppSettings.get(appContext)
        if (!settings.notificationsEnabled.value) {
            setAlarm(appContext, null)
            return@withLock
        }
        if (!ReminderNotifier.canNotify(appContext)) {
            // Blocked in the phone's settings
            settings.skipPastRemindersOnce()
            setAlarm(appContext, null)
            return@withLock
        }

        val db = ActivityDatabase.getDatabase(appContext)
        val planned = plannedReminders(
            tasks = db.taskDao().getTasksNow(),
            activities = db.activityDao().getActivitiesNow()
        )
        val store = ReminderStore(appContext)
        val now = System.currentTimeMillis()
        if (settings.consumeSkipPastReminders()) store.markHandled(planned.filter { it.at <= now })

        val plan = planReminders(planned, store.handled(), now)
        // Shown before it's recorded: if the pass is interrupted in between, the reminder comes
        // again (replacing itself) rather than being lost
        plan.dueNow.forEach { ReminderNotifier.show(appContext, it) }
        store.markHandled(plan.dueNow)
        setAlarm(appContext, plan.nextAt)
    }

    private fun setAlarm(context: Context, at: Long?) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val alarm = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, ReminderReceiver::class.java).setAction(ACTION_REMINDER_ALARM),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (at == null) {
            alarmManager.cancel(alarm)
            return
        }
        // Exact, so a due time is hit to the minute even when the phone is idle.
        // If the system doesn't allow exact alarms, the reminder can arrive a little late.
        val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        try {
            if (exactAllowed) alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
            else alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
        } catch (e: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
        }
    }
}
