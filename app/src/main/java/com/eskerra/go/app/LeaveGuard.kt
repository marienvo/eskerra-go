package com.eskerra.go.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState

/** Lets the screen on display hold up a way out, as the editor does to ask about unsaved text. */
internal class LeaveGuard {
    private var holder: Pair<Any, (() -> Unit) -> Unit>? = null

    /** Runs [proceed] now, or hands it to the screen, which runs it later or never. */
    fun leave(proceed: () -> Unit) {
        val hold = holder?.second
        if (hold == null) proceed() else hold(proceed)
    }

    fun hold(key: Any, onLeave: (() -> Unit) -> Unit) {
        holder = key to onLeave
    }

    fun release(key: Any) {
        if (holder?.first == key) holder = null
    }
}

internal val LocalLeaveGuard = compositionLocalOf { LeaveGuard() }

/** While composed, every way out through the shell's title goes to [onLeave] first. */
@Composable
fun HoldLeaving(onLeave: (proceed: () -> Unit) -> Unit) {
    val guard = LocalLeaveGuard.current
    val current by rememberUpdatedState(onLeave)
    DisposableEffect(guard) {
        val key = Any()
        guard.hold(key) { current(it) }
        onDispose { guard.release(key) }
    }
}
