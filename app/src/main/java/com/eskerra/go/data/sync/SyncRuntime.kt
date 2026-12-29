package com.eskerra.go.data.sync

import android.content.Context
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.BootCacheStore
import com.eskerra.go.core.repository.VaultSyncScheduler
import com.eskerra.go.core.usecase.BuildSafeSyncDiagnostic
import com.eskerra.go.core.usecase.BuildSyncPreflight
import com.eskerra.go.core.usecase.LoadDesktopActivity
import com.eskerra.go.core.usecase.LoadSyncStatus
import com.eskerra.go.core.usecase.LoadVaultSettings
import com.eskerra.go.core.usecase.ManualSyncNow
import com.eskerra.go.core.usecase.ReconcileWorkspaceSyncBranch
import com.eskerra.go.core.usecase.RecordLastSyncAttempt
import com.eskerra.go.core.usecase.RefreshRemoteSyncStatus
import com.eskerra.go.core.usecase.VaultSyncCoordinator
import com.eskerra.go.data.credentials.AndroidKeystoreTokenCipher
import com.eskerra.go.data.credentials.CredentialStore
import com.eskerra.go.data.credentials.EncryptedCredentialStore
import com.eskerra.go.data.git.GitSyncMutex
import com.eskerra.go.data.git.JGitNoteCommitTimes
import com.eskerra.go.data.git.JGitRemoteSyncRepository
import com.eskerra.go.data.git.JGitWorkspaceRepository
import com.eskerra.go.data.notes.CoalescingNoteRegistryRepository
import com.eskerra.go.data.notes.CommitTimeLookup
import com.eskerra.go.data.notes.FileNoteContentRepository
import com.eskerra.go.data.notes.FileNoteRegistryRepository
import com.eskerra.go.data.notes.FileNoteRegistrySnapshotStore
import com.eskerra.go.data.notes.NoteContentCache
import com.eskerra.go.data.notes.NoteRegistryCache
import com.eskerra.go.data.notifications.NotificationAlarmCoordinator
import com.eskerra.go.data.notifications.NotificationAlarmScheduler
import com.eskerra.go.data.notifications.PostSyncNotificationRefresh
import com.eskerra.go.data.r2.R2BinaryObjectClient
import com.eskerra.go.data.r2.R2DesktopActivityRepository
import com.eskerra.go.data.vault.FileVaultSettingsRepository
import com.eskerra.go.data.workspace.DataStoreWorkspaceStore
import com.eskerra.go.data.workspace.WorkspaceStore
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient

interface SyncRuntimeProvider {
    val syncRuntime: SyncRuntime
}

