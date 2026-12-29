package com.eskerra.go.data.workspace

import com.eskerra.go.core.model.WorkspaceConfig
import kotlinx.coroutines.flow.Flow

/** The repositories on this device and which of them is active (non-secret metadata only). */
data class StoredRepositories(
    val all: List<WorkspaceConfig> = emptyList(),
    val activePath: String? = null
) {
    val active: WorkspaceConfig? get() = all.firstOrNull { it.relativePath == activePath }

    /** The active one first: it is what the user is waiting for. */
    val activeFirst: List<WorkspaceConfig>
        get() = all.sortedByDescending { it.relativePath == activePath }

    fun find(relativePath: String): WorkspaceConfig? =
        all.firstOrNull { it.relativePath == relativePath }

    /** Adds [config] or replaces the one at its path. Only a first repository becomes active. */
    fun saved(config: WorkspaceConfig): StoredRepositories = StoredRepositories(
        all = if (find(config.relativePath) == null) {
            all + config
        } else {
            all.map { if (it.relativePath == config.relativePath) config else it }
        },
        activePath = activePath ?: config.relativePath
    )

    fun activated(relativePath: String): StoredRepositories {
        checkNotNull(find(relativePath)) { "Unknown repository" }
        return copy(activePath = relativePath)
    }

    fun removed(relativePath: String): StoredRepositories {
        check(relativePath != activePath) { "The active repository cannot be removed" }
        return copy(all = all.filterNot { it.relativePath == relativePath })
    }
}

/** Persists the repositories. A repository is identified by its [WorkspaceConfig.relativePath]. */
interface WorkspaceStore {
    val repositories: Flow<StoredRepositories>

    suspend fun readAll(): StoredRepositories

    /** The active repository. */
    suspend fun read(): WorkspaceConfig? = readAll().active

    /** Adds or updates one repository; see [StoredRepositories.saved]. */
    suspend fun save(config: WorkspaceConfig)
    suspend fun setActive(relativePath: String)
    suspend fun remove(relativePath: String)
    suspend fun clear()
}
