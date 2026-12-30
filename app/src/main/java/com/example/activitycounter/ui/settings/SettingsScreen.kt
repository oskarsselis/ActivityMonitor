package com.example.activitycounter.ui.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.activitycounter.data.AppSettings
import com.example.activitycounter.model.RED_WARNING_HOUR
import com.example.activitycounter.notifications.ReminderNotifier

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val settings = remember { AppSettings.get(context) }
    val enabledInApp by settings.notificationsEnabled.collectAsState()
    var allowedByPhone by remember { mutableStateOf(ReminderNotifier.canNotify(context)) }
    // The user tried to switch notifications on, but only the phone's settings can allow them
    var wantsNotifications by rememberSaveable { mutableStateOf(false) }

    // Coming back from the phone's settings, where notifications may have been allowed or blocked
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        allowedByPhone = ReminderNotifier.canNotify(context)
        if (wantsNotifications && allowedByPhone) {
            settings.setNotificationsEnabled(true)
            wantsNotifications = false
        }
    }

    val permissionRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowedByPhone = ReminderNotifier.canNotify(context)
        if (granted && allowedByPhone) settings.setNotificationsEnabled(true) else wantsNotifications = true
    }

    fun setNotifications(on: Boolean) {
        when {
            !on -> {
                settings.setNotificationsEnabled(false)
                wantsNotifications = false
            }
            allowedByPhone -> settings.setNotificationsEnabled(true)
            needsNotificationPermission(context) -> permissionRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
            else -> wantsNotifications = true
        }
    }

    val notificationsOn = enabledInApp && allowedByPhone
    val blockedByPhone = !allowedByPhone && (enabledInApp || wantsNotifications)
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(title = { Text("Settings") }, scrollBehavior = scrollBehavior)
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(value = notificationsOn, role = Role.Switch, onValueChange = ::setNotifications)
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Notifications", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Get reminders on your phone:",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        BulletLine("when a task reaches its due date and time")
                        BulletLine("at $RED_WARNING_HOUR:00 on the last day to complete an overdue activity")
                    }
                    Spacer(Modifier.width(16.dp))
                    Switch(checked = notificationsOn, onCheckedChange = null)
                }
            }

            if (blockedByPhone) {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                ) {
                    Column(modifier = Modifier.padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp)) {
                        Text(
                            text = "Notifications are blocked for this app in the phone\u2019s settings. " +
                                "Allow them there to get reminders.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        TextButton(
                            onClick = { openNotificationSettings(context) },
                            modifier = Modifier.align(Alignment.End)
                        ) { Text("Open phone settings") }
                    }
                }
            }
        }
    }
}

// One point of a list; when the text wraps, its lines stay lined up next to the bullet
@Composable
private fun BulletLine(text: String) {
    Row {
        Text(
            text = "\u2022",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(16.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// From Android 13 the app has to ask before it may show notifications
private fun needsNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED

private fun openNotificationSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
    }
    context.startActivity(intent)
}