class SyncRuntime(
    val context: Context? = null,
    val filesDir: File,
    val workspaceStore: WorkspaceStore,
    val bootCacheStore: BootCacheStore,
    val credentialStore: CredentialStore,
    val gitSyncMutex: GitSyncMutex,
    val syncStates: RepositorySyncStates,
    val remoteSyncRepository: JGitRemoteSyncRepository,
    val noteRegistryRepository: CoalescingNoteRegistryRepository,
    val noteRegistryCache: NoteRegistryCache,
    val noteContentCache: NoteContentCache,
    val loadSyncStatus: LoadSyncStatus,
    val refreshRemoteSyncStatus: RefreshRemoteSyncStatus,
    val buildSyncPreflight: BuildSyncPreflight,
    val buildSafeSyncDiagnostic: BuildSafeSyncDiagnostic,
    val recordLastSyncAttempt: RecordLastSyncAttempt,
    val reconcileWorkspaceSyncBranch: ReconcileWorkspaceSyncBranch,
    val manualSyncNow: ManualSyncNow,
    val vaultSyncScheduler: VaultSyncScheduler,
    val notificationAlarmCoordinator: NotificationAlarmCoordinator? = null
) {
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val coordinator by lazy { VaultSyncCoordinator(syncStates::syncable, vaultSyncScheduler) }

    companion object {
        fun create(context: Context, filesDir: File = context.filesDir): SyncRuntime {
            val workspaceStore = DataStoreWorkspaceStore(context)
            val credentialStore = EncryptedCredentialStore(
                filesDir = filesDir,
                tokenCipher = AndroidKeystoreTokenCipher()
            )
            val gitSyncMutex = GitSyncMutex()
            val syncStates = RepositorySyncStates(workspaceStore) { relativePath ->
                DataStoreSyncStateRepository(context, relativePath)
            }
            val isActive: suspend (WorkspaceConfig) -> Boolean = { config ->
                workspaceStore.read()?.relativePath == config.relativePath
            }

            val gitRepository = JGitWorkspaceRepository()
            val remoteSyncRepository = JGitRemoteSyncRepository(gitRepository)
            val loadSyncStatus = LoadSyncStatus(remoteSyncRepository)
            val refreshRemoteSyncStatus = RefreshRemoteSyncStatus(
                remoteSyncRepository = remoteSyncRepository,
                credentialStore = credentialStore,
                loadSyncStatus = loadSyncStatus
            )
            val buildSyncPreflight = BuildSyncPreflight(
                remoteSyncRepository = remoteSyncRepository,
                credentialStore = credentialStore
            )
            val buildSafeSyncDiagnostic = BuildSafeSyncDiagnostic(
                buildSyncPreflight = buildSyncPreflight,
                lastSyncStatusStore = workspaceStore
            )
            val recordLastSyncAttempt = RecordLastSyncAttempt(workspaceStore)

            val fileNoteRegistryRepository = FileNoteRegistryRepository()
            val noteRegistryRepository =
                CoalescingNoteRegistryRepository(fileNoteRegistryRepository)
            val noteRegistryCache = NoteRegistryCache(
                repository = noteRegistryRepository,
                snapshotStore = FileNoteRegistrySnapshotStore(),
                commitTimes = CommitTimeLookup(JGitNoteCommitTimes())
            )
            val noteContentCache = NoteContentCache(FileNoteContentRepository())

            val reconcileWorkspaceSyncBranch = ReconcileWorkspaceSyncBranch(
                workspaceStore = workspaceStore,
                credentialStore = credentialStore,
                remoteSyncRepository = remoteSyncRepository,
                gitSyncMutex = gitSyncMutex
            )

            val manualSyncNow = ManualSyncNow(
                remoteSyncRepository = remoteSyncRepository,
                credentialStore = credentialStore,
                registryCache = noteRegistryCache,
                contentCache = noteContentCache,
                loadSyncStatus = loadSyncStatus,
                reconcileWorkspaceSyncBranch = reconcileWorkspaceSyncBranch,
                gitSyncMutex = gitSyncMutex,
                recordLocalChanges = { config, paths ->
                    if (isActive(config)) {
                        PostSyncNotificationRefresh.recordLocalChanges(context, config, paths)
                    }
                },
                isCurrentWorkspace = { config ->
                    workspaceStore.readAll().find(config.relativePath) == config
                },
                isActive = isActive
            )

            val vaultSyncScheduler = WorkManagerVaultSyncScheduler(
                context = context,
                syncStates = syncStates::syncable
            )
            val notificationAlarmCoordinator = NotificationAlarmCoordinator(
                context = context,
                filesDir = filesDir,
                loadDesktopActivity = LoadDesktopActivity(
                    R2DesktopActivityRepository(R2BinaryObjectClient(OkHttpClient())),
                    LoadVaultSettings(FileVaultSettingsRepository(context))
                )::invoke,
                scheduler = NotificationAlarmScheduler(context),
                gitSyncMutex = gitSyncMutex,
                isCurrentWorkspace = { current -> workspaceStore.read() == current }
            )

            return SyncRuntime(
                context = context,
                filesDir = filesDir,
                workspaceStore = workspaceStore,
                bootCacheStore = workspaceStore,
                credentialStore = credentialStore,
                gitSyncMutex = gitSyncMutex,
                syncStates = syncStates,
                remoteSyncRepository = remoteSyncRepository,
                noteRegistryRepository = noteRegistryRepository,
                noteRegistryCache = noteRegistryCache,
                noteContentCache = noteContentCache,
                loadSyncStatus = loadSyncStatus,
                refreshRemoteSyncStatus = refreshRemoteSyncStatus,
                buildSyncPreflight = buildSyncPreflight,
                buildSafeSyncDiagnostic = buildSafeSyncDiagnostic,
                recordLastSyncAttempt = recordLastSyncAttempt,
                reconcileWorkspaceSyncBranch = reconcileWorkspaceSyncBranch,
                manualSyncNow = manualSyncNow,
                vaultSyncScheduler = vaultSyncScheduler,
                notificationAlarmCoordinator = notificationAlarmCoordinator
            )
        }
    }
}
