package com.eskerra.go.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.usecase.NotePrefetchScheduler
import com.eskerra.go.core.usecase.ReconcileWorkspaceSyncBranch
import com.eskerra.go.core.usecase.ReportWeeklyPerformance
import com.eskerra.go.data.perf.ColdStartTrace
import com.eskerra.go.data.perf.NoteNavTrace
import com.eskerra.go.feature.sync.AppSyncViewModel
import com.eskerra.go.feature.todayhub.TodayHubPrefetchTargets
import com.eskerra.go.feature.todayhub.TodayHubUiState
import com.eskerra.go.feature.todayhub.TodayHubViewModel
import com.eskerra.go.ui.markdown.LocalParsedMarkdownCache
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Home prefetch waits this long past the settle frame before submitting, so it never contends
 * with whatever the settling frame itself is still finishing (compositing, boot sync kickoff). */
internal const val HOME_PREFETCH_DELAY_MS = 500L

@Composable
internal fun AppBootEffects(
    config: WorkspaceConfig,
    filesDir: File,
    launchSettled: Boolean,
    todayHubUiState: TodayHubUiState?,
    notePrefetchScheduler: NotePrefetchScheduler,
    homePreviewNotes: List<NoteId>,
    reconcileWorkspaceSyncBranch: ReconcileWorkspaceSyncBranch,
    appSyncViewModel: AppSyncViewModel,
    reportWeeklyPerformance: ReportWeeklyPerformance,
    onConfigUpdated: (WorkspaceConfig) -> Unit,
    onConfigChanged: (WorkspaceConfig) -> Unit
) {
    // Own effect, so recording never delays the boot sync. Gated on the same launchSettled +
    // one-frame invariant: telemetry about the launch must not be part of the launch.
    val perfReported = remember { mutableStateOf(false) }
    LaunchedEffect(launchSettled) {
        if (!launchSettled || perfReported.value) {
            return@LaunchedEffect
        }
        perfReported.value = true
        withFrameNanos { }
        reportWeeklyPerformance(ColdStartTrace.consumeSample())
    }

    // Keyed to the ViewModel: AppSyncViewModel is recreated when remoteUri/branch changes
    // (syncViewModelKey). A composition-lifetime flag would leave the new instance stuck in
    // SyncUiState.Loading with no automatic status advance.
    val bootSyncRequested = remember(appSyncViewModel) { mutableStateOf(false) }
    LaunchedEffect(launchSettled, appSyncViewModel) {
        if (!shouldTriggerBootSync(launchSettled, bootSyncRequested.value)) {
            return@LaunchedEffect
        }
        // launchSettled describes ready content; wait for that content to reach a frame before
        // starting Git/network work so sync stays off the first-render path.
        withFrameNanos { }
        bootSyncRequested.value = true
        appSyncViewModel.reconcileOnBoot()
        appSyncViewModel.requestAutoSync()
    }

    LaunchedEffect(launchSettled, config) {
        if (!shouldReconcileAfterLaunchSettled(launchSettled)) {
            return@LaunchedEffect
        }
        // Branch alignment mutates the checkout. Wait until content has reached a frame, then
        // rely on the full auto-sync to fetch remote refs immediately afterwards.
        withFrameNanos { }
        val reconciled = reconcileWorkspaceConfig(
            config = config,
            filesDir = filesDir,
            reconcileWorkspaceSyncBranch = reconcileWorkspaceSyncBranch,
            fetchIfNeeded = false
        )
        if (reconciled != config) {
            onConfigChanged(reconciled)
            onConfigUpdated(reconciled)
        }
    }

    // Home-screen prefetch: strictly after launch has settled, at the lowest priority (any note's
    // own submit immediately supersedes it — see NotePrefetchScheduler). Re-keyed to the Today Hub
    // content itself, so a week/hub change resubmits with the newly-visible links.
    val todayHubContent = todayHubUiState as? TodayHubUiState.Content
    val parsedMarkdownCache = LocalParsedMarkdownCache.current
    LaunchedEffect(launchSettled, todayHubContent, homePreviewNotes) {
        if (!shouldSubmitHomePrefetch(launchSettled, todayHubContent) || todayHubContent == null) {
            return@LaunchedEffect
        }
        withFrameNanos { }
        delay(HOME_PREFETCH_DELAY_MS)
        // Off the main thread: a week with hundreds of links takes many frames to look up.
        // One batch, as a second submit would replace it. The inbox rows go first.
        val targets = withContext(Dispatchers.Default) {
            (
                homePreviewNotes +
                    TodayHubPrefetchTargets.resolve(todayHubContent, parsedMarkdownCache)
                )
                .distinct()
        }
        NoteNavTrace.log(
            "prefetch.submit",
            "source=home count=${targets.size} targets=${targets.map { it.value }}"
        )
        if (targets.isNotEmpty()) {
            notePrefetchScheduler.submit(config, filesDir, targets)
        }
    }
}

