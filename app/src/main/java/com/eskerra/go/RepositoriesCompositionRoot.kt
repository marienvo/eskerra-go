package com.eskerra.go

import android.content.Context
import com.eskerra.go.app.RepositoryUseCases
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.usecase.RemoveRepository
import com.eskerra.go.core.usecase.SwitchRepository
import com.eskerra.go.data.board.DataStoreRecentNotesStore
import com.eskerra.go.data.git.JGitWorkspaceRepository
import com.eskerra.go.data.notes.FileDraftStore
import com.eskerra.go.data.notifications.PostSyncNotificationRefresh
import com.eskerra.go.data.notifications.RepositoryNotifications
import com.eskerra.go.data.r2.BinaryManifestStore
import com.eskerra.go.data.search.SqliteVaultSearchRepository
import com.eskerra.go.data.sync.DataStoreSyncStateRepository
import com.eskerra.go.data.sync.SyncRuntime
import com.eskerra.go.data.todayhub.DataStoreActiveTodayHubStore
import com.eskerra.go.data.vault.FileVaultSettingsRepository
import com.eskerra.go.data.workspace.DefaultWorkspaceSetupCompletion
import com.eskerra.go.data.workspace.DefaultWorkspaceSetupRepository
import com.eskerra.go.data.workspace.WorkspacePaths
import java.io.File
import kotlinx.coroutines.launch

internal fun buildRepositoryUseCases(
    context: Context,
    runtime: SyncRuntime,
    vaultSettings: FileVaultSettingsRepository,
    search: SqliteVaultSearchRepository
): RepositoryUseCases {
    val store = runtime.workspaceStore
    fun setup(adds: Boolean, target: suspend () -> String) = DefaultWorkspaceSetupCompletion(
        setupRepository = DefaultWorkspaceSetupRepository(JGitWorkspaceRepository(), target),
        workspaceStore = store,
        credentialStore = runtime.credentialStore,
        gitSyncMutex = runtime.gitSyncMutex,
        addsRepository = adds
    )
    return RepositoryUseCases(
        stored = store.repositories,
        syncStateOf = runtime.syncStates::of,
        activeHubStoreOf = { DataStoreActiveTodayHubStore(context, it) },
        coordinator = runtime.coordinator,
        setUp = setup(adds = false) {
            store.read()?.relativePath ?: WorkspacePaths.DEFAULT_RELATIVE_PATH
        },
        add = setup(adds = true) { WorkspacePaths.newRelativePath() },
        switch = SwitchRepository(
            workspaceStore = store,
            gitSyncMutex = runtime.gitSyncMutex,
            activateCaches = {
                runtime.noteRegistryCache.activate(it)
                runtime.noteContentCache.evictAll()
            },
            silence = { RepositoryNotifications.silence(context, it) }
        ),
        remove = RemoveRepository(
            workspaceStore = store,
            gitSyncMutex = runtime.gitSyncMutex,
            forget = forgetSteps(context, runtime, vaultSettings, search)
        ),
        refreshNotifications = { config ->
            runtime.applicationScope.launch { PostSyncNotificationRefresh.refresh(runtime, config) }
        }
    )
}

/** Everything that is kept about a repository outside its own directory. */
private fun forgetSteps(
    context: Context,
    runtime: SyncRuntime,
    vaultSettings: FileVaultSettingsRepository,
    search: SqliteVaultSearchRepository
): List<suspend (WorkspaceConfig) -> Unit> {
    val filesDir = runtime.filesDir
    fun rootOf(config: WorkspaceConfig) = File(filesDir, config.relativePath)
    return listOf(
        { runtime.credentialStore.clear(it.relativePath).getOrThrow() },
        { vaultSettings.forget(rootOf(it)) },
        { search.forget(it, filesDir) },
        { FileDraftStore(filesDir, it).forgetAll() },
        { BinaryManifestStore(filesDir).forget(rootOf(it)) },
        { forgetSnapshots(filesDir, it) },
        { DataStoreActiveTodayHubStore(context, it.relativePath).forget() },
        { DataStoreRecentNotesStore(context).forget(it) },
        { RepositoryNotifications.forget(context, it) },
        {
            DataStoreSyncStateRepository(context, it.relativePath).forget()
            runtime.syncStates.forget(it.relativePath)
        }
    )
}

/** The first repository shares the directory of its snapshots with those of the others. */
private fun forgetSnapshots(filesDir: File, config: WorkspaceConfig) {
    val directory = WorkspacePaths.snapshotDirectory(filesDir, config.relativePath)
    if (WorkspacePaths.isAdded(config.relativePath)) {
        directory.deleteRecursively()
    } else {
        directory.listFiles().orEmpty().filter { it.isFile }.forEach { it.delete() }
    }
}
