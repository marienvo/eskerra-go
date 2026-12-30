package com.eskerra.go.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import com.eskerra.go.core.inbox.InboxScope
import com.eskerra.go.core.inbox.UnreadDatedNote
import com.eskerra.go.core.todayhub.TodayHubDiscovery
import com.eskerra.go.feature.inbox.InboxDoneViewModel
import com.eskerra.go.feature.inbox.InboxViewModel
import com.eskerra.go.feature.todayhub.TodayHubUiState
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map

private const val SEEN_REFRESH_SIGNAL_KEY = "inboxRefreshSignalSeen"

/** The inbox's state holders, shared by Home, whose tab bar counts, and the inbox page. */
internal class InboxHost(val inbox: InboxViewModel, val done: InboxDoneViewModel)

/**
 * The ViewModels belong to the Home entry, so both screens see one inbox. The effects that keep it
 * current run on whichever of the two is showing.
 */
@Composable
internal fun rememberInboxHost(ctx: AppNavGraphContext, entry: NavBackStackEntry): InboxHost {
    val home = remember(entry) { ctx.navController.getBackStackEntry(AppRoute.HOME) }
    val config = ctx.currentConfig
    val scope = rememberCoroutineScope()

    ctx.loadInboxSummaries.deferUntilLaunchSettled()
    val inbox: InboxViewModel = viewModel(
        viewModelStoreOwner = home,
        key = inboxViewModelKey(config.remoteUri),
        factory = InboxViewModel.factory(
            config = config,
            filesDir = ctx.filesDir,
            loadInboxSummaries = ctx.loadInboxSummaries,
            deleteInboxNotes = ctx.deleteInboxNotes,
            activeTodayHubStore = ctx.activeTodayHubStore
        )
    )
    inbox.configureSnooze(ctx.inboxWrites.snooze)
    inbox.configureMove(ctx.inboxWrites.move)
    SideEffect { ctx.homeSignals.inbox = inbox }
    val done: InboxDoneViewModel = viewModel(
        viewModelStoreOwner = home,
        key = "done:${inboxViewModelKey(config.remoteUri)}",
        factory = InboxDoneViewModel.factory(
            markEntriesDone = { ctx.inboxWrites.markDone(config, ctx.filesDir, it) },
            snoozeNotes = { notes, until ->
                ctx.inboxWrites.snooze(config, ctx.filesDir, notes.map { it.id }, notes, until)
            }
        )
    )
    LaunchedEffect(ctx.launchSettled) {
        if (ctx.launchSettled) {
            withFrameNanos { }
            ctx.loadInboxSummaries.onLaunchSettled()
        }
    }
    SnoozeActivityEffect(inbox, ctx.currentRoute)

    CollectEvents(inbox.mutations) { paths ->
        home.savedStateHandle[NOTES_CHANGED_KEY] = true
        ctx.appSyncViewModel.requestSyncAfterWrite()
        scope.touchVaultSearchPathsAsync(ctx.touchVaultSearchPaths, config, ctx.filesDir, paths)
    }
    CollectEvents(done.mutations) { paths ->
        ctx.appSyncViewModel.requestSyncAfterWrite()
        // Also saves the list for the next start, so a snoozed row is not in its first picture.
        inbox.refresh()
        ctx.todayHubViewModel.retry()
        scope.touchVaultSearchPathsAsync(ctx.touchVaultSearchPaths, config, ctx.filesDir, paths)
    }

    // Keep the inbox scoped to the shown hub, instead of merging every hub's inbox. Until a hub
    // has loaded, the inbox itself starts on the last active one.
    LaunchedEffect(inbox, ctx.todayHubViewModel) {
        inbox.followHub(
            ctx.todayHubViewModel.uiState.filterIsInstance<TodayHubUiState.Content>()
                .map(::inboxScopeOf)
        )
    }

    LaunchedEffect(ctx.currentRoute) {
        if (!showsInbox(ctx.currentRoute)) return@LaunchedEffect
        if (home.savedStateHandle.remove<Boolean>(NOTES_CHANGED_KEY) == true) {
            inbox.refresh()
            ctx.todayHubViewModel.retry()
            ctx.appSyncViewModel.refreshLocalStatusQuietly()
        }
    }

    // Only a signal that moved since it was last seen: opening a screen must not scan again.
    LaunchedEffect(ctx.inboxRefreshSignal) {
        val seen = home.savedStateHandle.get<Int>(SEEN_REFRESH_SIGNAL_KEY)
        home.savedStateHandle[SEEN_REFRESH_SIGNAL_KEY] = ctx.inboxRefreshSignal
        if (seen != null && seen != ctx.inboxRefreshSignal) {
            inbox.refresh()
            ctx.todayHubViewModel.retry()
        }
    }
    return remember(inbox, done) { InboxHost(inbox, done) }
}

/** Snoozed notes wake only while Home or the inbox is on screen. */
@Composable
private fun SnoozeActivityEffect(inbox: InboxViewModel, currentRoute: String?) {
    val latestRoute by rememberUpdatedState(currentRoute)
    DisposableEffect(inbox, currentRoute) {
        val lifecycle = ProcessLifecycleOwner.get().lifecycle
        fun update() {
            inbox.setSnoozeActive(
                showsInbox(currentRoute) &&
                    lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            )
        }
        val observer = LifecycleEventObserver { _, _ -> update() }
        lifecycle.addObserver(observer)
        update()
        onDispose {
            lifecycle.removeObserver(observer)
            // The other screen may already be up: it must stay awake.
            if (!showsInbox(latestRoute)) inbox.setSnoozeActive(false)
        }
    }
}

private fun showsInbox(route: String?): Boolean = route == AppRoute.HOME || route == AppRoute.INBOX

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

internal fun inboxViewModelKey(remoteUri: String?): String = "inbox:${remoteUri.orEmpty()}"
