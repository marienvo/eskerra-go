package com.eskerra.go.data.sync

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import com.eskerra.go.core.model.DurableSyncRecord
import com.eskerra.go.core.model.DurableSyncStatus
import com.eskerra.go.core.model.completed
import com.eskerra.go.core.model.requested
import com.eskerra.go.core.model.withStatus
import com.eskerra.go.core.repository.SyncStateRepository
import com.eskerra.go.data.workspace.WorkspacePaths
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.syncStateDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "sync_state"
)

/** The sync state of the repository at [relativePath]. All of them share one file. */
class DataStoreSyncStateRepository(
    private val dataStore: DataStore<Preferences>,
    relativePath: String = WorkspacePaths.DEFAULT_RELATIVE_PATH
) : SyncStateRepository {

    private val keys = SyncStateKeys(relativePath)

    constructor(context: Context, relativePath: String) :
        this(context.applicationContext.syncStateDataStore, relativePath)

    suspend fun forget() {
        dataStore.edit { prefs -> keys.all.forEach { prefs.remove(it) } }
    }

    override val record: Flow<DurableSyncRecord> = dataStore.data.map { prefs ->
        keys.read(prefs)
    }.distinctUntilChanged()

    override suspend fun getRecord(): DurableSyncRecord = record.first()

    override suspend fun markGenerationRequested(nowEpochMs: Long, delayMs: Long): Long =
        transition { it.requested(nowEpochMs, delayMs) }.requestedGeneration

    override suspend fun markGenerationCompleted(
        snapshot: Long,
        completedAtEpochMs: Long,
        confirmed: Boolean
    ) {
        transition { it.completed(snapshot, completedAtEpochMs, confirmed) }
    }

    override suspend fun updateStatus(status: DurableSyncStatus) {
        transition { it.withStatus(status) }
    }

    private suspend fun transition(
        change: (DurableSyncRecord) -> DurableSyncRecord
    ): DurableSyncRecord {
        lateinit var next: DurableSyncRecord
        dataStore.edit { prefs ->
            next = change(keys.read(prefs))
            keys.write(prefs, next)
        }
        return next
    }

    override suspend fun updateRunningStep(step: String) {
        dataStore.edit { prefs ->
            val currentStatus = keys.read(prefs).status
            if (currentStatus is DurableSyncStatus.Running) {
                prefs[keys.statusParamString] = step
            }
        }
    }

    override suspend fun reconcileOrphanedRunning(hasActiveWorker: Boolean) {
        dataStore.edit { prefs ->
            val currentRecord = keys.read(prefs)
            if (currentRecord.status is DurableSyncStatus.Running && !hasActiveWorker) {
                keys.writeStatus(prefs, DurableSyncStatus.Pending)
            }
        }
    }
}
