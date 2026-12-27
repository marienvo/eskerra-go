package com.eskerra.go.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.todayhub.WeekLineAnchor
import com.eskerra.go.feature.search.SearchScreen
import com.eskerra.go.feature.search.SearchViewModel

@Composable
internal fun AppSearchRoute(noteOpener: NoteOpener, searchViewModel: SearchViewModel) {
    val scope = rememberCoroutineScope()
    val query by searchViewModel.query.collectAsState()
    val state by searchViewModel.uiState.collectAsState()

    SearchScreen(
        state = state,
        query = query,
        onOpenNote = { noteId: NoteId, snippet: String? ->
            noteOpener.open(scope, noteId, snippet?.let { WeekLineAnchor.Text(it) })
        },
        onRetryIndex = searchViewModel::retryIndex
    )
}
