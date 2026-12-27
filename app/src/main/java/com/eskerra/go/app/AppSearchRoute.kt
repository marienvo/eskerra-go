package com.eskerra.go.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.navigation.NavBackStackEntry
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.todayhub.WeekLineAnchor
import com.eskerra.go.feature.search.SearchScreen
import com.eskerra.go.feature.search.SearchViewModel

@Composable
internal fun AppSearchRoute(
    noteOpener: NoteOpener,
    searchViewModel: SearchViewModel,
    entry: NavBackStackEntry
) {
    val scope = rememberCoroutineScope()
    val routeQuery = remember(entry) {
        entry.arguments
            ?.getString(AppRoute.SEARCH_QUERY_ARG)
            ?.let(AppRoute::decodeSearchQuery)
            .orEmpty()
    }
    LaunchedEffect(routeQuery) {
        if (routeQuery.isNotBlank()) {
            searchViewModel.applyRouteQuery(routeQuery)
        }
    }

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
