package com.eskerra.go.app

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.flow.first

internal val NoInsets = WindowInsets(0, 0, 0, 0)

/**
 * Whether the keyboard on screen belongs to the pill, which then rides on top of it. One that the
 * note editor leaves behind closes over the pill; following it would throw the pill up and down.
 */
internal class PillKeyboard {
    var isOurs by mutableStateOf(false)
        private set
    private var focusedState by mutableStateOf(false)
    var focused: Boolean
        get() = focusedState
        set(value) {
            focusedState = value
            if (value) isOurs = true
        }

    fun onClosed() {
        if (!focused) isOurs = false
    }
}

@Composable
internal fun rememberPillKeyboard(): PillKeyboard {
    val keyboard = remember { PillKeyboard() }
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    LaunchedEffect(keyboard.focused) {
        if (keyboard.focused) return@LaunchedEffect
        // Without focus it is still ours on its way down.
        snapshotFlow { ime.getBottom(density) }.first { it == 0 }
        keyboard.onClosed()
    }
    return keyboard
}
