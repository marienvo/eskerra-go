package com.eskerra.go.feature.inbox

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.eskerra.go.app.HideShellTitle
import com.eskerra.go.app.LocalShellChromeInsets
import com.eskerra.go.app.ShellChromeCenterFromStatusBar
import com.eskerra.go.app.ShellTopScrimFeather
import com.eskerra.go.app.ShellTopScrimReveal
import com.eskerra.go.app.scrolledFromTopPx
import com.eskerra.go.core.inbox.InboxEntry
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.feature.todayhub.HubHighlight
import com.eskerra.go.feature.todayhub.TodayHubUiState
import com.eskerra.go.feature.todayhub.WeekReveal
import com.eskerra.go.feature.todayhub.WeekRevealEffect
import com.eskerra.go.feature.todayhub.WorkspaceHeaderSpace
import com.eskerra.go.feature.todayhub.rememberHomeListState
import com.eskerra.go.ui.DatedFolderLinks
import com.eskerra.go.ui.DelayedProgressIndicator
import com.eskerra.go.ui.selection.NoteSelectionContainer
import java.time.LocalDate
import kotlinx.coroutines.delay

private const val MAX_BLANK_HOME_MS = 400L

/** Fixed height for the shared top row so switching in/out of selection never shifts the list. */
internal val InboxTopBarHeight = 56.dp

/**
 * Stateless home screen: inbox list (or empty/error) with Today Hub below.
 * Receives UI state and callbacks only; it knows nothing about where data comes from.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxScreen(
    state: InboxUiState,
    todayHubState: TodayHubUiState,
    selectedNoteIds: Set<NoteId>,
    isDeleting: Boolean,
    deleteError: String?,
    isSyncing: Boolean = false,
    onPullToRefreshSync: () -> Unit = {},
    onRetry: () -> Unit,
    onNoteClick: (NoteId) -> Unit,
    onEntryClick: (InboxEntry) -> Unit = { onNoteClick(it.noteId) },
    weekReveal: WeekReveal? = null,
    onWeekRevealed: (Long) -> Unit = {},
    hubHighlight: HubHighlight? = null,
    onAvatarClick: (NoteId) -> Unit,
    onClearSelection: () -> Unit,
    onDeleteSelected: () -> Unit,
    onSnoozeSelected: (LocalDate) -> Unit = {},
    moveTargets: List<InboxMoveTarget> = emptyList(),
    onMoveSelected: (String) -> Unit = {},
    done: InboxDoneState = InboxDoneState(),
    doneActions: InboxDoneActions = InboxDoneActions(),
    scrollToTopSignal: Int = 0,
    modifier: Modifier = Modifier,
    todayHubItems: LazyListScope.() -> Unit = {}
) {
    val selectedCount = selectedNoteIds.size + done.selected.size
    val hasSelection = selectedCount > 0
    val busy = isDeleting || done.isMarking
    val listState = rememberHomeListState(todayHubState)
    val pullRefreshState = rememberPullToRefreshState()
    val chrome = LocalShellChromeInsets.current
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // Aligns the hub header's vertical center with the floating hamburger's center line.
    val headerTopPadding = statusBarTop + ShellChromeCenterFromStatusBar - InboxTopBarHeight / 2

    val revealed = homeRevealed(
        ready = state !is InboxUiState.Loading && todayHubState !is TodayHubUiState.Loading
    )

    // Home re-selection from a drill-down bumps the signal; jump the list back to the top.
    LaunchedEffect(scrollToTopSignal) {
        if (scrollToTopSignal > 0) {
            listState.animateScrollToItem(0)
        }
    }

    if (hubHighlight != null) {
        WeekRevealEffect(
            reveal = weekReveal?.takeIf { revealed },
            state = todayHubState,
            listState = listState,
            highlight = hubHighlight,
            // Below the scrim's fade, which is at its longest there.
            topInset = chrome.top + ShellTopScrimFeather - headerTopPadding,
            onRevealed = onWeekRevealed
        )
    }

    ShellTopScrimReveal { listState.scrolledFromTopPx() }

    if (hasSelection) HideShellTitle()

    PullToRefreshBox(
        isRefreshing = isSyncing,
        onRefresh = onPullToRefreshSync,
        state = pullRefreshState,
        modifier = modifier.fillMaxSize(),
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = pullRefreshState,
                isRefreshing = isSyncing,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = chrome.top)
            )
        }
    ) {
        NoteSelectionContainer {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                // No side padding: row dividers run edge to edge, each item insets its own content.
                contentPadding = PaddingValues(top = headerTopPadding, bottom = chrome.bottom)
            ) {
                if (!revealed) return@LazyColumn
                controlItem {
                    if (hasSelection) {
                        InboxSelectionBar(
                            selectedCount = selectedCount,
                            isBusy = busy,
                            canRemove = done.selected.isEmpty(),
                            canMarkDone = selectedNoteIds.isEmpty(),
                            onClearSelection = {
                                onClearSelection()
                                doneActions.onClear()
                            },
                            onDeleteSelected = onDeleteSelected,
                            onSnoozeSelected = onSnoozeSelected,
                            moveTargets = moveTargets,
                            onMoveSelected = onMoveSelected,
                            onMarkDone = {
                                doneActions.onMarkDone(
                                    (state as? InboxUiState.Content)?.entries.orEmpty()
                                )
                            }
                        )
                    } else {
                        WorkspaceHeaderSpace()
                    }
                }

                val datedLinks = (todayHubState as? TodayHubUiState.Content)?.datedLinks.orEmpty()
                if (!hasSelection && datedLinks.isNotEmpty()) {
                    controlItem {
                        Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                            DatedFolderLinks(datedLinks, current = null, onOpen = onNoteClick)
                        }
                    }
                }

                (deleteError ?: done.error)?.let { message ->
                    controlItem {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }

                when (state) {
                    InboxUiState.Loading -> {
                        controlItem {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                DelayedProgressIndicator()
                            }
                        }
                    }
                    is InboxUiState.Error -> {
                        controlItem {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 16.dp, horizontal = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = state.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Button(
                                    onClick = onRetry,
                                    modifier = Modifier.padding(top = 12.dp)
                                ) {
                                    Text("Retry")
                                }
                            }
                        }
                    }
                    InboxUiState.Empty -> {
                        controlItem {
                            Text(
                                text = "No inbox notes yet. Tap + to add one.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp, bottom = 12.dp, start = 16.dp, end = 16.dp)
                            )
                        }
                    }
                    is InboxUiState.Content -> {
                        controlItems(state.entries) { entry ->
                            val id = entry.noteId
                            InboxRow(
                                entry = entry,
                                isSelected = if (entry is InboxEntry.Note) {
                                    id in selectedNoteIds
                                } else {
                                    entry.key in done.selected
                                },
                                enabled = !busy,
                                onTileClick = {
                                    if (entry is InboxEntry.Note) {
                                        onAvatarClick(id)
                                    } else {
                                        doneActions.onToggle(entry.key)
                                    }
                                },
                                onClick = { onEntryClick(entry) }
                            )
                        }
                    }
                }

                if (state !is InboxUiState.Loading || todayHubState is TodayHubUiState.Content) {
                    todayHubItems()
                }
            }
        }
    }
}

private fun LazyListScope.controlItem(content: @Composable () -> Unit) = item {
    DisableSelection(content)
}

private fun <T> LazyListScope.controlItems(list: List<T>, content: @Composable (T) -> Unit) =
    items(list) { DisableSelection { content(it) } }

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
