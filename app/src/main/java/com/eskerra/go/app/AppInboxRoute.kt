package com.eskerra.go.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.navigation.NavBackStackEntry
import com.eskerra.go.core.inbox.InboxEntry
import com.eskerra.go.core.todayhub.TodayHubDiscovery
import com.eskerra.go.core.todayhub.WeekLineAnchor
import com.eskerra.go.feature.inbox.InboxDoneActions
import com.eskerra.go.feature.inbox.InboxMoveTarget
import com.eskerra.go.feature.inbox.InboxScreen
import com.eskerra.go.feature.inbox.InboxUiState
import com.eskerra.go.feature.todayhub.TodayHubUiState

/** The active Noteflow's inbox, on a page of its own. */
@Composable
internal fun AppInboxRoute(ctx: AppNavGraphContext, entry: NavBackStackEntry) {
    val host = rememberInboxHost(ctx, entry)
    val done by host.done.state.collectAsState()
    val inboxState by host.inbox.uiState.collectAsState()
    val selectedNoteIds by host.inbox.selectedNoteIds.collectAsState()
    val isDeleting by host.inbox.isDeleting.collectAsState()
    val deleteError by host.inbox.deleteError.collectAsState()
    val pullRefreshing by ctx.appSyncViewModel.pullRefreshing.collectAsState()

    LaunchedEffect(inboxState) {
        if (inboxState !is InboxUiState.Loading) ctx.onStartSurfaceReady()
    }

    var handledShare by remember { mutableIntStateOf(ctx.homeSignals.shareArrived) }
    LaunchedEffect(ctx.homeSignals.shareArrived) {
        if (ctx.homeSignals.shareArrived != handledShare) {
            handledShare = ctx.homeSignals.shareArrived
            host.inbox.clearSelection()
            host.done.clear()
        }
    }

    // Every inbox starts at its top, and only its own last row leaving counts as cleared.
    val hubId = (ctx.todayHubUiState as? TodayHubUiState.Content)?.activeHubId
    key(hubId) {
        InboxScreen(
            state = inboxState,
            selectedNoteIds = selectedNoteIds,
            isDeleting = isDeleting,
            deleteError = deleteError,
            isSyncing = pullRefreshing,
            scrollToTopSignal = ctx.homeSignals.inboxToTop,
            onPullToRefreshSync = ctx.appSyncViewModel::syncFromPull,
            onRetry = host.inbox::refresh,
            onEntryClick = { ctx.openInboxEntry(it) },
            onAvatarClick = host.inbox::toggleSelection,
            onClearSelection = host.inbox::clearSelection,
            onDeleteSelected = host.inbox::deleteSelected,
            onSnoozeSelected = host.inbox::snoozeSelected,
            moveTargets = moveTargetsOf(ctx.todayHubUiState),
            onMoveSelected = host.inbox::moveSelected,
            done = done,
            doneActions = InboxDoneActions(
                onToggle = host.done::toggle,
                onClear = host.done::clear,
                onMarkDone = host.done::markDone,
                onSnooze = host.done::snooze
            )
        )
    }
}

/** Opens what a row is about; an action or reminder in a week file at its own line. */
internal fun AppNavGraphContext.openInboxEntry(row: InboxEntry) {
    val anchor = (row as? InboxEntry.Token)?.token?.anchor
    noteOpener.open(scope, row.noteId, anchor?.let { WeekLineAnchor.Token(it) })
}

private fun moveTargetsOf(state: TodayHubUiState): List<InboxMoveTarget> {
    val content = state as? TodayHubUiState.Content ?: return emptyList()
    return content.hubs.filter { it.noteId != content.activeHubId }.map {
        InboxMoveTarget(TodayHubDiscovery.directoryOf(it.noteId.value), it.folderLabel)
    }
}
