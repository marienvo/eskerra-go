package com.eskerra.go.feature.todayhub

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.eskerra.go.app.LocalShellChromeInsets
import com.eskerra.go.app.ShellPullToRefresh
import com.eskerra.go.app.ShellTopScrimFeather
import com.eskerra.go.app.ShellTopScrimReveal
import com.eskerra.go.app.scrolledFromTopPx
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.ui.DatedFolderLinks
import com.eskerra.go.ui.selection.NoteSelectionContainer
import kotlinx.coroutines.delay

private const val MAX_BLANK_HOME_MS = 400L

/** The side margin of everything on Home. */
internal val HomeMargin = 24.dp

/**
 * Stateless Noteflow Home: the way into the inbox, the dated folders, and the Today Hub.
 * Receives UI state and callbacks only; it knows nothing about where data comes from.
 */
@Composable
fun NoteflowHomeScreen(
    todayHubState: TodayHubUiState,
    inboxReady: Boolean,
    inboxCount: Int?,
    onOpenInbox: () -> Unit,
    isSyncing: Boolean,
    onPullToRefreshSync: () -> Unit,
    onNoteClick: (NoteId) -> Unit,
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
                contentPadding = PaddingValues(top = headerTopPadding, bottom = chrome.bottom)
            ) {
                if (!revealed) return@LazyColumn
                item { DisableSelection { WorkspaceHeaderSpace() } }
                item { DisableSelection { InboxLine(inboxCount, onOpenInbox) } }
                val datedLinks = (todayHubState as? TodayHubUiState.Content)?.datedLinks.orEmpty()
                if (datedLinks.isNotEmpty()) {
                    item {
                        DisableSelection {
                            Box(Modifier.padding(horizontal = HomeMargin)) {
                                DatedFolderLinks(datedLinks, current = null, onOpen = onNoteClick)
                            }
                        }
                    }
                }
                if (inboxReady || todayHubState is TodayHubUiState.Content) {
                    todayHubItems()
                }
            }
        }
    }
}

/** The inbox in one line. It keeps its height whatever it counts, so nothing below it moves. */
@Composable
private fun InboxLine(count: Int?, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val strong = MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Open inbox", onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = HomeMargin),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Inbox",
            style = MaterialTheme.typography.titleMedium,
            color = if (count == 0) muted else strong
        )
        Spacer(Modifier.weight(1f))
        if (count != null && count > 0) {
            Text(text = "$count", style = MaterialTheme.typography.titleMedium, color = muted)
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = muted,
            modifier = Modifier.padding(start = 8.dp)
        )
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
