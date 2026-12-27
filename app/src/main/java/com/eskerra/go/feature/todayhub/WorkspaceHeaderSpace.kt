package com.eskerra.go.feature.todayhub

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.eskerra.go.app.ShellChromeCenterFromStatusBar
import com.eskerra.go.app.ShellTopChromeHeight

/** The room Home, the reader and the editor keep free under the shell's workspace title. */
@Composable
fun WorkspaceHeaderSpace() {
    Spacer(Modifier.fillMaxWidth().height(ShellTopChromeHeight))
}

/** Places the header's center on the floating buttons' center line. */
@Composable
fun workspaceHeaderTopPadding(): Dp =
    WindowInsets.statusBars.asPaddingValues().calculateTopPadding() +
        ShellChromeCenterFromStatusBar - ShellTopChromeHeight / 2
