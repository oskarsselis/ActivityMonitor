package com.example.activitycounter.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay

// The current time, refreshed every minute, for anything whose color or wording changes
// as time passes while the screen is open
@Composable
fun currentTimeByMinute(): State<Long> = produceState(System.currentTimeMillis()) {
    while (true) {
        delay(60_000)
        value = System.currentTimeMillis()
    }
}
