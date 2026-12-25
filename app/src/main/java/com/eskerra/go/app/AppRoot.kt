package com.eskerra.go.app

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.eskerra.go.core.repository.ActiveTodayHubStore
import com.eskerra.go.core.repository.BootCacheStore
import com.eskerra.go.core.repository.LinkPreviewRepository
import com.eskerra.go.core.repository.MarkdownRenderSettingsRepository
import com.eskerra.go.core.repository.SyncStateRepository
import com.eskerra.go.core.repository.TodayHubSnapshotStore
import com.eskerra.go.core.repository.VaultSyncScheduler
import com.eskerra.go.core.usecase.BuildSafeSyncDiagnostic
import com.eskerra.go.core.usecase.BuildSyncPreflight
import com.eskerra.go.core.usecase.ClearRemoteSyncSettings
import com.eskerra.go.core.usecase.CreateInboxNote
import com.eskerra.go.core.usecase.DeleteInboxNotes
import com.eskerra.go.core.usecase.EnsureDeviceInstanceId
import com.eskerra.go.core.usecase.LoadDownloadedBinaries
import com.eskerra.go.core.usecase.LoadEditableNote
import com.eskerra.go.core.usecase.LoadGitStatusSummary
import com.eskerra.go.core.usecase.LoadInboxSummariesCached
import com.eskerra.go.core.usecase.LoadLocalSettings
import com.eskerra.go.core.usecase.LoadNoteForReading
import com.eskerra.go.core.usecase.LoadRemoteSyncSettings
import com.eskerra.go.core.usecase.LoadSyncStatus
import com.eskerra.go.core.usecase.LoadTodayHub
import com.eskerra.go.core.usecase.LoadTodayHubRow
import com.eskerra.go.core.usecase.LoadVaultSettings
import com.eskerra.go.core.usecase.MaintainVaultSearchIndex
import com.eskerra.go.core.usecase.NotePrefetchScheduler
import com.eskerra.go.core.usecase.ReconcileWorkspaceSyncBranch
import com.eskerra.go.core.usecase.RefreshRemoteSyncStatus
import com.eskerra.go.core.usecase.RepairVaultSearchIndex
import com.eskerra.go.core.usecase.ReportWeeklyPerformance
import com.eskerra.go.core.usecase.SaveLocalSettings
import com.eskerra.go.core.usecase.SaveNote
import com.eskerra.go.core.usecase.SaveRemoteSyncSettings
import com.eskerra.go.core.usecase.SaveVaultSettings
import com.eskerra.go.core.usecase.SearchVault
import com.eskerra.go.core.usecase.SetDatedNoteReadStatus
import com.eskerra.go.core.usecase.SnoozeInboxNotes
import com.eskerra.go.core.usecase.SyncBinaries
import com.eskerra.go.core.usecase.TestRemoteConnection
import com.eskerra.go.core.usecase.TouchVaultSearchPaths
import com.eskerra.go.core.usecase.UpdateSyncToken
import com.eskerra.go.core.usecase.WarmNote
import com.eskerra.go.data.notes.ParsedMarkdownCache
import com.eskerra.go.data.vault.FileMarkdownRenderSettingsRepository
import com.eskerra.go.data.workspace.WorkspaceSetupCompletion
import com.eskerra.go.data.workspace.WorkspaceStore
import com.eskerra.go.feature.setup.WorkspaceSetupScreen
import com.eskerra.go.feature.setup.WorkspaceSetupViewModel
import com.eskerra.go.feature.todayhub.TodayHubUiState
import com.eskerra.go.ui.markdown.LocalParsedMarkdownCache
import com.eskerra.go.ui.theme.EskerraGoTheme
import java.io.File

/**
 * Root gate: Loading, workspace setup, or the main app shell. Setup is not a
 * NavHost route.
 */
