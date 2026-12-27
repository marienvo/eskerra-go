package com.eskerra.go.ui

import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.delay

private const val PROGRESS_DELAY_MS = 300L

/** Whether [waiting] has lasted long enough to be worth announcing. */
@Composable
fun rememberLongWait(waiting: Boolean): Boolean {
    var long by remember(waiting) { mutableStateOf(false) }
    LaunchedEffect(waiting) {
        if (!waiting) return@LaunchedEffect
        delay(PROGRESS_DELAY_MS)
        long = true
    }
    return long
}

/** A spinner only for waits worth announcing, so a quick load does not flash one. */
@Composable
fun DelayedProgressIndicator(modifier: Modifier = Modifier) {
    if (rememberLongWait(waiting = true)) {
        CircularProgressIndicator(modifier = modifier)
    }
}
