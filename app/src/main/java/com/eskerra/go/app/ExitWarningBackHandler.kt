package com.eskerra.go.app

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay

/** About as long as a short toast stays on screen. */
internal const val EXIT_CONFIRM_WINDOW_MS = 2_000L

/**
 * Warns on the Back that would leave the app, and lets a second Back within the window through.
 *
 * Compose it before any other back handler or NavHost: the latest one wins, so this one only
 * sees a Back that nothing else wants.
 */
@Composable
internal fun ExitWarningBackHandler() {
    val context = LocalContext.current
    var warned by remember { mutableStateOf(false) }
    BackHandler(enabled = !warned) {
        warned = true
        Toast.makeText(context, "Go back again to exit", Toast.LENGTH_SHORT).show()
    }
    LaunchedEffect(warned) {
        if (warned) {
            delay(EXIT_CONFIRM_WINDOW_MS)
            warned = false
        }
    }
}
