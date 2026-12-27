package com.eskerra.go.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import com.eskerra.go.core.inbox.InboxEntry
import com.eskerra.go.core.inbox.InboxScope
import com.eskerra.go.core.inbox.UnreadDatedNote
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.ActiveTodayHubStore
import com.eskerra.go.core.todayhub.TodayHubDiscovery
import com.eskerra.go.core.todayhub.WeekLineAnchor
import com.eskerra.go.core.usecase.DeleteInboxNotes
import com.eskerra.go.core.usecase.LoadInboxSummariesCached
import com.eskerra.go.core.usecase.TouchVaultSearchPaths
import com.eskerra.go.feature.inbox.InboxDoneActions
import com.eskerra.go.feature.inbox.InboxDoneViewModel
import com.eskerra.go.feature.inbox.InboxMoveTarget
import com.eskerra.go.feature.inbox.InboxScreen
import com.eskerra.go.feature.inbox.InboxUiState
import com.eskerra.go.feature.inbox.InboxViewModel
import com.eskerra.go.feature.sync.AppSyncViewModel
import com.eskerra.go.feature.todayhub.HubHighlight
import com.eskerra.go.feature.todayhub.TodayHubActions
import com.eskerra.go.feature.todayhub.TodayHubUiState
import com.eskerra.go.feature.todayhub.TodayHubViewModel
import com.eskerra.go.feature.todayhub.rememberTodayHubRenderers
import com.eskerra.go.feature.todayhub.todayHubItems
import com.eskerra.go.ui.markdown.AmbiguousWikiLinkSheet
import com.eskerra.go.ui.markdown.VaultLinkActions
import com.eskerra.go.ui.selection.LocalNewInboxNoteFromLink
import java.io.File
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map

