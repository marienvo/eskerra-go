package com.eskerra.go.app

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.navigation
import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.ActiveTodayHubStore
import com.eskerra.go.core.usecase.ClearRemoteSyncSettings
import com.eskerra.go.core.usecase.DeleteInboxNotes
import com.eskerra.go.core.usecase.EnsureDeviceInstanceId
import com.eskerra.go.core.usecase.LoadDownloadedBinaries
import com.eskerra.go.core.usecase.LoadEditableNote
import com.eskerra.go.core.usecase.LoadGitStatusSummary
import com.eskerra.go.core.usecase.LoadInboxSummariesCached
import com.eskerra.go.core.usecase.LoadLocalSettings
import com.eskerra.go.core.usecase.LoadNoteForReading
import com.eskerra.go.core.usecase.LoadRemoteSyncSettings
import com.eskerra.go.core.usecase.LoadTodayHub
import com.eskerra.go.core.usecase.LoadVaultSettings
import com.eskerra.go.core.usecase.MaintainVaultSearchIndex
import com.eskerra.go.core.usecase.NotePrefetchScheduler
import com.eskerra.go.core.usecase.RepairVaultSearchIndex
import com.eskerra.go.core.usecase.SaveLocalSettings
import com.eskerra.go.core.usecase.SaveNote
import com.eskerra.go.core.usecase.SaveRemoteSyncSettings
import com.eskerra.go.core.usecase.SaveVaultSettings
import com.eskerra.go.core.usecase.SearchVault
import com.eskerra.go.core.usecase.SetDatedNoteReadStatus
import com.eskerra.go.core.usecase.SyncBinaries
import com.eskerra.go.core.usecase.TestRemoteConnection
import com.eskerra.go.core.usecase.TouchVaultSearchPaths
import com.eskerra.go.core.usecase.WarmNote
import com.eskerra.go.data.notes.FileDraftStore
import com.eskerra.go.data.notifications.SharedPreferencesDatedReminderSettingsRepository
import com.eskerra.go.data.sync.SyncRuntimeProvider
import com.eskerra.go.feature.editor.EditorExit
import com.eskerra.go.feature.editor.NoteEditorScreen
import com.eskerra.go.feature.editor.NoteEditorUiState
import com.eskerra.go.feature.editor.NoteEditorViewModel
import com.eskerra.go.feature.notifications.NotificationListScreen
import com.eskerra.go.feature.reminders.ReminderSettingsScreen
import com.eskerra.go.feature.reminders.ReminderSettingsViewModel
import com.eskerra.go.feature.search.SearchViewModel
import com.eskerra.go.feature.sync.AppSyncViewModel
import com.eskerra.go.feature.sync.BinariesViewModel
import com.eskerra.go.feature.sync.SyncScreen
import com.eskerra.go.feature.sync.SyncSettingsScreen
import com.eskerra.go.feature.sync.SyncSettingsViewModel
import com.eskerra.go.feature.sync.SyncUiState
import com.eskerra.go.feature.sync.VaultSettingsViewModel
import com.eskerra.go.feature.todayhub.TodayHubUiState
import com.eskerra.go.feature.todayhub.TodayHubViewModel
import com.eskerra.go.feature.workspace.ActiveWorkspace
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Wiring passed from [App] into the NavHost route builders. */
internal data class AppNavGraphContext(
    val currentConfig: WorkspaceConfig,
    val filesDir: File,
    val workspaceRoot: File?,
    val currentRoute: String?,
    val navController: NavHostController,
    val scope: CoroutineScope,
    val noteOpener: NoteOpener,
    val datedHeaderRetention: DatedNoteHeaderRetention,
    val appSyncViewModel: AppSyncViewModel,
    val syncState: SyncUiState,
    val syncIndicator: ShellSyncIndicatorState?,
    val homeSignals: HomeSignals,
    val activeWorkspace: ActiveWorkspace,
    val onBoardMissing: (BoardRef) -> Unit,
    val inboxRefreshSignal: Int,
    val launchSettled: Boolean,
    val todayHubViewModel: TodayHubViewModel,
    val todayHubUiState: TodayHubUiState,
    val loadInboxSummaries: LoadInboxSummariesCached,
    val loadNoteForReading: LoadNoteForReading,
    val notePrefetchScheduler: NotePrefetchScheduler,
    val deleteInboxNotes: DeleteInboxNotes,
    val inboxWrites: InboxWrites,
    val loadEditableNote: LoadEditableNote,
    val saveNote: SaveNote,
    val warmNote: WarmNote,
    val setDatedNoteReadStatus: SetDatedNoteReadStatus,
    val loadGitStatusSummary: LoadGitStatusSummary,
    val loadTodayHub: LoadTodayHub,
    val activeTodayHubStore: ActiveTodayHubStore,
    val loadRemoteSyncSettings: LoadRemoteSyncSettings,
    val saveRemoteSyncSettings: SaveRemoteSyncSettings,
    val clearRemoteSyncSettings: ClearRemoteSyncSettings,
    val testRemoteConnection: TestRemoteConnection,
    val loadVaultSettings: LoadVaultSettings,
    val saveVaultSettings: SaveVaultSettings,
    val loadLocalSettings: LoadLocalSettings,
    val saveLocalSettings: SaveLocalSettings,
    val ensureDeviceInstanceId: EnsureDeviceInstanceId,
    val syncBinaries: SyncBinaries,
    val loadDownloadedBinaries: LoadDownloadedBinaries,
    val searchVault: SearchVault,
    val maintainVaultSearchIndex: MaintainVaultSearchIndex,
    val repairVaultSearchIndex: RepairVaultSearchIndex,
    val searchViewModel: SearchViewModel,
    val touchVaultSearchPaths: TouchVaultSearchPaths,
    val notificationOpenRequest: NotificationOpenRequest,
    val notificationsEnabled: Boolean,
    val onNotificationsEnabledChange: (Boolean) -> Unit,
    val markInboxNotesChanged: () -> Unit,
    val onConfigUpdated: (WorkspaceConfig) -> Unit,
    val onStartSurfaceReady: () -> Unit
)

