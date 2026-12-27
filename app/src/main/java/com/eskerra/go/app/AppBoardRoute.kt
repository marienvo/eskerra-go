package com.eskerra.go.app

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.feature.board.BoardScreen
import com.eskerra.go.feature.board.BoardViewModel
import kotlinx.coroutines.flow.emptyFlow

internal fun NavGraphBuilder.boardDestination(ctx: AppNavGraphContext) {
    opaqueComposable(
        route = AppRoute.BOARD_PATTERN,
        arguments = listOf(navArgument(AppRoute.BOARD_ARG) { type = NavType.StringType })
    ) { entry ->
        // Navigation has already decoded the argument.
        val ref = BoardRef(entry.arguments?.getString(AppRoute.BOARD_ARG).orEmpty())
        val useCases = LocalBoardUseCases.current
        val viewModel: BoardViewModel = viewModel(
            key = "board:${ctx.currentConfig.syncViewModelKey()}",
            factory = BoardViewModel.factory {
                useCases?.load?.invoke(ctx.currentConfig, ctx.filesDir, ref) ?: emptyFlow()
            }
        )
        LaunchedEffect(viewModel, ctx.inboxRefreshSignal) {
            viewModel.onRefreshSignal(ctx.inboxRefreshSignal)
        }
        val state by viewModel.uiState.collectAsState()
        val query by viewModel.query.collectAsState()
        BoardScreen(
            name = ref.name,
            state = state,
            query = query,
            onQueryChange = viewModel::onQueryChange,
            onSortChange = viewModel::onSortChange,
            onOpenNote = { ctx.noteOpener.open(ctx.scope, it) },
            onRetry = viewModel::reload
        )
    }
}
