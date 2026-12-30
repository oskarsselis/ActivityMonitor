package com.example.activitycounter.notifications

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.activitycounter.MainActivity
import com.example.activitycounter.R
import com.example.activitycounter.model.Reminder
import com.example.activitycounter.model.ReminderKind

object ReminderNotifier {
    private const val CHANNEL_TASKS = "task_reminders"
    private const val CHANNEL_ACTIVITIES = "activity_warnings"

    // Two channels, so each kind can be tuned or muted separately in the phone's settings
    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_TASKS, "Task reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "When a task reaches its due date"
            }
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ACTIVITIES, "Activity warnings", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "On the last day to complete an overdue activity"
            }
        )
    }

    // False while the notification permission is missing or the app's notifications are blocked
    fun canNotify(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

    @SuppressLint("MissingPermission") // callers check canNotify first
    fun show(context: Context, reminder: Reminder) {
        val (channel, text, tab) = when (reminder.kind) {
            ReminderKind.TASK_DUE -> Triple(CHANNEL_TASKS, "This task is due", MainActivity.TAB_TASKS)
            ReminderKind.ACTIVITY_TURNS_RED ->
                Triple(CHANNEL_ACTIVITIES, "Last day to complete this activity", MainActivity.TAB_ACTIVITIES)
        }
        val openApp = PendingIntent.getActivity(
            context,
            reminder.kind.ordinal,
            Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_TAB, tab)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(reminder.title)
            .setContentText(text)
            .setWhen(reminder.at)
            .setShowWhen(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(
                if (reminder.kind == ReminderKind.TASK_DUE) NotificationCompat.PRIORITY_HIGH
                else NotificationCompat.PRIORITY_DEFAULT
            )
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .build()
        // One notification per item, replaced if the same item is notified again
        NotificationManagerCompat.from(context).notify(reminder.kind.name, reminder.itemId, notification)
    }
}
