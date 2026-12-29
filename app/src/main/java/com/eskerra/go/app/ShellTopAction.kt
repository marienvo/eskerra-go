package com.eskerra.go.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * The button opposite Back. The screen writes it while composing and the chrome, composed after it,
 * reads it: they appear in one frame, and the edge scrim does not dim the button.
 */
internal class ShellTopActions {
    data class Shown(val icon: ImageVector, val description: String, val key: Any)

    var shown by mutableStateOf<Shown?>(null)
        private set
    var onClick: () -> Unit = {}
        private set

    fun show(action: Shown, onClick: () -> Unit) {
        this.onClick = onClick
        shown = action
    }

    fun release(key: Any) {
        if (shown?.key == key) shown = null
    }
}

internal val LocalShellTopActions = compositionLocalOf { ShellTopActions() }

/** While composed, the screen has this button in its top right corner. */
@Composable
fun ShellTopAction(icon: ImageVector, description: String, onClick: () -> Unit) {
    val actions = LocalShellTopActions.current
    val key = remember { Any() }
    val current by rememberUpdatedState(onClick)
    actions.show(ShellTopActions.Shown(icon, description, key)) { current() }
    DisposableEffect(actions) {
        onDispose { actions.release(key) }
    }
}