@Composable
fun AppRoot(
    workspaceStore: WorkspaceStore,
    bootCacheStore: BootCacheStore,
    setupCompletion: WorkspaceSetupCompletion,
    filesDir: File,
    parsedMarkdownCache: ParsedMarkdownCache,
    renderSettingsRepository: MarkdownRenderSettingsRepository =
        remember { FileMarkdownRenderSettingsRepository() },
    linkPreviewRepository: LinkPreviewRepository? = null,
    loadInboxSummaries: LoadInboxSummariesCached,
    loadNoteForReading: LoadNoteForReading,
    notePrefetchScheduler: NotePrefetchScheduler,
    warmNote: WarmNote,
    createInboxNote: CreateInboxNote,
    deleteInboxNotes: DeleteInboxNotes,
    snoozeInboxNotes: SnoozeInboxNotes,
    loadEditableNote: LoadEditableNote,
    saveNote: SaveNote,
    setDatedNoteReadStatus: SetDatedNoteReadStatus,
    loadGitStatusSummary: LoadGitStatusSummary,
    loadTodayHub: LoadTodayHub,
    loadTodayHubRow: LoadTodayHubRow,
    activeTodayHubStore: ActiveTodayHubStore,
    todayHubSnapshotStore: TodayHubSnapshotStore,
    loadSyncStatus: LoadSyncStatus,
    refreshRemoteSyncStatus: RefreshRemoteSyncStatus,
    buildSyncPreflight: BuildSyncPreflight,
    buildSafeSyncDiagnostic: BuildSafeSyncDiagnostic,
    syncStateRepository: SyncStateRepository,
    vaultSyncScheduler: VaultSyncScheduler,
    loadRemoteSyncSettings: LoadRemoteSyncSettings,
    saveRemoteSyncSettings: SaveRemoteSyncSettings,
    updateSyncToken: UpdateSyncToken,
    clearRemoteSyncSettings: ClearRemoteSyncSettings,
    testRemoteConnection: TestRemoteConnection,
    reconcileWorkspaceSyncBranch: ReconcileWorkspaceSyncBranch,
    reportWeeklyPerformance: ReportWeeklyPerformance,
    loadVaultSettings: LoadVaultSettings,
    saveVaultSettings: SaveVaultSettings,
    loadLocalSettings: LoadLocalSettings,
    saveLocalSettings: SaveLocalSettings,
    ensureDeviceInstanceId: EnsureDeviceInstanceId,
    syncBinaries: SyncBinaries,
    loadDownloadedBinaries: LoadDownloadedBinaries,
    searchVault: SearchVault,
    maintainVaultSearchIndex: MaintainVaultSearchIndex,
    repairVaultSearchIndex: RepairVaultSearchIndex,
    touchVaultSearchPaths: TouchVaultSearchPaths,
    shareIntake: ShareIntake,
    notificationOpen: NotificationOpenState,
    notificationsEnabled: Boolean,
    onNotificationsEnabledChange: (Boolean) -> Unit,
    onLaunchSettled: () -> Unit = {}
) {
    EskerraGoTheme(darkTheme = true) {
        CompositionLocalProvider(LocalParsedMarkdownCache provides parsedMarkdownCache) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                val gateViewModel: AppGateViewModel = viewModel(
                    factory = AppGateViewModel.factory(
                        workspaceStore = workspaceStore,
                        bootCacheStore = bootCacheStore,
                        filesDir = filesDir
                    )
                )
                val gateState by gateViewModel.gateState.collectAsState()
                var startSurfaceReady by remember { mutableStateOf(false) }
                var todayHubUiState by remember { mutableStateOf<TodayHubUiState?>(null) }
                val launchSettled = isLaunchSettled(
                    gateState,
                    startSurfaceReady,
                    todayHubUiState
                )

                AppLaunchSettledEffect(
                    gateState = gateState,
                    startSurfaceReady = startSurfaceReady,
                    todayHubUiState = todayHubUiState,
                    onLaunchSettled = onLaunchSettled
                )

                when (val gate = gateState) {
                    AppGateState.Loading -> {
                        Box(modifier = Modifier.fillMaxSize())
                    }

                    is AppGateState.NeedsSetup -> {
                        SideEffect {
                            startSurfaceReady = false
                            todayHubUiState = null
                        }
                        val activity = LocalContext.current as? ComponentActivity
                        BackHandler {
                            activity?.finish()
                        }

                        val setupViewModel: WorkspaceSetupViewModel = viewModel(
                            factory = WorkspaceSetupViewModel.factory(
                                setupCompletion = setupCompletion,
                                filesDir = filesDir,
                                recoveryMessage = gate.recoveryMessage
                            )
                        )
                        val uiState = setupViewModel.uiState

                        WorkspaceSetupScreen(
                            state = uiState,
                            onNameChange = setupViewModel::onNameChange,
                            onBranchChange = setupViewModel::onBranchChange,
                            onRemoteUriChange = setupViewModel::onRemoteUriChange,
                            onCredentialChange = setupViewModel::onCredentialChange,
                            onModeChange = setupViewModel::onModeChange,
                            onSubmit = {
                                setupViewModel.submit { config ->
                                    gateViewModel.markReady(config)
                                }
                            }
                        )
                    }

                    is AppGateState.Ready -> ProvideMarkdownRenderSettings(
                        renderSettingsRepository,
                        gate.config,
                        filesDir,
                        linkPreviewRepository
                    ) {
                        App(
                            config = gate.config,
                            filesDir = filesDir,
                            launchSettled = launchSettled,
                            loadInboxSummaries = loadInboxSummaries,
                            loadNoteForReading = loadNoteForReading,
                            notePrefetchScheduler = notePrefetchScheduler,
                            warmNote = warmNote,
                            createInboxNote = createInboxNote,
                            deleteInboxNotes = deleteInboxNotes,
                            snoozeInboxNotes = snoozeInboxNotes,
                            loadEditableNote = loadEditableNote,
                            saveNote = saveNote,
                            setDatedNoteReadStatus = setDatedNoteReadStatus,
                            loadGitStatusSummary = loadGitStatusSummary,
                            loadTodayHub = loadTodayHub,
                            loadTodayHubRow = loadTodayHubRow,
                            activeTodayHubStore = activeTodayHubStore,
                            todayHubSnapshotStore = todayHubSnapshotStore,
                            loadSyncStatus = loadSyncStatus,
                            refreshRemoteSyncStatus = refreshRemoteSyncStatus,
                            buildSyncPreflight = buildSyncPreflight,
                            buildSafeSyncDiagnostic = buildSafeSyncDiagnostic,
                            syncStateRepository = syncStateRepository,
                            vaultSyncScheduler = vaultSyncScheduler,
                            loadRemoteSyncSettings = loadRemoteSyncSettings,
                            saveRemoteSyncSettings = saveRemoteSyncSettings,
                            updateSyncToken = updateSyncToken,
                            clearRemoteSyncSettings = clearRemoteSyncSettings,
                            testRemoteConnection = testRemoteConnection,
                            reconcileWorkspaceSyncBranch = reconcileWorkspaceSyncBranch,
                            reportWeeklyPerformance = reportWeeklyPerformance,
                            loadVaultSettings = loadVaultSettings,
                            saveVaultSettings = saveVaultSettings,
                            loadLocalSettings = loadLocalSettings,
                            saveLocalSettings = saveLocalSettings,
                            ensureDeviceInstanceId = ensureDeviceInstanceId,
                            syncBinaries = syncBinaries,
                            loadDownloadedBinaries = loadDownloadedBinaries,
                            searchVault = searchVault,
                            maintainVaultSearchIndex = maintainVaultSearchIndex,
                            repairVaultSearchIndex = repairVaultSearchIndex,
                            touchVaultSearchPaths = touchVaultSearchPaths,
                            // Only handed over once the workspace is ready; until then the share
                            // simply waits in the Activity and arrives when App mounts.
                            shareIntake = shareIntake,
                            notificationOpen = notificationOpen,
                            notificationsEnabled = notificationsEnabled,
                            onNotificationsEnabledChange = onNotificationsEnabledChange,
                            readConfig = workspaceStore::read,
                            onConfigUpdated = gateViewModel::updateReadyConfig,
                            onStartSurfaceReady = { startSurfaceReady = true },
                            onTodayHubUiStateChanged = { todayHubUiState = it }
                        )
                    }
                }
            }
        }
    }
}
