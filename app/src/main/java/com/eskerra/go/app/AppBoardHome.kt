package com.eskerra.go.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.viewmodel.compose.viewModel
import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.feature.board.BoardScreen
import com.eskerra.go.feature.board.BoardUiState
import com.eskerra.go.feature.board.BoardViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.emptyFlow

private const val BOARD_READY_TIMEOUT_MS = 400L

/** Home while a Board is the active workspace. */
@Composable
internal fun AppBoardHome(ctx: AppNavGraphContext, ref: BoardRef) {
    val useCases = LocalBoardUseCases.current
    val viewModel: BoardViewModel = viewModel(
        key = "board:${ctx.currentConfig.syncViewModelKey()}:${ref.directory}",
        factory = BoardViewModel.factory { awaitHistory ->
            useCases?.load?.invoke(ctx.currentConfig, ctx.filesDir, ref, awaitHistory)
                ?: emptyFlow()
        }
    )
    LaunchedEffect(viewModel, ctx.inboxRefreshSignal) {
        viewModel.onRefreshSignal(ctx.inboxRefreshSignal)
    }
    val state by viewModel.uiState.collectAsState()
    val query by viewModel.query.collectAsState()
    LaunchedEffect(viewModel, ctx.launchSettled) {
        if (ctx.launchSettled) {
            withFrameNanos { }
            viewModel.allowHistory()
        }
    }
    // Without a stored note registry the cards wait for a scan, and the scan waits for the launch
    // to settle: so this Home counts as ready after a moment, cards or not.
    val loading = state == BoardUiState.Loading
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(BOARD_READY_TIMEOUT_MS)
        waited = true
    }
    StartSurfaceReadyEffect(!loading || waited, ctx.onStartSurfaceReady)
    LaunchedEffect(state) {
        if (state == BoardUiState.Missing) ctx.onBoardMissing(ref)
    }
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
