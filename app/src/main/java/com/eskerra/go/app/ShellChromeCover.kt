package com.eskerra.go.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/**
 * Lets a screen take the place of the shell's chrome, as an inbox selection does. The screen writes
 * this while composing and the chrome, composed after it, reads it: they change in one frame.
 */
internal class ShellChromeCover {
    private var covers by mutableStateOf(emptySet<Any>())
    val covered: Boolean get() = covers.isNotEmpty()

    fun set(key: Any, hidden: Boolean) {
        if (hidden != (key in covers)) covers = if (hidden) covers + key else covers - key
    }
}

internal val LocalShellChromeCover = compositionLocalOf { ShellChromeCover() }

/** While [hidden], the title, buttons, tab bar, compose pill and edge scrims are not drawn. */
@Composable
fun HideShellChrome(hidden: Boolean) {
    val cover = LocalShellChromeCover.current
    val key = remember { Any() }
    cover.set(key, hidden)
    DisposableEffect(cover) {
        onDispose { cover.set(key, false) }
    }
}
