package com.eskerra.go.feature.todayhub

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.eskerra.go.app.LocalShellChromeInsets
import com.eskerra.go.app.ShellPullToRefresh
import com.eskerra.go.app.ShellReadingBottomSpace
import com.eskerra.go.app.ShellTopScrimFeather
import com.eskerra.go.app.ShellTopScrimReveal
import com.eskerra.go.app.scrolledFromTopPx
import com.eskerra.go.ui.selection.NoteSelectionContainer
import kotlinx.coroutines.delay

private const val MAX_BLANK_HOME_MS = 400L

/** The side margin of everything on Home. */
internal val HomeMargin = 24.dp

/**
 * Stateless Noteflow Home: what is in the inbox, and the Today Hub.
 * Receives UI state and callbacks only; it knows nothing about where data comes from.
 */
@Composable
fun NoteflowHomeScreen(
    todayHubState: TodayHubUiState,
    inboxReady: Boolean,
    inboxItems: LazyListScope.() -> Unit,
    isSyncing: Boolean,
    onPullToRefreshSync: () -> Unit,
    weekReveal: WeekReveal?,
    onWeekRevealed: (Long) -> Unit,
    hubHighlight: HubHighlight,
    scrollToTopSignal: Int = 0,
    modifier: Modifier = Modifier,
    todayHubItems: LazyListScope.() -> Unit = {}
) {
    val listState = rememberHomeListState(todayHubState)
    val chrome = LocalShellChromeInsets.current
    // Aligns the header's vertical center with the floating hamburger's center line.
    val headerTopPadding = workspaceHeaderTopPadding()
    val revealed = homeRevealed(
        ready = inboxReady && todayHubState !is TodayHubUiState.Loading
    )

    // Home re-selection from a drill-down bumps the signal; jump the list back to the top.
    LaunchedEffect(scrollToTopSignal) {
        if (scrollToTopSignal > 0) {
            listState.animateScrollToItem(0)
        }
    }

    WeekRevealEffect(
        reveal = weekReveal?.takeIf { revealed },
        state = todayHubState,
        listState = listState,
        highlight = hubHighlight,
        // Below the scrim's fade, which is at its longest there.
        topInset = chrome.top + ShellTopScrimFeather - headerTopPadding,
        onRevealed = onWeekRevealed
    )

    ShellTopScrimReveal { listState.scrolledFromTopPx() }

    ShellPullToRefresh(isSyncing, onPullToRefreshSync, modifier) {
        NoteSelectionContainer {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = headerTopPadding,
                    bottom = chrome.bottom + ShellReadingBottomSpace
                )
            ) {
                if (!revealed) return@LazyColumn
                item { DisableSelection { WorkspaceHeaderSpace() } }
                inboxItems()
                if (inboxReady || todayHubState is TodayHubUiState.Content) {
                    todayHubItems()
                }
            }
        }
    }
}

/**
 * On launch the inbox and the hub are read separately. Showing each as it arrives makes Home jump
 * around, so it stays blank until both are [ready], but never longer than [MAX_BLANK_HOME_MS].
 */
@Composable
private fun homeRevealed(ready: Boolean): Boolean {
    var revealed by remember { mutableStateOf(ready) }
    LaunchedEffect(ready) {
        if (!ready) delay(MAX_BLANK_HOME_MS)
        revealed = true
    }
    return revealed || ready
}