internal fun NavGraphBuilder.homeGraph(ctx: AppNavGraphContext) {
    navigation(startDestination = AppRoute.HOME, route = AppRoute.HOME_GRAPH) {
        opaqueComposable(AppRoute.HOME) { entry ->
            when (val active = ctx.activeWorkspace) {
                ActiveWorkspace.Restoring -> Unit
                is ActiveWorkspace.Board -> AppBoardHome(ctx, active.ref)
                ActiveWorkspace.Noteflow -> AppNoteflowHomeRoute(ctx, entry)
            }
        }
        opaqueComposable(AppRoute.INBOX) { entry ->
            val isCurrent = ctx.currentRoute == AppRoute.INBOX
            when {
                ctx.activeWorkspace == ActiveWorkspace.Restoring -> Unit
                // A Board has no inbox. Not once the page is being left: that would close Home too.
                ctx.activeWorkspace is ActiveWorkspace.Board && isCurrent ->
                    LaunchedEffect(Unit) { ctx.navController.popBackStack() }
                else -> AppInboxRoute(ctx, entry)
            }
        }
        opaqueComposable(AppRoute.RECENT) { entry ->
            val active = ctx.activeWorkspace
            when {
                active is ActiveWorkspace.Board -> AppRecentRoute(ctx, entry, active.ref)
                active == ActiveWorkspace.Noteflow && ctx.currentRoute == AppRoute.RECENT ->
                    LaunchedEffect(Unit) { ctx.navController.popBackStack() }
            }
        }
    }
}

