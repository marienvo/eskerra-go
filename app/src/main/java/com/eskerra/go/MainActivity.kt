package com.eskerra.go

import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.ActivityCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.eskerra.go.app.AppRoot
import com.eskerra.go.app.DeepLinkOpenState
import com.eskerra.go.app.InboxWrites
import com.eskerra.go.app.LocalBoardUseCases
import com.eskerra.go.app.LocalSyncObservers
import com.eskerra.go.app.NoteEditing
import com.eskerra.go.app.NotificationOpenState
import com.eskerra.go.app.ShareIntake
import com.eskerra.go.app.SyncObservers
import com.eskerra.go.core.usecase.ClearRemoteSyncSettings
import com.eskerra.go.core.usecase.CreateInboxNote
import com.eskerra.go.core.usecase.DeleteInboxNotes
import com.eskerra.go.core.usecase.DeleteNote
import com.eskerra.go.core.usecase.EnsureDeviceInstanceId
import com.eskerra.go.core.usecase.FetchSharedPageTitle
import com.eskerra.go.core.usecase.FlowOfWeek
import com.eskerra.go.core.usecase.LoadEditableNote
import com.eskerra.go.core.usecase.LoadGitStatusSummary
import com.eskerra.go.core.usecase.LoadInboxSummaries
import com.eskerra.go.core.usecase.LoadInboxSummariesCached
import com.eskerra.go.core.usecase.LoadLocalSettings
import com.eskerra.go.core.usecase.LoadNoteForReading
import com.eskerra.go.core.usecase.LoadRemoteSyncSettings
import com.eskerra.go.core.usecase.LoadTodayHub
import com.eskerra.go.core.usecase.LoadTodayHubRow
import com.eskerra.go.core.usecase.LoadVaultSettings
import com.eskerra.go.core.usecase.MaintainVaultSearchIndex
import com.eskerra.go.core.usecase.MarkInboxEntriesDone
import com.eskerra.go.core.usecase.MoveInboxNotes
import com.eskerra.go.core.usecase.NotePrefetchScheduler
import com.eskerra.go.core.usecase.RepairVaultSearchIndex
import com.eskerra.go.core.usecase.SaveLocalSettings
import com.eskerra.go.core.usecase.SaveNote
import com.eskerra.go.core.usecase.SaveRemoteSyncSettings
import com.eskerra.go.core.usecase.SaveVaultSettings
import com.eskerra.go.core.usecase.SearchVault
import com.eskerra.go.core.usecase.SetDatedNoteReadStatus
import com.eskerra.go.core.usecase.SnoozeInboxNotes
import com.eskerra.go.core.usecase.TestRemoteConnection
import com.eskerra.go.core.usecase.TouchVaultSearchPaths
import com.eskerra.go.core.usecase.UpdateSyncToken
import com.eskerra.go.core.usecase.WarmNote
import com.eskerra.go.data.board.FileBoardRepository
import com.eskerra.go.data.git.JGitNoteCommitTimes
import com.eskerra.go.data.git.JGitWorkspaceRepository
import com.eskerra.go.data.git.UnpushedNoteCounter
import com.eskerra.go.data.links.OkHttpLinkPreviewRepository
import com.eskerra.go.data.notes.FileInboxDoneRepository
import com.eskerra.go.data.notes.FileInboxSnapshotStore
import com.eskerra.go.data.notes.FileInboxSnoozeRepository
import com.eskerra.go.data.notes.FileNoteWriteRepository
import com.eskerra.go.data.notes.ParsedMarkdownCache
import com.eskerra.go.data.notifications.PostSyncNotificationRefresh
import com.eskerra.go.data.perf.ColdStartTrace
import com.eskerra.go.data.perf.NoteNavTrace
import com.eskerra.go.data.search.SqliteVaultSearchRepository
import com.eskerra.go.data.share.OkHttpPageTitleFetcher
import com.eskerra.go.data.sync.AndroidNetworkStatus
import com.eskerra.go.data.sync.SyncRuntimeProvider
import com.eskerra.go.data.todayhub.DataStoreActiveTodayHubStore
import com.eskerra.go.data.todayhub.FileNoteflowRepository
import com.eskerra.go.data.todayhub.FileTodayHubSnapshotStore
import com.eskerra.go.data.vault.DataStoreLocalSettingsStore
import com.eskerra.go.data.vault.FileVaultSettingsRepository
import com.eskerra.go.data.workspace.DefaultRemoteSyncSettingsRepository
import java.io.File
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

