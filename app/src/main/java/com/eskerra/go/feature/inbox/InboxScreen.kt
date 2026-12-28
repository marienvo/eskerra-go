package com.eskerra.go.feature.inbox

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.eskerra.go.app.HideShellChrome
import com.eskerra.go.app.LocalShellChromeInsets
import com.eskerra.go.app.ShellEdgeScrimReveal
import com.eskerra.go.app.ShellPullToRefresh
import com.eskerra.go.core.inbox.InboxEntry
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.feature.todayhub.HomeMargin
import com.eskerra.go.feature.todayhub.WorkspaceHeaderSpace
import com.eskerra.go.feature.todayhub.workspaceHeaderTopPadding
import com.eskerra.go.ui.DelayedProgressIndicator
import java.time.LocalDate

/**
 * Stateless inbox page: the list, its empty and error states, and the selection bars.
 * Receives UI state and callbacks only; it knows nothing about where data comes from.
 */
@Composable
fun InboxScreen(
    state: InboxUiState,
    selectedNoteIds: Set<NoteId>,
    isDeleting: Boolean,
    deleteError: String?,
    isSyncing: Boolean = false,
    onPullToRefreshSync: () -> Unit = {},
    onRetry: () -> Unit,
    onEntryClick: (InboxEntry) -> Unit,
    onAvatarClick: (NoteId) -> Unit,
    onClearSelection: () -> Unit,
    onDeleteSelected: () -> Unit,
    onSnoozeSelected: (LocalDate) -> Unit = {},
    moveTargets: List<InboxMoveTarget> = emptyList(),
    onMoveSelected: (String) -> Unit = {},
    done: InboxDoneState = InboxDoneState(),
    doneActions: InboxDoneActions = InboxDoneActions(),
    scrollToTopSignal: Int = 0,
    modifier: Modifier = Modifier
) {
    val shown = (state as? InboxUiState.Content)?.entries.orEmpty()
    val selection = InboxSelection(shown, selectedNoteIds, done.selected)
    val busy = isDeleting || done.isMarking
    val error = deleteError ?: done.error
    val listState = rememberLazyListState()
    val chrome = LocalShellChromeInsets.current
    val headerTopPadding = workspaceHeaderTopPadding()
    val clear = {
        onClearSelection()
        doneActions.onClear()
    }

    // Fading in rewards clearing the last row; on opening, the empty page is just there.
    var hadRows by remember { mutableStateOf(false) }
    if (shown.isNotEmpty()) hadRows = true

    ShellEdgeScrimReveal(listState)

    // Only a signal that arrives while the page is shown scrolls.
    var handledSignal by remember { mutableIntStateOf(scrollToTopSignal) }
    LaunchedEffect(scrollToTopSignal) {
        if (scrollToTopSignal != handledSignal) {
            handledSignal = scrollToTopSignal
            listState.animateScrollToItem(0)
        }
    }

    HideShellChrome(selection.isActive)
    BackHandler(enabled = selection.isActive) { if (!busy) clear() }

    Box(modifier.fillMaxSize()) {
        ShellPullToRefresh(isSyncing, onPullToRefreshSync) {
            // Under the list, so a pull still reaches the list above it.
            if (state == InboxUiState.Empty) {
                InboxEmptyState(
                    fadeIn = hadRows,
                    modifier = Modifier.padding(top = chrome.top, bottom = chrome.bottom)
                )
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                // No side padding: a row's highlight runs edge to edge, each item insets itself.
                contentPadding = PaddingValues(top = headerTopPadding, bottom = chrome.bottom)
            ) {
                // Also while selecting: the rows must not move under the finger.
                item { WorkspaceHeaderSpace() }
                item { InboxHeading() }
                if (error != null && !selection.isActive) {
                    item { InboxError(error) }
                }
                when (state) {
                    InboxUiState.Loading -> item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            DelayedProgressIndicator()
                        }
                    }
                    is InboxUiState.Error -> item { InboxLoadFailed(state.message, onRetry) }
                    InboxUiState.Empty -> Unit
                    is InboxUiState.Content -> items(state.entries) { entry ->
                        InboxRow(
                            entry = entry,
                            isSelected = selection.isSelected(entry),
                            enabled = !busy,
                            selecting = selection.isActive,
                            selectable = selection.canSelect(entry),
                            onToggle = {
                                if (entry is InboxEntry.Note) {
                                    onAvatarClick(entry.noteId)
                                } else {
                                    doneActions.onToggle(entry.key)
                                }
                            },
                            onClick = { onEntryClick(entry) }
                        )
                    }
                }
            }
        }
        if (selection.isActive) {
            InboxSelectionTopBar(
                selectedCount = selection.count,
                enabled = !busy,
                onClose = clear,
                modifier = Modifier.align(Alignment.TopCenter)
            )
            InboxSelectionActionBar(
                selectedCount = selection.count,
                holdsNotes = selection.holdsNotes,
                isBusy = busy,
                error = error,
                onDelete = onDeleteSelected,
                onSnooze = onSnoozeSelected,
                moveTargets = moveTargets,
                onMove = onMoveSelected,
                onMarkDone = { doneActions.onMarkDone(shown) },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}

/** The page's name, above its rows. */
@Composable
private fun InboxHeading() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = HomeMargin),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = "Inbox",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() }
        )
    }
}

@Composable
private fun InboxError(message: String) {
    Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

@Composable
private fun InboxLoadFailed(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Button(onClick = onRetry, modifier = Modifier.padding(top = 12.dp)) {
            Text("Retry")
        }
    }
}
