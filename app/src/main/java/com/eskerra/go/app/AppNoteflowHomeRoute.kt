package com.eskerra.go.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavBackStackEntry
import com.eskerra.go.core.inbox.InboxPreview
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.feature.inbox.InboxPreviewState
import com.eskerra.go.feature.inbox.InboxUiState
import com.eskerra.go.feature.inbox.inboxPreviewItems
import com.eskerra.go.feature.todayhub.HomeMargin
import com.eskerra.go.feature.todayhub.HubHighlight
import com.eskerra.go.feature.todayhub.NoteflowHomeScreen
import com.eskerra.go.feature.todayhub.TodayHubActions
import com.eskerra.go.feature.todayhub.TodayHubUiState
import com.eskerra.go.feature.todayhub.rememberTodayHubRenderers
import com.eskerra.go.feature.todayhub.todayHubItems
import com.eskerra.go.ui.markdown.AmbiguousWikiLinkSheet
import com.eskerra.go.ui.markdown.VaultLinkActions
import com.eskerra.go.ui.selection.LocalNewInboxNoteFromLink

/** Home while a Noteflow is the active workspace: its week, and the way into its inbox. */
@Composable
internal fun AppNoteflowHomeRoute(ctx: AppNavGraphContext, entry: NavBackStackEntry) {
    val scope = ctx.scope
    val context = LocalContext.current
    val todayHubViewModel = ctx.todayHubViewModel
    val todayHubState = ctx.todayHubUiState
    val noteOpener = ctx.noteOpener
    var ambiguousCandidates by remember { mutableStateOf<List<NoteId>?>(null) }
    var scrollResetSignal by remember { mutableIntStateOf(0) }

    val host = rememberInboxHost(ctx, entry)
    val inboxState by host.inbox.uiState.collectAsState()
    val pullRefreshing by ctx.appSyncViewModel.pullRefreshing.collectAsState()

    LaunchedEffect(inboxState) {
        if (inboxState !is InboxUiState.Loading) ctx.onStartSurfaceReady()
    }
    // A selection belongs to the inbox page; it does not outlive it.
    LaunchedEffect(host) {
        host.inbox.clearSelection()
        host.done.clear()
    }

    // Re-tapping Home while already on it snaps the Today Hub back to the current week; only then
    // scroll to the top. The baseline avoids firing on first composition or on re-entry.
    var lastHandledReselect by remember { mutableIntStateOf(ctx.homeSignals.noteflowReselect) }
    LaunchedEffect(ctx.homeSignals.noteflowReselect) {
        if (ctx.homeSignals.noteflowReselect != lastHandledReselect) {
            lastHandledReselect = ctx.homeSignals.noteflowReselect
            if (todayHubViewModel.resetToCurrentWeek()) {
                scrollResetSignal++
            }
        }
    }

    val openNote: (NoteId) -> Unit = { noteId -> noteOpener.open(scope, noteId) }
    val onCreateNote = LocalNewInboxNoteFromLink.current
    val hubRenderers = rememberTodayHubRenderers(
        state = todayHubState,
        workspaceRoot = ctx.workspaceRoot,
        links = VaultLinkActions(
            onOpenInternalNote = openNote,
            onOpenExternalUrl = { url -> openExternalUrl(context, url) },
            onAmbiguousWikiLink = { candidates, _ -> ambiguousCandidates = candidates },
            onNoteNotFound = { message -> showNoteNotFoundToast(context, message) },
            onCreateNote = onCreateNote
        )
    )
    val hubActions = TodayHubActions(
        onPreviousWeek = todayHubViewModel::previousWeek,
        onNextWeek = todayHubViewModel::nextWeek,
        onShowCurrentWeek = { todayHubViewModel.resetToCurrentWeek() },
        onRetry = todayHubViewModel::retry
    )

    // Coming from a Board, the chosen Noteflow may not be the loaded one yet: Home stays blank
    // for that moment (the screen bounds it) so the previous one does not flash.
    val header by todayHubViewModel.header.collectAsState()
    var landed by remember { mutableStateOf(false) }
    if (hasArrived(todayHubState, header?.hubId)) landed = true

    val weekReveal by todayHubViewModel.weekReveal.collectAsState()
    val hubHighlight = remember { HubHighlight() }
    noteOpener.ReturnBackHandler()

    val inboxPreview = remember(inboxState) { inboxPreviewOf(inboxState) }
    // Read ahead, so a row on Home opens at once.
    LaunchedEffect(inboxPreview) {
        ctx.homeSignals.homePreviewNotes = inboxPreview.rows.map { it.noteId }.distinct()
    }

    NoteflowHomeScreen(
        todayHubState = if (landed) todayHubState else TodayHubUiState.Loading,
        inboxReady = inboxState !is InboxUiState.Loading,
        inboxItems = {
            inboxPreviewItems(
                state = inboxPreview,
                sideMargin = HomeMargin,
                onOpenInbox = {
                    ctx.navController.navigate(AppRoute.INBOX) { launchSingleTop = true }
                },
                onOpenEntry = { ctx.openInboxEntry(it) }
            )
        },
        isSyncing = pullRefreshing,
        onPullToRefreshSync = ctx.appSyncViewModel::syncFromPull,
        weekReveal = weekReveal,
        onWeekRevealed = todayHubViewModel::onWeekRevealed,
        hubHighlight = hubHighlight,
        scrollToTopSignal = scrollResetSignal,
        todayHubItems = {
            todayHubItems(todayHubState, hubRenderers, hubActions, hubHighlight)
        }
    )

    val registry = (todayHubState as? TodayHubUiState.Content)?.registry
    if (ambiguousCandidates != null && registry != null) {
        AmbiguousWikiLinkSheet(
            candidates = ambiguousCandidates!!,
            registry = registry,
            onPickNote = { picked ->
                ambiguousCandidates = null
                openNote(picked)
            },
            onDismiss = { ambiguousCandidates = null }
        )
    }
}

private fun inboxPreviewOf(state: InboxUiState) = InboxPreviewState(
    count = inboxCountOf(state),
    rows = (state as? InboxUiState.Content)?.let { InboxPreview.of(it.entries) }.orEmpty()
)

/** How many rows the inbox holds; null while that is not known. */
internal fun inboxCountOf(state: InboxUiState): Int? = when (state) {
    is InboxUiState.Content ->
        state.entries.size.takeUnless { it == 0 && state.isRefreshing }
    InboxUiState.Empty -> 0
    InboxUiState.Loading, is InboxUiState.Error -> null
}

/** Whether the loaded hub is the one the title names. */
internal fun hasArrived(state: TodayHubUiState, namedHubId: NoteId?): Boolean =
    state !is TodayHubUiState.Content || namedHubId == null || namedHubId == state.activeHubId

internal fun todayHubViewModelKey(remoteUri: String?): String = "today-hub:${remoteUri.orEmpty()}"