internal fun NavGraphBuilder.sharedDestinations(ctx: AppNavGraphContext) {
    opaqueComposable(AppRoute.MORE) {
        AppMoreRoute(
            syncIndicator = ctx.syncIndicator,
            navigate = { ctx.navController.navigate(it) { launchSingleTop = true } }
        )
    }

    opaqueComposable(AppRoute.REPOSITORIES) {
        AppRepositoriesRoute(
            syncIndicator = ctx.syncIndicator,
            filesDir = ctx.filesDir,
            onAdd = { ctx.navController.navigate(AppRoute.ADD_REPOSITORY) }
        )
    }

    opaqueComposable(AppRoute.ADD_REPOSITORY) {
        AppAddRepositoryRoute(
            filesDir = ctx.filesDir,
            requestSync = ctx.appSyncViewModel::requestAutoSync,
            onAdded = {
                ctx.navController.popBackStack(AppRoute.ADD_REPOSITORY, inclusive = true)
            }
        )
    }

    opaqueComposable(AppRoute.SEARCH) {
        AppSearchRoute(
            noteOpener = ctx.noteOpener,
            searchViewModel = ctx.searchViewModel
        )
    }

    opaqueComposable(AppRoute.SYNC) {
        SyncScreen(
            state = ctx.syncState,
            onSyncNow = ctx.appSyncViewModel::syncNow,
            onRetry = ctx.appSyncViewModel::refreshLocalStatus
        )
    }

    opaqueComposable(AppRoute.SYNC_SETTINGS) {
        val settingsViewModel: SyncSettingsViewModel = viewModel(
            key = ctx.currentConfig.syncViewModelKey(),
            factory = SyncSettingsViewModel.factory(
                config = ctx.currentConfig,
                filesDir = ctx.filesDir,
                loadRemoteSyncSettings = ctx.loadRemoteSyncSettings,
                saveRemoteSyncSettings = ctx.saveRemoteSyncSettings,
                clearRemoteSyncSettings = ctx.clearRemoteSyncSettings,
                testRemoteConnection = ctx.testRemoteConnection
            )
        )
        CollectEvents(settingsViewModel.configUpdates) { updated ->
            ctx.onConfigUpdated(updated)
            // A replaced token does not change the config, so ask for the retry here.
            ctx.appSyncViewModel.requestAutoSync()
        }
        val vaultSettingsViewModel: VaultSettingsViewModel = viewModel(
            factory = VaultSettingsViewModel.factory(
                config = ctx.currentConfig,
                filesDir = ctx.filesDir,
                loadVaultSettings = ctx.loadVaultSettings,
                saveVaultSettings = ctx.saveVaultSettings,
                loadLocalSettings = ctx.loadLocalSettings,
                saveLocalSettings = ctx.saveLocalSettings,
                ensureDeviceInstanceId = ctx.ensureDeviceInstanceId
            )
        )
        val binariesViewModel: BinariesViewModel = viewModel(
            factory = BinariesViewModel.factory(
                config = ctx.currentConfig,
                filesDir = ctx.filesDir,
                syncBinaries = ctx.syncBinaries,
                loadDownloadedBinaries = ctx.loadDownloadedBinaries
            )
        )
        val settingsState by settingsViewModel.uiState.collectAsState()
        val vaultSettingsState by vaultSettingsViewModel.uiState.collectAsState()
        val binariesState by binariesViewModel.uiState.collectAsState()

        SyncSettingsScreen(
            remoteState = settingsState,
            onRemoteUriChange = settingsViewModel::onRemoteUriChange,
            onBranchChange = settingsViewModel::onBranchChange,
            onReplacementTokenChange = settingsViewModel::onReplacementTokenChange,
            onSaveRemote = settingsViewModel::saveSettings,
            onTestConnection = settingsViewModel::testConnection,
            onClearRemote = settingsViewModel::clearSettings,
            vaultState = vaultSettingsState,
            onR2EndpointChange = vaultSettingsViewModel::onR2EndpointChange,
            onR2JurisdictionChange = vaultSettingsViewModel::onR2JurisdictionChange,
            onR2BucketChange = vaultSettingsViewModel::onR2BucketChange,
            onR2AccessKeyIdChange = vaultSettingsViewModel::onR2AccessKeyIdChange,
            onR2SecretAccessKeyChange = vaultSettingsViewModel::onR2SecretAccessKeyChange,
            onDisplayNameChange = vaultSettingsViewModel::onDisplayNameChange,
            onDeviceNameChange = vaultSettingsViewModel::onDeviceNameChange,
            onSaveVault = vaultSettingsViewModel::save,
            binariesState = binariesState,
            onSyncBinaries = binariesViewModel::syncNow,
            notificationsEnabled = ctx.notificationsEnabled,
            onNotificationsEnabledChange = ctx.onNotificationsEnabledChange
        )
    }

    opaqueComposable(AppRoute.REMINDER_SETTINGS) {
        val applicationContext = LocalContext.current.applicationContext
        val runtime = (applicationContext as SyncRuntimeProvider).syncRuntime
        val reminderViewModel: ReminderSettingsViewModel = viewModel(
            key = "reminders-${ctx.currentConfig.syncViewModelKey()}",
            factory = ReminderSettingsViewModel.factory(
                repository = SharedPreferencesDatedReminderSettingsRepository(applicationContext),
                onChanged = {
                    runtime.applicationScope.launch {
                        runtime.workspaceStore.read()?.let {
                            runtime.notificationAlarmCoordinator?.reconcile(it)
                        }
                    }
                }
            )
        )
        val reminderState by reminderViewModel.uiState.collectAsState()
        ReminderSettingsScreen(
            state = reminderState,
            onEnabledChange = reminderViewModel::onEnabledChange,
            onTimeChange = reminderViewModel::onTimeChange
        )
    }

    opaqueComposable(AppRoute.NOTIFICATION_LIST) {
        NotificationListScreen(
            noteIds = ctx.notificationOpenRequest.noteIds,
            onOpenNote = {
                ctx.noteOpener
                    .openListed(ctx.scope, it, ctx.notificationOpenRequest.anchorFor(it))
            }
        )
    }

    noteReaderGraph(ctx)

    opaqueComposable(
        route = AppRoute.EDITOR_PATTERN,
        arguments = listOf(
            navArgument(AppRoute.EDITOR_ARG) { type = NavType.StringType }
        )
    ) { entry ->
        val raw = entry.arguments?.getString(AppRoute.EDITOR_ARG).orEmpty()
        val noteId = AppRoute.noteIdOf(raw)
        val editorViewModel: NoteEditorViewModel = viewModel(
            factory = NoteEditorViewModel.factory(
                config = ctx.currentConfig,
                filesDir = ctx.filesDir,
                noteId = noteId,
                loadEditableNote = ctx.loadEditableNote,
                saveNote = ctx.saveNote,
                loadGitStatusSummary = ctx.loadGitStatusSummary
            )
        )
        LaunchedEffect(editorViewModel) {
            editorViewModel.useDrafts(FileDraftStore(ctx.filesDir, ctx.currentConfig))
        }
        val exit = remember(editorViewModel) { EditorExit() }
        AppLeftEffect(editorViewModel, editorViewModel::saveOnLeave)
        CollectEvents(editorViewModel.autoSavedEvents) {
            ctx.markInboxNotesChanged()
            ctx.appSyncViewModel.requestSyncAfterWrite()
            ctx.navController.markNoteReaderChanged(noteId)
            ctx.scope.touchVaultSearchPathsAsync(
                ctx.touchVaultSearchPaths,
                ctx.currentConfig,
                ctx.filesDir,
                listOf(noteId.value)
            )
        }
        val editorState by editorViewModel.uiState.collectAsState()
        StartSurfaceReadyEffect(editorState !is NoteEditorUiState.Loading, ctx.onStartSurfaceReady)

        LaunchedEffect(editorViewModel) {
            editorViewModel.noteSavedEvents.collect {
                ctx.markInboxNotesChanged()
                ctx.appSyncViewModel.requestSyncAfterWrite()
                ctx.scope.touchVaultSearchPathsAsync(
                    ctx.touchVaultSearchPaths,
                    ctx.currentConfig,
                    ctx.filesDir,
                    listOf(noteId.value)
                )
                ctx.navController.markNoteReaderChanged(noteId)
                if (exit.proceed()) return@collect
                if (editorViewModel.editsWeek) {
                    // A week is never a note of its own: it is read on Home.
                    ctx.navController.popBackStack()
                    return@collect
                }
                ctx.navController.navigate(AppRoute.note(noteId)) {
                    popUpTo(AppRoute.editor(noteId)) { inclusive = true }
                    launchSingleTop = true
                }
            }
        }

        CollectEvents(editorViewModel.discardedEvents) {
            if (!exit.proceed()) ctx.navController.popBackStack()
        }

        NoteEditorScreen(
            state = editorState,
            exit = exit,
            onBack = { ctx.navController.popBackStack() },
            onSectionChange = editorViewModel::updateSection,
            onSave = {
                editorViewModel.save(
                    if (editorViewModel.editsWeek) {
                        reloadWithinBudget(ctx.todayHubViewModel)
                    } else {
                        warmWithinBudget(ctx.warmNote, ctx.currentConfig, ctx.filesDir, noteId)
                    }
                )
            },
            onRetry = editorViewModel::retry,
            onDiscard = editorViewModel::discard
        )
    }
}

/** ViewModel key for sync screens; includes branch so branch-only updates recreate VMs. */
internal fun WorkspaceConfig.syncViewModelKey(): String = "${remoteUri.orEmpty()}:$branch"
