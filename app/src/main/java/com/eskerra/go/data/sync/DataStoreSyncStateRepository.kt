package com.eskerra.go.data.sync

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.eskerra.go.core.model.DurableSyncRecord
import com.eskerra.go.core.model.DurableSyncStatus
import com.eskerra.go.core.model.completed
import com.eskerra.go.core.model.requested
import com.eskerra.go.core.model.withStatus
import com.eskerra.go.core.repository.SyncStateRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.syncStateDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "sync_state"
)

class DataStoreSyncStateRepository(private val dataStore: DataStore<Preferences>) :
    SyncStateRepository {

    constructor(context: Context) : this(context.applicationContext.syncStateDataStore)

    override val record: Flow<DurableSyncRecord> = dataStore.data.map { prefs ->
        prefs.toDurableSyncRecord()
    }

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
            next = change(prefs.toDurableSyncRecord())
            prefs.writeRecord(next)
        }
        return next
    }

    override suspend fun updateRunningStep(step: String) {
        dataStore.edit { prefs ->
            val currentStatus = prefs.toDurableSyncRecord().status
            if (currentStatus is DurableSyncStatus.Running) {
                prefs[KEY_STATUS_PARAM_STRING] = step
            }
        }
    }

    override suspend fun reconcileOrphanedRunning(hasActiveWorker: Boolean) {
        dataStore.edit { prefs ->
            val currentRecord = prefs.toDurableSyncRecord()
            if (currentRecord.status is DurableSyncStatus.Running && !hasActiveWorker) {
                prefs.writeStatus(DurableSyncStatus.Pending)
            }
        }
    }

    private companion object {
        val KEY_REQUESTED_GENERATION = longPreferencesKey("requested_generation")
        val KEY_COMPLETED_GENERATION = longPreferencesKey("completed_generation")
        val KEY_STATUS_TYPE = stringPreferencesKey("status_type")
        val KEY_STATUS_PARAM_STRING = stringPreferencesKey("status_param_string")
        val KEY_STATUS_PARAM_LONG = longPreferencesKey("status_param_long")

        val KEY_FIRST_UNSYNCED_AT = longPreferencesKey("first_unsynced_at")
        val KEY_PUSH_DUE_AT = longPreferencesKey("push_due_at")
        val KEY_LAST_SYNCED_AT = longPreferencesKey("last_synced_at")
        val KEY_ACTION_REQUIRED = stringPreferencesKey("action_required")
        val KEY_ATTEMPT_FAILED = booleanPreferencesKey("attempt_failed")

        const val TYPE_PENDING = "PENDING"
        const val TYPE_RUNNING = "RUNNING"
        const val TYPE_RETRYING = "RETRYING"
        const val TYPE_SYNCED = "SYNCED"
        const val TYPE_BLOCKED = "BLOCKED"

        fun Preferences.toDurableSyncRecord(): DurableSyncRecord {
            val requested = this[KEY_REQUESTED_GENERATION] ?: 0L
            val completed = this[KEY_COMPLETED_GENERATION] ?: 0L
            val type = this[KEY_STATUS_TYPE] ?: TYPE_SYNCED
            val paramString = this[KEY_STATUS_PARAM_STRING] ?: ""
            val paramLong = this[KEY_STATUS_PARAM_LONG] ?: 0L

            val status = when (type) {
                TYPE_PENDING -> DurableSyncStatus.Pending
                TYPE_RUNNING -> DurableSyncStatus.Running(paramString, paramLong)
                TYPE_RETRYING -> DurableSyncStatus.Retrying(paramString, paramLong)
                TYPE_BLOCKED -> DurableSyncStatus.Blocked(paramString)
                else -> DurableSyncStatus.Synced(paramLong)
            }
            return DurableSyncRecord(
                requestedGeneration = requested,
                completedGeneration = completed,
                status = status,
                firstUnsyncedAtEpochMs = this[KEY_FIRST_UNSYNCED_AT] ?: 0L,
                pushDueAtEpochMs = this[KEY_PUSH_DUE_AT] ?: 0L,
                lastSyncedAtEpochMs = this[KEY_LAST_SYNCED_AT] ?: 0L,
                actionRequired = this[KEY_ACTION_REQUIRED],
                attemptFailed = this[KEY_ATTEMPT_FAILED] ?: false
            )
        }

        fun MutablePreferences.writeRecord(record: DurableSyncRecord) {
            this[KEY_REQUESTED_GENERATION] = record.requestedGeneration
            this[KEY_COMPLETED_GENERATION] = record.completedGeneration
            this[KEY_FIRST_UNSYNCED_AT] = record.firstUnsyncedAtEpochMs
            this[KEY_PUSH_DUE_AT] = record.pushDueAtEpochMs
            this[KEY_LAST_SYNCED_AT] = record.lastSyncedAtEpochMs
            val action = record.actionRequired
            if (action == null) {
                remove(KEY_ACTION_REQUIRED)
            } else {
                this[KEY_ACTION_REQUIRED] = action
            }
            this[KEY_ATTEMPT_FAILED] = record.attemptFailed
            writeStatus(record.status)
        }

        fun MutablePreferences.writeStatus(status: DurableSyncStatus) {
            when (status) {
                is DurableSyncStatus.Pending -> {
                    this[KEY_STATUS_TYPE] = TYPE_PENDING
                    remove(KEY_STATUS_PARAM_STRING)
                    remove(KEY_STATUS_PARAM_LONG)
                }
                is DurableSyncStatus.Running -> {
                    this[KEY_STATUS_TYPE] = TYPE_RUNNING
                    this[KEY_STATUS_PARAM_STRING] = status.step
                    this[KEY_STATUS_PARAM_LONG] = status.startedAtEpochMs
                }
                is DurableSyncStatus.Retrying -> {
                    this[KEY_STATUS_TYPE] = TYPE_RETRYING
                    this[KEY_STATUS_PARAM_STRING] = status.reason
                    this[KEY_STATUS_PARAM_LONG] = status.nextAttemptAtEpochMs
                }
                is DurableSyncStatus.Synced -> {
                    this[KEY_STATUS_TYPE] = TYPE_SYNCED
                    remove(KEY_STATUS_PARAM_STRING)
                    this[KEY_STATUS_PARAM_LONG] = status.completedAtEpochMs
                }
                is DurableSyncStatus.Blocked -> {
                    this[KEY_STATUS_TYPE] = TYPE_BLOCKED
                    this[KEY_STATUS_PARAM_STRING] = status.reason
                    remove(KEY_STATUS_PARAM_LONG)
                }
            }
        }
    }
}
