package com.eskerra.go.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/** Lets a screen take the place of the floating chrome, as an inbox selection does. */
internal class ShellChromeCover {
    private var covers by mutableIntStateOf(0)
    val covered: Boolean get() = covers > 0

    fun cover() {
        covers++
    }

    fun uncover() {
        covers--
    }
}

internal val LocalShellChromeCover = compositionLocalOf { ShellChromeCover() }

/** Hides the title, buttons, compose pill and edge scrims while this is composed. */
@Composable
fun HideShellChrome() {
    val cover = LocalShellChromeCover.current
    DisposableEffect(cover) {
        cover.cover()
        onDispose { cover.uncover() }
    }
}
