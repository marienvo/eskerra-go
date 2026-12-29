package com.eskerra.go.data.workspace

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.eskerra.go.core.model.GateFingerprint
import com.eskerra.go.core.model.LastSyncStatus
import com.eskerra.go.core.model.SyncAttemptOutcome
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.BootCacheStore
import com.eskerra.go.core.repository.LastSyncStatusStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.workspaceDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "workspace_config"
)

private object WorkspacePreferenceKeys {
    val repositories = stringPreferencesKey("repositories")
    val activeRepository = stringPreferencesKey("active_repository")
    val gateFingerprint = stringPreferencesKey("gate_fingerprint")

    // Written before the app knew more than one repository; read once, then replaced.
    val name = stringPreferencesKey("workspace_name")
    val relativePath = stringPreferencesKey("workspace_relative_path")
    val remoteUri = stringPreferencesKey("workspace_remote_uri")
    val branch = stringPreferencesKey("workspace_branch")
    val setupCompletedAt = longPreferencesKey("workspace_setup_completed_at")

    fun lastSyncAttemptAt(relativePath: String) =
        longPreferencesKey(WorkspacePaths.scopedKey("last_sync_attempt_at", relativePath))

    fun lastSyncOutcome(relativePath: String) =
        stringPreferencesKey(WorkspacePaths.scopedKey("last_sync_outcome", relativePath))

    fun lastSyncErrorCategory(relativePath: String) =
        stringPreferencesKey(WorkspacePaths.scopedKey("last_sync_error_category", relativePath))
}

/** Preferences DataStore-backed repository, sync, and boot cache persistence. Non-secret only. */
class DataStoreWorkspaceStore(private val dataStore: DataStore<Preferences>) :
    WorkspaceStore,
    LastSyncStatusStore,
    BootCacheStore {

    constructor(context: Context) : this(context.applicationContext.workspaceDataStore)

    companion object {
        /** Keys persisted by this store. No token, password, or credential keys. */
        val NON_SECRET_PREFERENCE_KEY_NAMES = setOf(
            "repositories",
            "active_repository",
            "workspace_name",
            "workspace_relative_path",
            "workspace_remote_uri",
            "workspace_branch",
            "workspace_setup_completed_at",
            "last_sync_attempt_at",
            "last_sync_outcome",
            "last_sync_error_category",
            "gate_fingerprint"
        )
    }

    override suspend fun readFingerprint(): GateFingerprint? =
        dataStore.data.first()[WorkspacePreferenceKeys.gateFingerprint]?.let(::GateFingerprint)

    override suspend fun saveFingerprint(fingerprint: GateFingerprint) {
        dataStore.edit { prefs ->
            prefs[WorkspacePreferenceKeys.gateFingerprint] = fingerprint.value
        }
    }

    override suspend fun clearFingerprint() {
        dataStore.edit { prefs ->
            prefs.remove(WorkspacePreferenceKeys.gateFingerprint)
        }
    }

    override val repositories: Flow<StoredRepositories> =
        dataStore.data.map { it.toRepositories() }.distinctUntilChanged()

    override suspend fun readAll(): StoredRepositories = dataStore.data.first().toRepositories()

    override suspend fun save(config: WorkspaceConfig) = change { it.saved(config) }

    override suspend fun setActive(relativePath: String) = change { it.activated(relativePath) }

    override suspend fun remove(relativePath: String) {
        dataStore.edit { prefs ->
            prefs.write(prefs.toRepositories().removed(relativePath))
            prefs.remove(WorkspacePreferenceKeys.lastSyncAttemptAt(relativePath))
            prefs.remove(WorkspacePreferenceKeys.lastSyncOutcome(relativePath))
            prefs.remove(WorkspacePreferenceKeys.lastSyncErrorCategory(relativePath))
        }
    }

    override suspend fun clear() {
        dataStore.edit { it.clear() }
    }

    private suspend fun change(transform: (StoredRepositories) -> StoredRepositories) {
        dataStore.edit { prefs -> prefs.write(transform(prefs.toRepositories())) }
    }

    private fun MutablePreferences.write(repositories: StoredRepositories) {
        this[WorkspacePreferenceKeys.repositories] =
            StoredRepositoriesCodec.encode(repositories.all)
        val active = repositories.activePath
        if (active == null) {
            remove(WorkspacePreferenceKeys.activeRepository)
        } else {
            this[WorkspacePreferenceKeys.activeRepository] = active
        }
        remove(WorkspacePreferenceKeys.name)
        remove(WorkspacePreferenceKeys.relativePath)
        remove(WorkspacePreferenceKeys.remoteUri)
        remove(WorkspacePreferenceKeys.branch)
        remove(WorkspacePreferenceKeys.setupCompletedAt)
    }

    override suspend fun readLastSyncStatus(relativePath: String): LastSyncStatus? {
        val prefs = dataStore.data.first()
        val attemptedAt =
            prefs[WorkspacePreferenceKeys.lastSyncAttemptAt(relativePath)] ?: return null
        val outcomeRaw = prefs[WorkspacePreferenceKeys.lastSyncOutcome(relativePath)] ?: return null
        val outcome = runCatching { SyncAttemptOutcome.valueOf(outcomeRaw) }.getOrNull()
            ?: return null
        return LastSyncStatus(
            attemptedAtEpochMs = attemptedAt,
            outcome = outcome,
            errorCategory = prefs[WorkspacePreferenceKeys.lastSyncErrorCategory(relativePath)]
        )
    }

    override suspend fun saveLastSyncStatus(relativePath: String, status: LastSyncStatus) {
        val errorKey = WorkspacePreferenceKeys.lastSyncErrorCategory(relativePath)
        dataStore.edit { prefs ->
            prefs[WorkspacePreferenceKeys.lastSyncAttemptAt(relativePath)] =
                status.attemptedAtEpochMs
            prefs[WorkspacePreferenceKeys.lastSyncOutcome(relativePath)] = status.outcome.name
            if (status.errorCategory.isNullOrBlank()) {
                prefs.remove(errorKey)
            } else {
                prefs[errorKey] = status.errorCategory
            }
        }
    }

    private fun Preferences.toRepositories(): StoredRepositories {
        val stored = this[WorkspacePreferenceKeys.repositories]
        if (stored == null) {
            val single = toLegacyConfig() ?: return StoredRepositories()
            return StoredRepositories(listOf(single), single.relativePath)
        }
        return StoredRepositories(
            StoredRepositoriesCodec.decode(stored),
            this[WorkspacePreferenceKeys.activeRepository]
        )
    }

    private fun Preferences.toLegacyConfig(): WorkspaceConfig? {
        val name = this[WorkspacePreferenceKeys.name] ?: return null
        val relativePath = this[WorkspacePreferenceKeys.relativePath] ?: return null
        val branch = this[WorkspacePreferenceKeys.branch] ?: return null
        val setupCompletedAt = this[WorkspacePreferenceKeys.setupCompletedAt] ?: return null
        val remoteUriRaw = this[WorkspacePreferenceKeys.remoteUri].orEmpty()
        return WorkspaceConfig(
            name = name,
            relativePath = relativePath,
            remoteUri = remoteUriRaw.ifBlank { null },
            branch = branch,
            setupCompletedAtEpochMs = setupCompletedAt
        )
    }
}
