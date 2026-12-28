package com.eskerra.go.app

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Vertical space reserved for floating shell chrome. */
internal val ShellTopChromeHeight = 56.dp
internal val ShellNewNoteInputHeight = 88.dp

/** Room to rest below the last line of a Noteflow or a note, above the floating chrome. */
internal val ShellReadingBottomSpace = 32.dp

/** Top padding applied to every floating chrome button below the status bar. */
internal val ShellChromeButtonTop = 9.dp

/** Vertical center line of the floating chrome buttons, measured from the status bar's bottom edge. */
internal val ShellChromeCenterFromStatusBar = ShellChromeButtonTop + ShellChromeButtonSize / 2

private val ShellHorizontalContentPadding = 16.dp

data class ShellChromeInsets(val top: Dp, val bottom: Dp) {
    fun asPaddingValues(): PaddingValues = PaddingValues(top = top, bottom = bottom)

    companion object {
        val Zero = ShellChromeInsets(top = 0.dp, bottom = 0.dp)
    }
}

fun calculateShellChromeInsets(
    statusBarTop: Dp,
    navigationBarBottom: Dp,
    newNoteInputVisible: Boolean = false,
    bottomBarHeight: Dp = 0.dp
) = ShellChromeInsets(
    top = ShellTopChromeHeight + statusBarTop,
    bottom = navigationBarBottom + bottomBarHeight +
        if (newNoteInputVisible) ShellNewNoteInputHeight else 0.dp
)

@Composable
internal fun rememberShellChromeInsets(bottom: ShellBottom): ShellChromeInsets {
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navigationBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    return calculateShellChromeInsets(
        statusBarTop = statusBarTop,
        navigationBarBottom = navigationBarBottom,
        newNoteInputVisible = bottom.pill != ShellPillKind.None,
        bottomBarHeight = if (bottom.hasBar) shellBottomBarHeight() else 0.dp
    )
}

val LocalShellChromeInsets = compositionLocalOf { ShellChromeInsets.Zero }

@Composable
fun shellScrollContentPadding(): PaddingValues {
    val chrome = LocalShellChromeInsets.current
    return PaddingValues(
        start = ShellHorizontalContentPadding,
        top = chrome.top,
        end = ShellHorizontalContentPadding,
        bottom = chrome.bottom
    )
}
