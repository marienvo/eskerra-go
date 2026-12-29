package com.eskerra.go.data.sync

import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.SyncStateRepository
import com.eskerra.go.data.workspace.WorkspaceStore
import java.util.concurrent.ConcurrentHashMap

/**
 * The sync state of every repository. Each has a record of its own, so a repository that needs the
 * user's attention never holds up another one.
 */
class RepositorySyncStates(
    private val workspaceStore: WorkspaceStore,
    private val create: (relativePath: String) -> SyncStateRepository
) {
    private val states = ConcurrentHashMap<String, SyncStateRepository>()

    fun of(relativePath: String): SyncStateRepository = states.getOrPut(relativePath) {
        create(relativePath)
    }

    /** Every repository that can sync, the active one first. */
    suspend fun syncable(): List<SyncStateRepository> = workspaceStore.readAll().activeFirst
        .filter(WorkspaceConfig::hasRemote)
        .map { of(it.relativePath) }

    fun forget(relativePath: String) {
        states.remove(relativePath)
    }
}

internal val WorkspaceConfig.hasRemote: Boolean get() = !remoteUri.isNullOrBlank()
