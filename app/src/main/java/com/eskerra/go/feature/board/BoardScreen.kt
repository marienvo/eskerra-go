package com.eskerra.go.feature.board

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.eskerra.go.app.LocalShellChromeInsets
import com.eskerra.go.app.ShellTopScrimReveal
import com.eskerra.go.app.scrolledFromTopPx
import com.eskerra.go.core.board.BoardSort
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.ui.DelayedProgressIndicator
import com.eskerra.go.ui.theme.EskerraChromeTokens

@Composable
fun BoardScreen(
    state: BoardUiState,
    query: String,
    onQueryChange: (String) -> Unit,
    onSortChange: (BoardSort) -> Unit,
    onOpenNote: (NoteId) -> Unit,
    onRetry: () -> Unit,
    scrollToTopSignal: Int = 0
) {
    when (state) {
        BoardUiState.Loading -> Centered { DelayedProgressIndicator() }
        BoardUiState.Missing -> Centered { Hint("This Board no longer exists.") }
        BoardUiState.Error -> Centered {
            Hint("Could not open this Board.")
            Button(onClick = onRetry) { Text("Retry") }
        }
        is BoardUiState.Content -> BoardGrid(
            state = state,
            query = query,
            onQueryChange = onQueryChange,
            onSortChange = onSortChange,
            onOpenNote = onOpenNote,
            scrollToTopSignal = scrollToTopSignal
        )
    }
}

@Composable
private fun BoardGrid(
    state: BoardUiState.Content,
    query: String,
    onQueryChange: (String) -> Unit,
    onSortChange: (BoardSort) -> Unit,
    onOpenNote: (NoteId) -> Unit,
    scrollToTopSignal: Int
) {
    val chrome = LocalShellChromeInsets.current
    val gridState = rememberLazyStaggeredGridState()
    ShellTopScrimReveal { gridState.scrolledFromTopPx() }
    // Only a signal that arrives while the Board is shown scrolls; returning to it does not.
    var handledSignal by remember { mutableIntStateOf(scrollToTopSignal) }
    LaunchedEffect(scrollToTopSignal) {
        if (scrollToTopSignal != handledSignal) {
            handledSignal = scrollToTopSignal
            gridState.animateScrollToItem(0)
        }
    }
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(2),
        modifier = Modifier.fillMaxSize().imePadding(),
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
        item(key = "header", span = StaggeredGridItemSpan.FullLine) {
            BoardHeader(state, query, onQueryChange, onSortChange)
        }
        if (state.notes.isEmpty()) {
            item(key = "empty", span = StaggeredGridItemSpan.FullLine) {
                Hint(
                    if (state.noteCount == 0) {
                        "No notes in this Board yet."
                    } else {
                        "No notes matching “${query.trim()}”"
                    }
                )
            }
        }
        // Prefixed: a note id must never equal one of the keys above.
        items(state.notes, key = { "note:${it.id.value}" }) { note ->
            BoardCard(note, onClick = { onOpenNote(note.id) }, modifier = Modifier.animateItem())
        }
    }
}

@Composable
private fun BoardHeader(
    state: BoardUiState.Content,
    query: String,
    onQueryChange: (String) -> Unit,
    onSortChange: (BoardSort) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = if (state.noteCount == 1) "1 note" else "${state.noteCount} notes",
            style = MaterialTheme.typography.bodySmall,
            color = EskerraChromeTokens.Subtitle
        )
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Search this Board") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = if (query.isEmpty()) {
                null
            } else {
                {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Filled.Close, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BoardSort.entries
                .filter { it != BoardSort.CUSTOM || state.hasCustomOrder }
                .forEach { sort ->
                    FilterChip(
                        selected = sort == state.sort,
                        onClick = { onSortChange(sort) },
                        label = { Text(sort.label()) }
                    )
                }
        }
        if (state.orderUnreadable) {
            Text(
                text = "The custom order could not be read.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

private fun BoardSort.label(): String = when (this) {
    BoardSort.CUSTOM -> "Custom"
    BoardSort.TITLE -> "Title"
    BoardSort.MODIFIED -> "Modified"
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
