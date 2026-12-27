package com.eskerra.go.feature.inbox

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.eskerra.go.app.HideShellTitle
import com.eskerra.go.app.LocalShellChromeInsets
import com.eskerra.go.app.ShellPullToRefresh
import com.eskerra.go.app.ShellTopScrimReveal
import com.eskerra.go.app.scrolledFromTopPx
import com.eskerra.go.core.inbox.InboxEntry
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.feature.todayhub.WorkspaceHeaderSpace
import com.eskerra.go.feature.todayhub.workspaceHeaderTopPadding
import com.eskerra.go.ui.DelayedProgressIndicator
import java.time.LocalDate

/** Fixed height for the shared top row so switching in/out of selection never shifts the list. */
internal val InboxTopBarHeight = 56.dp

/**
 * Stateless inbox page: the list, its empty and error states, and the selection bar.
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
    modifier: Modifier = Modifier
) {
    val selectedCount = selectedNoteIds.size + done.selected.size
    val hasSelection = selectedCount > 0
    val busy = isDeleting || done.isMarking
    val listState = rememberLazyListState()
    val chrome = LocalShellChromeInsets.current
    val headerTopPadding = workspaceHeaderTopPadding()

    ShellTopScrimReveal { listState.scrolledFromTopPx() }

    if (hasSelection) HideShellTitle()

    ShellPullToRefresh(isSyncing, onPullToRefreshSync, modifier) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            // No side padding: row dividers run edge to edge, each item insets its own content.
            contentPadding = PaddingValues(top = headerTopPadding, bottom = chrome.bottom)
        ) {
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
        }
    }
}

private fun LazyListScope.controlItem(content: @Composable () -> Unit) = item {
    DisableSelection(content)
}

private fun <T> LazyListScope.controlItems(list: List<T>, content: @Composable (T) -> Unit) =
    items(list) { DisableSelection { content(it) } }
