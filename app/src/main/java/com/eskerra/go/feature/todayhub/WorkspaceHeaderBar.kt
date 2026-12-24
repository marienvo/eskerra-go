package com.eskerra.go.feature.todayhub

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.eskerra.go.app.ShellChromeCenterFromStatusBar
import com.eskerra.go.app.ShellTopChromeHeight
import com.eskerra.go.core.model.NoteId

/** The app-wide header value and what tapping it does, provided once above the NavHost. */
data class NoteWorkspaceHeader(val header: WorkspaceHeader?, val onSelectHub: (NoteId) -> Unit)

val LocalNoteWorkspaceHeader = staticCompositionLocalOf {
    NoteWorkspaceHeader(header = null, onSelectHub = { })
}

/**
 * The workspace header as Home, the reader and the editor all draw it, between the floating
 * shell buttons. [clickable] is false where leaving the screen would drop unsaved work.
 */
@Composable
fun WorkspaceHeaderBar(clickable: Boolean = true) {
    val workspace = LocalNoteWorkspaceHeader.current
    TodayHubHeader(
        header = workspace.header,
        onSelectHub = workspace.onSelectHub.takeIf { clickable },
        modifier = Modifier
            .height(ShellTopChromeHeight)
            .padding(horizontal = 72.dp)
    )
}

/** Places the header's center on the floating buttons' center line. */
@Composable
fun workspaceHeaderTopPadding(): Dp =
    WindowInsets.statusBars.asPaddingValues().calculateTopPadding() +
        ShellChromeCenterFromStatusBar - ShellTopChromeHeight / 2