/** Single entry point. Hosts the Compose UI and nothing else. */
class MainActivity : ComponentActivity() {
    private val shareConsumer = ShareIntentConsumer { message ->
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
    private lateinit var notificationOpen: NotificationOpenState
    private lateinit var deepLinkOpen: DeepLinkOpenState
    private var notificationsEnabled by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        ColdStartTrace.markActivityOnCreate()
        var keepSplashOnScreen by mutableStateOf(true)
        splashScreen.setKeepOnScreenCondition {
            keepSplashOnScreen && !ColdStartTrace.isInputReady()
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        val syncRuntime = (applicationContext as SyncRuntimeProvider).syncRuntime
        notificationsEnabled = PostSyncNotificationRefresh.enabled(this)
        notificationOpen = NotificationOpenState.create(savedInstanceState, intent)
        deepLinkOpen = DeepLinkOpenState.create(savedInstanceState, intent)
        val workspaceStore = syncRuntime.workspaceStore
        val bootCacheStore = syncRuntime.bootCacheStore
        val credentialStore = syncRuntime.credentialStore
        val gitRepository = JGitWorkspaceRepository()

        val noteContentCache = syncRuntime.noteContentCache
        val parsedMarkdownCache = ParsedMarkdownCache()
        val noteWriteRepository = FileNoteWriteRepository(gitRepository, syncRuntime.gitSyncMutex)
        val loadGitStatusSummary = LoadGitStatusSummary(gitRepository)

        val noteRegistryCache = syncRuntime.noteRegistryCache
        val loadInboxSummaries = LoadInboxSummariesCached(
            delegate = LoadInboxSummaries(noteRegistryCache),
            snapshotStore = FileInboxSnapshotStore(),
            registryUpdates = noteRegistryCache.registry
        )
        val noteflowRepository = FileNoteflowRepository()
        val flowOfWeek = FlowOfWeek(noteflowRepository)
        val boardRepository = FileBoardRepository(JGitNoteCommitTimes())
        val loadNoteForReading = LoadNoteForReading(
            registryCache = noteRegistryCache,
            contentRepository = noteContentCache
        )
        val warmNote = WarmNote(
            contentCache = noteContentCache,
            parsedMarkdownCache = parsedMarkdownCache,
            onWarmed = { warmedNoteId, contentMs, parseMs, loaded ->
                NoteNavTrace.log(
                    "warm.done",
                    "noteId=${warmedNoteId.value} loaded=$loaded " +
                        "contentMs=$contentMs parseMs=$parseMs"
                )
            }
        )
        val notePrefetchScheduler = NotePrefetchScheduler(warmNote = warmNote)
        val createInboxNote = CreateInboxNote(noteWriteRepository, noteRegistryCache)
        val snoozeInboxNotes = SnoozeInboxNotes(
            FileInboxSnoozeRepository(syncRuntime.gitSyncMutex),
            noteRegistryCache,
            noteContentCache
        )
        val moveInboxNotes =
            MoveInboxNotes(noteWriteRepository, noteRegistryCache, noteContentCache)
        val markInboxEntriesDone = MarkInboxEntriesDone(
            FileInboxDoneRepository(syncRuntime.gitSyncMutex),
            noteRegistryCache,
            noteContentCache
        )
        val deleteInboxNotes = DeleteInboxNotes(
            writeRepository = noteWriteRepository,
            registryCache = noteRegistryCache
        )
        val noteEditing = NoteEditing(
            load = LoadEditableNote(noteRegistryCache, noteContentCache, flowOfWeek),
            save = SaveNote(noteWriteRepository, noteRegistryCache, noteContentCache, flowOfWeek),
            delete = DeleteNote(noteWriteRepository, noteRegistryCache, noteContentCache)
        )
        val setDatedNoteReadStatus = SetDatedNoteReadStatus(
            repository = noteWriteRepository,
            registryCache = noteRegistryCache,
            contentCache = noteContentCache
        )

        val loadTodayHub = LoadTodayHub(
            registryCache = noteRegistryCache,
            contentRepository = noteContentCache,
            noteflowRepository = noteflowRepository,
            parsedMarkdownCache = parsedMarkdownCache
        )
        val loadTodayHubRow = LoadTodayHubRow(noteContentCache, parsedMarkdownCache)
        val todayHubSnapshotStore = FileTodayHubSnapshotStore()

        val remoteSyncRepository = syncRuntime.remoteSyncRepository
        val loadSyncStatus = syncRuntime.loadSyncStatus
        val refreshRemoteSyncStatus = syncRuntime.refreshRemoteSyncStatus
        val buildSyncPreflight = syncRuntime.buildSyncPreflight
        val buildSafeSyncDiagnostic = syncRuntime.buildSafeSyncDiagnostic
        val recordLastSyncAttempt = syncRuntime.recordLastSyncAttempt
        val reconcileWorkspaceSyncBranch = syncRuntime.reconcileWorkspaceSyncBranch

        val localSettingsStore = DataStoreLocalSettingsStore(applicationContext)
        val vaultSettingsRepository = FileVaultSettingsRepository(
            applicationContext,
            localSettingsStore
        )
        val loadVaultSettings = LoadVaultSettings(vaultSettingsRepository)
        val saveVaultSettings = SaveVaultSettings(vaultSettingsRepository)
        val loadLocalSettings = LoadLocalSettings(localSettingsStore)
        val saveLocalSettings = SaveLocalSettings(localSettingsStore)
        val ensureDeviceInstanceId = EnsureDeviceInstanceId(localSettingsStore)

        val remoteSyncSettingsRepository = DefaultRemoteSyncSettingsRepository(
            workspaceStore = workspaceStore,
            credentialStore = credentialStore,
            remoteSyncRepository = remoteSyncRepository,
            gitSyncMutex = syncRuntime.gitSyncMutex,
            isCurrentWorkspace = { config -> workspaceStore.read() == config }
        )
        val loadRemoteSyncSettings = LoadRemoteSyncSettings(remoteSyncSettingsRepository)
        val saveRemoteSyncSettings = SaveRemoteSyncSettings(remoteSyncSettingsRepository)
        val updateSyncToken = UpdateSyncToken(remoteSyncSettingsRepository)
        val clearRemoteSyncSettings = ClearRemoteSyncSettings(remoteSyncSettingsRepository)
        val testRemoteConnection = TestRemoteConnection(remoteSyncSettingsRepository)

        val vaultSearchRepository = SqliteVaultSearchRepository(applicationContext)
        val repositories = buildRepositoryUseCases(
            applicationContext,
            syncRuntime,
            vaultSettingsRepository,
            vaultSearchRepository
        )
        val searchVault = SearchVault(vaultSearchRepository)
        val maintainVaultSearchIndex = MaintainVaultSearchIndex(vaultSearchRepository)
        val repairVaultSearchIndex = RepairVaultSearchIndex(vaultSearchRepository)
        val touchVaultSearchPaths = TouchVaultSearchPaths(vaultSearchRepository)

        // Only on a cold start: on rotation the same intent is redelivered and must not re-apply.
        if (savedInstanceState == null) {
            shareConsumer.consume(intent)
        }

        val okHttpClient = OkHttpClient()
        installImageLoader(okHttpClient)
        val binariesComposition = buildBinariesCompositionRoot(
            okHttpClient = okHttpClient,
            filesDir = filesDir,
            loadVaultSettings = loadVaultSettings
        )

        val linkPreviews = OkHttpLinkPreviewRepository(
            client = okHttpClient,
            cacheDirectory = { File(cacheDir, "link-previews") }
        )

        val boardUseCases = buildBoardUseCases(
            applicationContext,
            boardRepository,
            noteRegistryCache,
            noteWriteRepository,
            // AppRoot puts in the one of the active repository.
            DataStoreActiveTodayHubStore(applicationContext)
        )
        ColdStartTrace.markDiBuilt()
        val syncObservers = SyncObservers(
            AndroidNetworkStatus(applicationContext),
            UnpushedNoteCounter()
        )
        setContent {
            CompositionLocalProvider(
                LocalSyncObservers provides syncObservers,
                LocalBoardUseCases provides boardUseCases
            ) {
                AppRoot(
                    workspaceStore = workspaceStore,
                    bootCacheStore = bootCacheStore,
                    repositories = repositories,
                    filesDir = filesDir,
                    parsedMarkdownCache = parsedMarkdownCache,
                    linkPreviewRepository = linkPreviews,
                    loadInboxSummaries = loadInboxSummaries,
                    loadNoteForReading = loadNoteForReading,
                    notePrefetchScheduler = notePrefetchScheduler,
                    warmNote = warmNote,
                    createInboxNote = createInboxNote,
                    deleteInboxNotes = deleteInboxNotes,
                    inboxWrites = InboxWrites(
                        snoozeInboxNotes,
                        markInboxEntriesDone,
                        moveInboxNotes
                    ),
                    noteEditing = noteEditing,
                    setDatedNoteReadStatus = setDatedNoteReadStatus,
                    loadGitStatusSummary = loadGitStatusSummary,
                    loadTodayHub = loadTodayHub,
                    loadTodayHubRow = loadTodayHubRow,
                    todayHubSnapshotStore = todayHubSnapshotStore,
                    loadSyncStatus = loadSyncStatus,
                    refreshRemoteSyncStatus = refreshRemoteSyncStatus,
                    buildSyncPreflight = buildSyncPreflight,
                    buildSafeSyncDiagnostic = buildSafeSyncDiagnostic,
                    vaultSyncScheduler = syncRuntime.vaultSyncScheduler,
                    loadRemoteSyncSettings = loadRemoteSyncSettings,
                    saveRemoteSyncSettings = saveRemoteSyncSettings,
                    updateSyncToken = updateSyncToken,
                    clearRemoteSyncSettings = clearRemoteSyncSettings,
                    testRemoteConnection = testRemoteConnection,
                    reconcileWorkspaceSyncBranch = reconcileWorkspaceSyncBranch,
                    reportWeeklyPerformance = buildWeeklyPerformanceReporting(applicationContext),
                    loadVaultSettings = loadVaultSettings,
                    saveVaultSettings = saveVaultSettings,
                    loadLocalSettings = loadLocalSettings,
                    saveLocalSettings = saveLocalSettings,
                    ensureDeviceInstanceId = ensureDeviceInstanceId,
                    syncBinaries = binariesComposition.syncBinaries,
                    loadDownloadedBinaries = binariesComposition.loadDownloadedBinaries,
                    searchVault = searchVault,
                    maintainVaultSearchIndex = maintainVaultSearchIndex,
                    repairVaultSearchIndex = repairVaultSearchIndex,
                    touchVaultSearchPaths = touchVaultSearchPaths,
                    shareIntake = ShareIntake(
                        pendingShare = shareConsumer.pending.value,
                        fetchSharedPageTitle = FetchSharedPageTitle(
                            OkHttpPageTitleFetcher(okHttpClient)
                        ),
                        onShareHandled = shareConsumer::handled
                    ),
                    notificationOpen = notificationOpen,
                    deepLinkOpen = deepLinkOpen,
                    notificationsEnabled = notificationsEnabled,
                    onNotificationsEnabledChange = { value ->
                        lifecycleScope.launch {
                            PostSyncNotificationRefresh.setEnabled(syncRuntime, value).onSuccess {
                                notificationsEnabled = value
                                if (value && Build.VERSION.SDK_INT >= 33) {
                                    ActivityCompat.requestPermissions(
                                        this@MainActivity,
                                        arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                                        42
                                    )
                                }
                            }.onFailure {
                                Toast.makeText(
                                    this@MainActivity,
                                    "Could not update notifications",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    },
                    onLaunchSettled = {
                        if (keepSplashOnScreen) {
                            ColdStartTrace.markSettled()
                            keepSplashOnScreen = false
                        }
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        notificationOpen.receive(intent)
        deepLinkOpen.receive(intent)
        shareConsumer.consume(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        notificationOpen.save(outState)
        deepLinkOpen.save(outState)
    }

    private fun installImageLoader(okHttpClient: OkHttpClient) {
        Coil.setImageLoader(
            ImageLoader.Builder(applicationContext)
                .okHttpClient(okHttpClient)
                .memoryCache {
                    MemoryCache.Builder(applicationContext)
                        .maxSizePercent(0.20)
                        .build()
                }
                .diskCache {
                    DiskCache.Builder()
                        .directory(File(cacheDir, COIL_DISK_CACHE_DIR))
                        .maxSizeBytes(COIL_DISK_CACHE_MAX_SIZE_BYTES)
                        .build()
                }
                .respectCacheHeaders(false)
                .build()
        )
    }

    companion object {
        private const val COIL_DISK_CACHE_DIR = "coil-image-cache"
        private const val COIL_DISK_CACHE_MAX_SIZE_BYTES = 100L * 1024L * 1024L
    }
}
