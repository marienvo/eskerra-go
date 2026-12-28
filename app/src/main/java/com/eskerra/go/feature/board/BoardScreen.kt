package com.eskerra.go.feature.board

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.eskerra.go.app.LocalShellChromeInsets
import com.eskerra.go.app.ShellEdgeScrimReveal
import com.eskerra.go.core.board.BoardNote
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.ui.DelayedProgressIndicator
import com.eskerra.go.ui.theme.EskerraChromeTokens

/** The Board itself: every card, in two columns. */
@Composable
fun BoardScreen(
    state: BoardUiState,
    onOpenNote: (NoteId) -> Unit,
    onRetry: () -> Unit,
    scrollToTopSignal: Int = 0
) {
    BoardCards(state, onRetry) { content ->
        BoardGrid(
            notes = content.notes,
            columns = 2,
            emptyText = "No notes in this Board yet.",
            onOpenNote = onOpenNote,
            scrollToTopSignal = scrollToTopSignal,
            header = if (content.orderUnreadable) {
                { UnreadableOrder() }
            } else {
                null
            }
        )
    }
}

/** The cards of a Board that were opened last, one below the other. */
@Composable
fun RecentScreen(
    state: BoardUiState,
    onOpenNote: (NoteId) -> Unit,
    onRetry: () -> Unit,
    scrollToTopSignal: Int = 0
) {
    BoardCards(state, onRetry) { content ->
        BoardGrid(
            notes = content.notes,
            columns = 1,
            emptyText = "Notes you open will appear here.",
            onOpenNote = onOpenNote,
            scrollToTopSignal = scrollToTopSignal,
            header = {
                Text(
                    text = "Recent",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(vertical = 4.dp).semantics { heading() }
                )
            }
        )
    }
}

@Composable
private fun BoardCards(
    state: BoardUiState,
    onRetry: () -> Unit,
    content: @Composable (BoardUiState.Content) -> Unit
) {
    when (state) {
        BoardUiState.Loading -> Centered { DelayedProgressIndicator() }
        BoardUiState.Missing -> Centered { Hint("This Board no longer exists.") }
        BoardUiState.Error -> Centered {
            Hint("Could not open this Board.")
            Button(onClick = onRetry) { Text("Retry") }
        }
        is BoardUiState.Content -> content(state)
    }
}

@Composable
private fun BoardGrid(
    notes: List<BoardNote>,
    columns: Int,
    emptyText: String,
    onOpenNote: (NoteId) -> Unit,
    scrollToTopSignal: Int,
    header: (@Composable () -> Unit)?
) {
    val chrome = LocalShellChromeInsets.current
    val gridState = rememberLazyStaggeredGridState()
    ShellEdgeScrimReveal(gridState)
    StayAtTopEffect(gridState, notes.firstOrNull()?.id)
    // Only a signal that arrives while the cards are shown scrolls; returning to them does not.
    var handledSignal by remember { mutableIntStateOf(scrollToTopSignal) }
    LaunchedEffect(scrollToTopSignal) {
        if (scrollToTopSignal != handledSignal) {
            handledSignal = scrollToTopSignal
            gridState.animateScrollToItem(0)
        }
    }
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(columns),
        modifier = Modifier.fillMaxSize(),
        state = gridState,
        contentPadding = PaddingValues(
            start = 16.dp,
            top = chrome.top + 8.dp,
            end = 16.dp,
            bottom = chrome.bottom + 16.dp
        ),
        verticalItemSpacing = 10.dp,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (header != null) {
            item(key = "header", span = StaggeredGridItemSpan.FullLine) { header() }
        }
        if (notes.isEmpty()) {
            item(key = "empty", span = StaggeredGridItemSpan.FullLine) { Hint(emptyText) }
        }
        // Prefixed: a note id must never equal one of the keys above.
        items(notes, key = { "note:${it.id.value}" }) { note ->
            BoardCard(note, onClick = { onOpenNote(note.id) }, modifier = Modifier.animateItem())
        }
    }
}

/** The grid holds on to its first card, which would leave a new one above it out of sight. */
@Composable
private fun StayAtTopEffect(gridState: LazyStaggeredGridState, first: NoteId?) {
    val shownFirst = remember { arrayOf(first) }
    if (first != shownFirst[0]) {
        val atTop = Snapshot.withoutReadObservation { !gridState.canScrollBackward }
        SideEffect {
            shownFirst[0] = first
            if (atTop) gridState.requestScrollToItem(0)
        }
    }
}

@Composable
private fun UnreadableOrder() {
    Text(
        text = "The custom order could not be read.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text = text,
        color = EskerraChromeTokens.Subtitle,
        modifier = Modifier.padding(vertical = 16.dp)
    )
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) { content() }
    }
}
