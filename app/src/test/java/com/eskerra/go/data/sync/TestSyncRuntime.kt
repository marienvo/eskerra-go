package com.eskerra.go.data.sync

import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.SyncStateRepository
import com.eskerra.go.core.repository.VaultSyncScheduler
import com.eskerra.go.core.usecase.BuildSafeSyncDiagnostic
import com.eskerra.go.core.usecase.BuildSyncPreflight
import com.eskerra.go.core.usecase.LoadSyncStatus
import com.eskerra.go.core.usecase.ManualSyncNow
import com.eskerra.go.core.usecase.ReconcileWorkspaceSyncBranch
import com.eskerra.go.core.usecase.RecordLastSyncAttempt
import com.eskerra.go.core.usecase.RefreshRemoteSyncStatus
import com.eskerra.go.data.credentials.FakeCredentialStore
import com.eskerra.go.data.git.GitSyncMutex
import com.eskerra.go.data.git.JGitRemoteSyncRepository
import com.eskerra.go.data.git.JGitWorkspaceRepository
import com.eskerra.go.data.notes.CoalescingNoteRegistryRepository
import com.eskerra.go.data.notes.FileNoteContentRepository
import com.eskerra.go.data.notes.FileNoteRegistryRepository
import com.eskerra.go.data.notes.NoteContentCache
import com.eskerra.go.data.notes.NoteRegistryCache
import com.eskerra.go.data.workspace.FakeWorkspaceStore
import java.io.File
import kotlinx.coroutines.runBlocking

/** A runtime on real Git and files, without Android. The first of [repositories] is active. */
internal fun testSyncRuntime(
    filesDir: File,
    repositories: List<WorkspaceConfig>,
    scheduler: VaultSyncScheduler,
    stateOf: (relativePath: String) -> SyncStateRepository
): SyncRuntime {
    val workspaceStore = FakeWorkspaceStore()
    runBlocking { repositories.forEach { workspaceStore.save(it) } }
    val gitRepo = JGitWorkspaceRepository()
    val credentials = FakeCredentialStore()
    val gitSyncMutex = GitSyncMutex()
    val remoteSync = JGitRemoteSyncRepository(gitRepo)
    val loadSyncStatus = LoadSyncStatus(remoteSync)
    val refreshRemoteSyncStatus =
        RefreshRemoteSyncStatus(remoteSync, credentials, loadSyncStatus)
    val buildSyncPreflight = BuildSyncPreflight(remoteSync, credentials)
    val buildSafeSyncDiagnostic = BuildSafeSyncDiagnostic(buildSyncPreflight, workspaceStore)
    val recordLastSyncAttempt = RecordLastSyncAttempt(workspaceStore)

    val fileRegistry = FileNoteRegistryRepository()
    val coalescing = CoalescingNoteRegistryRepository(fileRegistry)
    val noteRegistryCache = NoteRegistryCache(coalescing)
    val noteContentCache = NoteContentCache(FileNoteContentRepository())
    val reconcileBranch = ReconcileWorkspaceSyncBranch(
        workspaceStore = workspaceStore,
        credentialStore = credentials,
        remoteSyncRepository = remoteSync,
        gitSyncMutex = gitSyncMutex
    )
    val manualSync = ManualSyncNow(
        remoteSyncRepository = remoteSync,
        credentialStore = credentials,
        registryCache = noteRegistryCache,
        contentCache = noteContentCache,
        loadSyncStatus = loadSyncStatus,
        reconcileWorkspaceSyncBranch = reconcileBranch,
        gitSyncMutex = gitSyncMutex
    )

    return SyncRuntime(
        context = null,
        filesDir = filesDir,
        workspaceStore = workspaceStore,
        bootCacheStore = workspaceStore,
        credentialStore = credentials,
        gitSyncMutex = gitSyncMutex,
        syncStates = RepositorySyncStates(workspaceStore) { stateOf(it) },
        remoteSyncRepository = remoteSync,
        noteRegistryRepository = coalescing,
        noteRegistryCache = noteRegistryCache,
        noteContentCache = noteContentCache,
        loadSyncStatus = loadSyncStatus,
        refreshRemoteSyncStatus = refreshRemoteSyncStatus,
        buildSyncPreflight = buildSyncPreflight,
        buildSafeSyncDiagnostic = buildSafeSyncDiagnostic,
        recordLastSyncAttempt = recordLastSyncAttempt,
        reconcileWorkspaceSyncBranch = reconcileBranch,
        manualSyncNow = manualSync,
        vaultSyncScheduler = scheduler
    )
}
