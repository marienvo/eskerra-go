package com.eskerra.go.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.workspace.WorkspaceEntry
import com.eskerra.go.core.workspace.WorkspaceOrder
import com.eskerra.go.core.workspace.WorkspaceRef
import com.eskerra.go.feature.todayhub.TodayHubUiState
import com.eskerra.go.feature.todayhub.TodayHubViewModel
import com.eskerra.go.feature.todayhub.WorkspaceHeader
import com.eskerra.go.feature.workspace.ActiveWorkspace
import com.eskerra.go.feature.workspace.ActiveWorkspaceViewModel

/** One-off requests from the shell to the screens: go back to the start, or make room. */
internal class HomeSignals {
    var noteflowReselect by mutableIntStateOf(0)
    var boardToTop by mutableIntStateOf(0)

    /** A share filled the compose pill, which a selection would keep out of sight. */
    var shareArrived by mutableIntStateOf(0)
}

@Composable
internal fun rememberActiveWorkspaceViewModel(config: WorkspaceConfig): ActiveWorkspaceViewModel =
    viewModel(
        key = "workspace:${config.remoteUri.orEmpty()}",
        factory = ActiveWorkspaceViewModel.factory(LocalBoardUseCases.current?.activeStore)
    )

/** The title bar of [currentRoute]; null on the routes that have none. */
@Composable
internal fun rememberShellTitle(
    currentRoute: String?,
    active: ActiveWorkspace,
    header: WorkspaceHeader?,
    todayHubState: TodayHubUiState,
    boards: List<BoardRef>,
    workspace: ActiveWorkspaceViewModel,
    todayHubViewModel: TodayHubViewModel,
    navController: NavHostController,
    signals: HomeSignals
): ShellTitle? {
    val onHome = currentRoute == AppRoute.HOME
    val inEditor = currentRoute == AppRoute.EDITOR_PATTERN
    // The inbox page names itself; switching workspace happens on Home.
    if (currentRoute == AppRoute.INBOX) return INBOX_TITLE
    if (!onHome && !inEditor && !AppRoute.isNoteReaderRoute(currentRoute)) return null

    val activeEntry = activeEntryOf(active, header)
    val showHome = {
        if (!onHome) navController.popBackStack(AppRoute.HOME, inclusive = false)
    }
    val select: (WorkspaceRef) -> Unit = { target ->
        when (target) {
            is WorkspaceRef.Board -> {
                workspace.showBoard(target.board)
                showHome()
            }
            is WorkspaceRef.Noteflow -> {
                val alreadyThere = target == activeEntry?.ref
                workspace.showNoteflow()
                // Also for the hub still on screen: it may cancel a switch that has not landed.
                target.noteId?.let(todayHubViewModel::selectHub)
                if (onHome && alreadyThere) signals.noteflowReselect++
                showHome()
            }
        }
    }
    val tap = {
        when (val ref = activeEntry?.ref) {
            is WorkspaceRef.Board -> if (onHome) signals.boardToTop++ else showHome()
            is WorkspaceRef.Noteflow -> select(ref)
            null -> Unit
        }
        Unit
    }
    return ShellTitle(
        label = activeEntry?.label.orEmpty(),
        active = activeEntry?.ref,
        entries = WorkspaceOrder.entries(
            (todayHubState as? TodayHubUiState.Content)?.hubs.orEmpty(),
            boards,
            activeEntry
        ),
        onTap = tap.takeUnless { inEditor },
        onSelect = select
    )
}

private val INBOX_TITLE = ShellTitle(
    label = "Inbox",
    active = null,
    entries = emptyList(),
    onTap = null,
    onSelect = {}
)

private fun activeEntryOf(active: ActiveWorkspace, header: WorkspaceHeader?): WorkspaceEntry? =
    when (active) {
        ActiveWorkspace.Restoring -> null
        ActiveWorkspace.Noteflow ->
            header?.let { WorkspaceEntry(WorkspaceRef.Noteflow(it.hubId), it.label) }
        is ActiveWorkspace.Board ->
            WorkspaceEntry(WorkspaceRef.Board(active.ref), active.ref.name)
    }
