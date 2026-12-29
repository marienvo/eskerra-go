package com.eskerra.go.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.workspace.WorkspaceEntry
import com.eskerra.go.core.workspace.WorkspaceOrder
import com.eskerra.go.core.workspace.WorkspaceRef
import com.eskerra.go.feature.inbox.InboxViewModel
import com.eskerra.go.feature.todayhub.TodayHubUiState
import com.eskerra.go.feature.todayhub.TodayHubViewModel
import com.eskerra.go.feature.todayhub.WorkspaceHeader
import com.eskerra.go.feature.workspace.ActiveWorkspace
import com.eskerra.go.feature.workspace.ActiveWorkspaceViewModel
import com.eskerra.go.ui.selection.NEW_BOARD_NOTE_LABEL
import com.eskerra.go.ui.selection.NEW_INBOX_NOTE_LABEL

/** One-off requests from the shell to the screens: go back to the start, or make room. */
internal class HomeSignals {
    /** Home's inbox, once Home or the inbox page was shown; the tab bar counts its rows. */
    var inbox by mutableStateOf<InboxViewModel?>(null)

    /** Home's list starts at its top again when this changes. */
    var homeListEpoch by mutableIntStateOf(0)

    var noteflowReselect by mutableIntStateOf(0)
    var boardToTop by mutableIntStateOf(0)
    var inboxToTop by mutableIntStateOf(0)
    var recentToTop by mutableIntStateOf(0)

    /** A share filled the compose pill, which a selection would keep out of sight. */
    var shareArrived by mutableIntStateOf(0)
}

@Composable
internal fun rememberActiveWorkspaceViewModel(config: WorkspaceConfig): ActiveWorkspaceViewModel =
    viewModel(
        key = "workspace:${config.remoteUri.orEmpty()}",
        factory = ActiveWorkspaceViewModel.factory(LocalBoardUseCases.current?.activeStore)
    )

/** The title bar of [route]; null on the routes that have none. */
internal fun shellTitleOf(
    route: String?,
    active: ActiveWorkspace,
    header: WorkspaceHeader?,
    todayHubState: TodayHubUiState,
    boards: List<BoardRef>,
    workspace: ActiveWorkspaceViewModel,
    todayHubViewModel: TodayHubViewModel,
    navController: NavHostController,
    signals: HomeSignals,
    leaveGuard: LeaveGuard
): ShellTitle? {
    val onHome = route == AppRoute.HOME
    if (!hasWorkspaceTitle(route)) return null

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
                // Another noteflow has an inbox too. Leaving it here would show that inbox for a
                // moment before Home arrives. The name of the current one still leads Home.
                if (route != AppRoute.INBOX || alreadyThere) showHome()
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
        onTap = { leaveGuard.leave(tap) },
        onSelect = { target -> leaveGuard.leave { select(target) } }
    )
}

/** Every screen around the active workspace, and More with its pages, so that the title stays put. */
internal fun hasWorkspaceTitle(route: String?): Boolean = route == AppRoute.HOME ||
    route == AppRoute.INBOX ||
    route == AppRoute.RECENT ||
    route == AppRoute.EDITOR_PATTERN ||
    route == AppRoute.MORE ||
    AppRoute.isBelowMore(route) ||
    AppRoute.isNoteReaderRoute(route)

private fun activeEntryOf(active: ActiveWorkspace, header: WorkspaceHeader?): WorkspaceEntry? =
    when (active) {
        ActiveWorkspace.Restoring -> null
        ActiveWorkspace.Noteflow ->
            header?.let { WorkspaceEntry(WorkspaceRef.Noteflow(it.hubId), it.label) }
        is ActiveWorkspace.Board ->
            WorkspaceEntry(WorkspaceRef.Board(active.ref), active.ref.name)
    }

/** What the selection menu calls a new note: it goes where the compose pill puts it. */
internal fun newNoteLabelOf(active: ActiveWorkspace): String =
    if (active is ActiveWorkspace.Board) NEW_BOARD_NOTE_LABEL else NEW_INBOX_NOTE_LABEL
