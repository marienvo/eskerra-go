package com.eskerra.go.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.lifecycle.viewmodel.compose.viewModel
import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.feature.board.BoardScreen
import com.eskerra.go.feature.board.BoardViewModel
import kotlinx.coroutines.flow.emptyFlow

/** Home while a Board is the active workspace. */
@Composable
internal fun AppBoardHome(ctx: AppNavGraphContext, ref: BoardRef) {
    val useCases = LocalBoardUseCases.current
    val viewModel: BoardViewModel = viewModel(
        key = "board:${ctx.currentConfig.syncViewModelKey()}:${ref.directory}",
        factory = BoardViewModel.factory {
            useCases?.load?.invoke(ctx.currentConfig, ctx.filesDir, ref) ?: emptyFlow()
        }
    )
    LaunchedEffect(viewModel, ctx.inboxRefreshSignal) {
        viewModel.onRefreshSignal(ctx.inboxRefreshSignal)
    }
    val state by viewModel.uiState.collectAsState()
    val query by viewModel.query.collectAsState()
    ctx.noteOpener.ReturnBackHandler()
    // Each Board keeps its own scroll position.
    rememberSaveableStateHolder().SaveableStateProvider(ref.directory) {
        BoardScreen(
            state = state,
            query = query,
            onQueryChange = viewModel::onQueryChange,
            onSortChange = viewModel::onSortChange,
            onOpenNote = { ctx.noteOpener.open(ctx.scope, it) },
            onRetry = viewModel::reload,
            scrollToTopSignal = ctx.homeSignals.boardToTop
        )
    }
}
