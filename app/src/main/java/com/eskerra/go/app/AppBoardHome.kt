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
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import com.eskerra.go.core.board.Board
import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.feature.board.BoardScreen
import com.eskerra.go.feature.board.BoardUiState
import com.eskerra.go.feature.board.BoardViewModel
import com.eskerra.go.feature.board.RecentScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf

private const val BOARD_READY_TIMEOUT_MS = 400L

/** Home while a Board is the active workspace. */
@Composable
internal fun AppBoardHome(ctx: AppNavGraphContext, ref: BoardRef) {
    val viewModel = boardViewModel(ctx, ref)
    BoardLoadEffects(ctx, viewModel)
    val state by viewModel.uiState.collectAsState()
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
            onOpenNote = { ctx.noteOpener.open(ctx.scope, it) },
            onRetry = viewModel::reload,
            scrollToTopSignal = ctx.homeSignals.boardToTop
        )
    }
}

/** The cards of the active Board that were opened last on this device. */
@Composable
internal fun AppRecentRoute(ctx: AppNavGraphContext, entry: NavBackStackEntry, ref: BoardRef) {
    val home = remember(entry) { ctx.navController.getBackStackEntry(AppRoute.HOME) }
    val viewModel = boardViewModel(ctx, ref, home)
    BoardLoadEffects(ctx, viewModel)
    val state by viewModel.recentState.collectAsState()
    LaunchedEffect(state) {
        if (state == BoardUiState.Missing) ctx.onBoardMissing(ref)
    }
    RecentScreen(
        state = state,
        onOpenNote = { ctx.noteOpener.open(ctx.scope, it) },
        onRetry = viewModel::reload,
        scrollToTopSignal = ctx.homeSignals.recentToTop
    )
}

/** Lives with Home, which is always there: Recent then finds the cards Home has read. */
@Composable
private fun boardViewModel(
    ctx: AppNavGraphContext,
    ref: BoardRef,
    owner: ViewModelStoreOwner = checkNotNull(LocalViewModelStoreOwner.current)
): BoardViewModel {
    val useCases = LocalBoardUseCases.current
    return viewModel(
        viewModelStoreOwner = owner,
        key = "board:${ctx.currentConfig.syncViewModelKey()}:${ref.directory}",
        factory = BoardViewModel.factory {
            BoardViewModel(
                load = ctx.boardLoad(useCases, ref),
                recent = useCases?.recents?.recent(ctx.currentConfig, ref.directory)
                    ?: flowOf(emptyList())
            )
        }
    )
}

private fun AppNavGraphContext.boardLoad(
    useCases: BoardUseCases?,
    ref: BoardRef
): (suspend () -> Unit) -> Flow<Board?> = { awaitHistory ->
    useCases?.load?.invoke(currentConfig, filesDir, ref, awaitHistory) ?: emptyFlow()
}

@Composable
private fun BoardLoadEffects(ctx: AppNavGraphContext, viewModel: BoardViewModel) {
    LaunchedEffect(viewModel, ctx.inboxRefreshSignal) {
        viewModel.onRefreshSignal(ctx.inboxRefreshSignal)
    }
    LaunchedEffect(viewModel, ctx.launchSettled) {
        if (ctx.launchSettled) {
            withFrameNanos { }
            viewModel.allowHistory()
        }
    }
}
