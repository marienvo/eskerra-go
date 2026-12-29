package com.eskerra.go.data.workspace

import com.eskerra.go.core.model.GateFingerprint
import com.eskerra.go.core.model.LastSyncStatus
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.BootCacheStore
import com.eskerra.go.core.repository.LastSyncStatusStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** In-memory [WorkspaceStore], [LastSyncStatusStore], and [BootCacheStore] for JVM tests. */
class FakeWorkspaceStore :
    WorkspaceStore,
    LastSyncStatusStore,
    BootCacheStore {
    private val stored = MutableStateFlow(StoredRepositories())
    private val lastSyncStatuses = mutableMapOf<String, LastSyncStatus>()
    private var fingerprint: GateFingerprint? = null

    override val repositories: Flow<StoredRepositories> = stored

    override suspend fun readAll(): StoredRepositories = stored.value

    override suspend fun save(config: WorkspaceConfig) = stored.update { it.saved(config) }

    override suspend fun setActive(relativePath: String) =
        stored.update { it.activated(relativePath) }

    override suspend fun remove(relativePath: String) = stored.update { it.removed(relativePath) }

    override suspend fun clear() {
        stored.value = StoredRepositories()
        lastSyncStatuses.clear()
    }

    override suspend fun readLastSyncStatus(relativePath: String): LastSyncStatus? =
        lastSyncStatuses[relativePath]

    override suspend fun saveLastSyncStatus(relativePath: String, status: LastSyncStatus) {
        lastSyncStatuses[relativePath] = status
    }

    override suspend fun readFingerprint(): GateFingerprint? = fingerprint

    override suspend fun saveFingerprint(fingerprint: GateFingerprint) {
        this.fingerprint = fingerprint
    }

    override suspend fun clearFingerprint() {
        fingerprint = null
    }
}