@Composable
internal fun AppForegroundSyncEffect(appSyncViewModel: AppSyncViewModel) {
    DisposableEffect(appSyncViewModel) {
        // LifecycleRegistry may synchronously replay ON_START while addObserver runs to bring a
        // late subscriber up to the current state. That replay is not a real resume — boot sync
        // already covers cold start — so ignore events until addObserver returns.
        var accepting = false
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START || event == Lifecycle.Event.ON_RESUME) {
                appSyncViewModel.onEnteredApp()
            }
            if (shouldAutoSyncOnLifecycleEvent(event, accepting)) {
                appSyncViewModel.reconcileOnBoot()
                appSyncViewModel.requestAutoSync()
            }
            if (accepting && shouldFlushOnLifecycleEvent(event)) {
                appSyncViewModel.onLeftApp()
            }
        }
        ProcessLifecycleOwner.get().lifecycle.addObserver(observer)
        accepting = true
        onDispose {
            ProcessLifecycleOwner.get().lifecycle.removeObserver(observer)
        }
    }
}

/** Auto-sync on ON_START only after the observer is fully registered ([accepting]). */
internal fun shouldAutoSyncOnLifecycleEvent(event: Lifecycle.Event, accepting: Boolean): Boolean =
    accepting && event == Lifecycle.Event.ON_START

/** Losing focus is the last reliable moment to push; stopping covers a missed pause. */
internal fun shouldFlushOnLifecycleEvent(event: Lifecycle.Event): Boolean =
    event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP

/**
 * Boot fires the auto-sync once per ViewModel instance, and only once launch has settled.
 * [alreadyRequested] is scoped to that instance (see remember(appSyncViewModel) in AppBootEffects).
 */
internal fun shouldTriggerBootSync(launchSettled: Boolean, alreadyRequested: Boolean): Boolean =
    launchSettled && !alreadyRequested

/** Branch reconciliation is checkout-mutating work and therefore starts only after settle. */
internal fun shouldReconcileAfterLaunchSettled(launchSettled: Boolean): Boolean = launchSettled

/**
 * Home-screen (Today Hub) prefetch only starts once launch has settled and there is Today Hub
 * content to read links from; it must never be part of the sacred startup path.
 */
internal fun shouldSubmitHomePrefetch(
    launchSettled: Boolean,
    todayHubContent: TodayHubUiState.Content?
): Boolean = launchSettled && todayHubContent != null

@Composable
internal fun AppTodayHubEffects(todayHubViewModel: TodayHubViewModel, launchSettled: Boolean) {
    LaunchedEffect(launchSettled) {
        if (launchSettled) {
            withFrameNanos { }
            todayHubViewModel.startDeferredRefresh()
        }
    }
    LaunchedEffect(todayHubViewModel) {
        while (true) {
            delay(60_000)
            todayHubViewModel.refreshOnDayChange()
        }
    }
    DisposableEffect(todayHubViewModel, launchSettled) {
        var accepting = false
        val observer = LifecycleEventObserver { _, event ->
            if (accepting && launchSettled && event == Lifecycle.Event.ON_START) {
                todayHubViewModel.retry()
            }
        }
        val lifecycle = ProcessLifecycleOwner.get().lifecycle
        lifecycle.addObserver(observer)
        accepting = true
        onDispose { lifecycle.removeObserver(observer) }
    }
}
