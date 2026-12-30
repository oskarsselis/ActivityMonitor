package com.example.activitycounter

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.activitycounter.data.NotesViewModel
import com.example.activitycounter.notifications.ReminderScheduler
import com.example.activitycounter.ui.activities.ActivitiesScreen
import com.example.activitycounter.ui.notes.NoteEditorScreen
import com.example.activitycounter.ui.notes.NotesScreen
import com.example.activitycounter.ui.settings.SettingsScreen
import com.example.activitycounter.ui.tasks.TasksScreen
import com.example.activitycounter.ui.theme.ActivityCounterTheme

class MainActivity : ComponentActivity() {
    // The tab a tapped notification asks for, until it has been shown
    private var requestedTab by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) requestedTab = intent.getStringExtra(EXTRA_TAB)
        setContent {
            ActivityCounterTheme {
                App(requestedTab = requestedTab, onRequestedTabShown = { requestedTab = null })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        requestedTab = intent.getStringExtra(EXTRA_TAB)
    }

    override fun onStart() {
        super.onStart()
        // Catches up if a reminder was missed, or notifications were just allowed in the phone's settings
        ReminderScheduler.requestSync(this)
    }

    override fun onStop() {
        super.onStop()
        // Leaving the app: make sure the alarm matches what was just changed
        ReminderScheduler.requestSync(this)
    }

    companion object {
        // Set by a notification: the name of the tab to open
        const val EXTRA_TAB = "tab"
        const val TAB_ACTIVITIES = "ACTIVITIES"
        const val TAB_TASKS = "TASKS"
    }
}

// The names of ACTIVITIES and TASKS are used by notifications (MainActivity.TAB_*)
private enum class Tab(val label: String, val icon: ImageVector) {
    ACTIVITIES("Activities", Icons.Default.CheckCircle),
    NOTES("Notes", Icons.Default.Create),
    TASKS("Tasks", Icons.AutoMirrored.Filled.List),
    SETTINGS("Settings", Icons.Default.Settings)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun App(
    requestedTab: String? = null,
    onRequestedTabShown: () -> Unit = {},
    notesViewModel: NotesViewModel = viewModel()
) {
    var selectedTab by rememberSaveable { mutableStateOf(Tab.ACTIVITIES) }
    // Keeps each tab's scroll position and expanded sections while another tab is shown
    val tabStateHolder = rememberSaveableStateHolder()

    LaunchedEffect(requestedTab) {
        val tab = Tab.entries.firstOrNull { it.name == requestedTab } ?: return@LaunchedEffect
        notesViewModel.closeEditor()
        selectedTab = tab
        onRequestedTabShown()
    }

    Box {
        Scaffold(
            bottomBar = {
                NavigationBar {
                    Tab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = tab == selectedTab,
                            onClick = { selectedTab = tab },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            },
            // Each tab's own Scaffold handles the status bar
            contentWindowInsets = WindowInsets(0, 0, 0, 0)
        ) { padding ->
            Box(
                modifier = Modifier
                    .padding(padding)
                    .consumeWindowInsets(padding)
            ) {
                tabStateHolder.SaveableStateProvider(selectedTab.name) {
                    when (selectedTab) {
                        Tab.ACTIVITIES -> ActivitiesScreen()
                        Tab.NOTES -> NotesScreen(notesViewModel)
                        Tab.TASKS -> TasksScreen()
                        Tab.SETTINGS -> SettingsScreen()
                    }
                }
            }
        }

        // Shown over the tabs so the notes list keeps its scroll position
        notesViewModel.draft?.let { draft ->
            NoteEditorScreen(
                draft = draft,
                onChange = notesViewModel::updateDraft,
                onClose = notesViewModel::closeEditor,
                onDelete = notesViewModel::deleteDraft,
                onAppBackgrounded = notesViewModel::saveDraft
            )
        }
    }
}