@Composable
internal fun AppInboxRoute(
    currentConfig: WorkspaceConfig,
    filesDir: File,
    loadInboxSummaries: LoadInboxSummariesCached,
    deleteInboxNotes: DeleteInboxNotes,
    inboxWrites: InboxWrites,
    todayHubViewModel: TodayHubViewModel,
    todayHubState: TodayHubUiState,
    activeTodayHubStore: ActiveTodayHubStore,
    noteOpener: NoteOpener,
    workspaceRoot: File?,
    currentRoute: String?,
    entry: NavBackStackEntry,
    navController: NavHostController,
    appSyncViewModel: AppSyncViewModel,
    touchVaultSearchPaths: TouchVaultSearchPaths,
    onStartSurfaceReady: () -> Unit,
    homeReselectSignal: Int,
    inboxRefreshSignal: Int,
    launchSettled: Boolean
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var ambiguousCandidates by remember { mutableStateOf<List<NoteId>?>(null) }
    var scrollResetSignal by remember { mutableIntStateOf(0) }

    loadInboxSummaries.deferUntilLaunchSettled()
    val inboxViewModel: InboxViewModel = viewModel(
        key = inboxViewModelKey(currentConfig.remoteUri),
        factory = InboxViewModel.factory(
            config = currentConfig,
            filesDir = filesDir,
            loadInboxSummaries = loadInboxSummaries,
            deleteInboxNotes = deleteInboxNotes,
            activeTodayHubStore = activeTodayHubStore
        )
    )
    inboxViewModel.configureSnooze(inboxWrites.snooze)
    inboxViewModel.configureMove(inboxWrites.move)
    val doneViewModel: InboxDoneViewModel = viewModel(
        key = "done:${inboxViewModelKey(currentConfig.remoteUri)}",
        factory = InboxDoneViewModel.factory { entries ->
            inboxWrites.markDone(currentConfig, filesDir, entries)
        }
    )
    LaunchedEffect(launchSettled) {
        if (launchSettled) {
            androidx.compose.runtime.withFrameNanos { }
            loadInboxSummaries.onLaunchSettled()
        }
    }

    DisposableEffect(inboxViewModel, currentRoute) {
        val lifecycle = ProcessLifecycleOwner.get().lifecycle
        fun updateSnoozeActivity() {
            inboxViewModel.setSnoozeActive(
                currentRoute == AppRoute.INBOX &&
                    lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            )
        }
        val observer = LifecycleEventObserver { _, _ -> updateSnoozeActivity() }
        lifecycle.addObserver(observer)
        updateSnoozeActivity()
        onDispose {
            lifecycle.removeObserver(observer)
            inboxViewModel.setSnoozeActive(false)
        }
    }

    CollectEvents(inboxViewModel.mutations) { paths ->
        entry.savedStateHandle[NOTES_CHANGED_KEY] = true
        appSyncViewModel.requestSyncAfterWrite()
        scope.touchVaultSearchPathsAsync(touchVaultSearchPaths, currentConfig, filesDir, paths)
    }

    CollectEvents(doneViewModel.mutations) { paths ->
        appSyncViewModel.requestSyncAfterWrite()
        todayHubViewModel.retry()
        scope.touchVaultSearchPathsAsync(touchVaultSearchPaths, currentConfig, filesDir, paths)
    }

    val done by doneViewModel.state.collectAsState()
    val inboxState by inboxViewModel.uiState.collectAsState()
    val selectedNoteIds by inboxViewModel.selectedNoteIds.collectAsState()
    val isDeleting by inboxViewModel.isDeleting.collectAsState()
    val deleteError by inboxViewModel.deleteError.collectAsState()
    val pullRefreshing by appSyncViewModel.pullRefreshing.collectAsState()

    LaunchedEffect(inboxState) {
        if (inboxState !is InboxUiState.Loading) onStartSurfaceReady()
    }

    // Keep the inbox scoped to the hub currently shown below it, instead of merging every hub's
    // inbox. Until a hub has loaded, the inbox itself starts on the last active one.
    LaunchedEffect(inboxViewModel, todayHubViewModel) {
        inboxViewModel.followHub(
            todayHubViewModel.uiState.filterIsInstance<TodayHubUiState.Content>()
                .map(::inboxScopeOf)
        )
    }

    LaunchedEffect(currentRoute) {
        val notesChanged = entry.savedStateHandle.remove<Boolean>(NOTES_CHANGED_KEY) == true
        if (currentRoute == AppRoute.INBOX && notesChanged) {
            inboxViewModel.refresh()
            todayHubViewModel.retry()
            appSyncViewModel.refreshLocalStatusQuietly()
        }
    }

    LaunchedEffect(inboxRefreshSignal) {
        if (inboxRefreshSignal > 0) {
            inboxViewModel.refresh()
            todayHubViewModel.retry()
        }
    }

    // Re-tapping Home while already on the inbox snaps the Today Hub back to the current week; only
    // then scroll the list to top. The baseline avoids firing on first composition or on re-entry
    // (the signal cannot change while the inbox is off-screen, so it always matches the baseline).
    var lastHandledReselect by remember { mutableIntStateOf(homeReselectSignal) }
    LaunchedEffect(homeReselectSignal) {
        if (homeReselectSignal != lastHandledReselect) {
            lastHandledReselect = homeReselectSignal
            if (todayHubViewModel.resetToCurrentWeek()) {
                scrollResetSignal++
            }
        }
    }

    val openNote: (NoteId) -> Unit = { noteId ->
        noteOpener.open(scope, noteId)
    }
    val onCreateNote = LocalNewInboxNoteFromLink.current
    val hubRenderers = rememberTodayHubRenderers(
        state = todayHubState,
        workspaceRoot = workspaceRoot,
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
        onRetry = todayHubViewModel::retry
    )

    // Coming from a Board, the chosen Noteflow may not be the loaded one yet: Home stays blank
    // for that moment (InboxScreen bounds it) so the previous one does not flash.
    val header by todayHubViewModel.header.collectAsState()
    var landed by remember { mutableStateOf(false) }
    if (hasArrived(todayHubState, header?.hubId)) landed = true

    val weekReveal by todayHubViewModel.weekReveal.collectAsState()
    val hubHighlight = remember { HubHighlight() }
    noteOpener.ReturnBackHandler()

    InboxScreen(
        state = inboxState,
        todayHubState = if (landed) todayHubState else TodayHubUiState.Loading,
        selectedNoteIds = selectedNoteIds,
        isDeleting = isDeleting,
        deleteError = deleteError,
        isSyncing = pullRefreshing,
        onPullToRefreshSync = appSyncViewModel::syncFromPull,
        onRetry = inboxViewModel::refresh,
        onNoteClick = openNote,
        onEntryClick = { entry ->
            val anchor = (entry as? InboxEntry.Token)?.token?.anchor
            noteOpener.open(scope, entry.noteId, anchor?.let { WeekLineAnchor.Token(it) })
        },
        weekReveal = weekReveal,
        onWeekRevealed = todayHubViewModel::onWeekRevealed,
        hubHighlight = hubHighlight,
        onAvatarClick = inboxViewModel::toggleSelection,
        onClearSelection = inboxViewModel::clearSelection,
        onDeleteSelected = inboxViewModel::deleteSelected,
        onSnoozeSelected = inboxViewModel::snoozeSelected,
        moveTargets = moveTargetsOf(todayHubState),
        onMoveSelected = inboxViewModel::moveSelected,
        done = done,
        doneActions = InboxDoneActions(
            onToggle = doneViewModel::toggle,
            onClear = doneViewModel::clear,
            onMarkDone = doneViewModel::markDone
        ),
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

/** Whether the loaded hub is the one the title names. */
internal fun hasArrived(state: TodayHubUiState, namedHubId: NoteId?): Boolean =
    state !is TodayHubUiState.Content || namedHubId == null || namedHubId == state.activeHubId

private fun inboxScopeOf(hub: TodayHubUiState.Content): InboxScope {
    val unread = hub.datedLinks.filter { it.isIncomplete }
    val notes = hub.registry.notes.associateBy { it.id }
    return InboxScope(
        hubFolder = TodayHubDiscovery.directoryOf(hub.activeHubId.value),
        datedNotes = unread.mapNotNull { link ->
            notes[link.noteId]?.let { UnreadDatedNote(link.folder, it) }
        },
        noteflowFolders = hub.hubs.map { TodayHubDiscovery.directoryOf(it.noteId.value) }
    )
}

private fun moveTargetsOf(state: TodayHubUiState): List<InboxMoveTarget> {
    val content = state as? TodayHubUiState.Content ?: return emptyList()
    return content.hubs.filter { it.noteId != content.activeHubId }.map {
        InboxMoveTarget(TodayHubDiscovery.directoryOf(it.noteId.value), it.folderLabel)
    }
}

internal fun inboxViewModelKey(remoteUri: String?): String = "inbox:${remoteUri.orEmpty()}"

internal fun todayHubViewModelKey(remoteUri: String?): String = "today-hub:${remoteUri.orEmpty()}"
