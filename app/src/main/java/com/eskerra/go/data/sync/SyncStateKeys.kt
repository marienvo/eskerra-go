package com.eskerra.go.data.sync

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.eskerra.go.core.model.DurableSyncRecord
import com.eskerra.go.core.model.DurableSyncStatus
import com.eskerra.go.data.workspace.WorkspacePaths

/** How the [DurableSyncRecord] of one repository is stored. */
internal class SyncStateKeys(relativePath: String) {
    private val scoped: (String) -> String = { WorkspacePaths.scopedKey(it, relativePath) }

    val requestedGeneration = longPreferencesKey(scoped("requested_generation"))
    val completedGeneration = longPreferencesKey(scoped("completed_generation"))
    val statusType = stringPreferencesKey(scoped("status_type"))
    val statusParamString = stringPreferencesKey(scoped("status_param_string"))
    val statusParamLong = longPreferencesKey(scoped("status_param_long"))

    val firstUnsyncedAt = longPreferencesKey(scoped("first_unsynced_at"))
    val pushDueAt = longPreferencesKey(scoped("push_due_at"))
    val lastSyncedAt = longPreferencesKey(scoped("last_synced_at"))
    val actionRequired = stringPreferencesKey(scoped("action_required"))
    val attemptFailed = booleanPreferencesKey(scoped("attempt_failed"))

    fun read(prefs: Preferences): DurableSyncRecord {
        val requested = prefs[requestedGeneration] ?: 0L
        val completed = prefs[completedGeneration] ?: 0L
        val type = prefs[statusType] ?: TYPE_SYNCED
        val paramString = prefs[statusParamString] ?: ""
        val paramLong = prefs[statusParamLong] ?: 0L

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
            firstUnsyncedAtEpochMs = prefs[firstUnsyncedAt] ?: 0L,
            pushDueAtEpochMs = prefs[pushDueAt] ?: 0L,
            lastSyncedAtEpochMs = prefs[lastSyncedAt] ?: 0L,
            actionRequired = prefs[actionRequired],
            attemptFailed = prefs[attemptFailed] ?: false
        )
    }

    fun write(prefs: MutablePreferences, record: DurableSyncRecord) {
        prefs[requestedGeneration] = record.requestedGeneration
        prefs[completedGeneration] = record.completedGeneration
        prefs[firstUnsyncedAt] = record.firstUnsyncedAtEpochMs
        prefs[pushDueAt] = record.pushDueAtEpochMs
        prefs[lastSyncedAt] = record.lastSyncedAtEpochMs
        val action = record.actionRequired
        if (action == null) {
            prefs.remove(actionRequired)
        } else {
            prefs[actionRequired] = action
        }
        prefs[attemptFailed] = record.attemptFailed
        writeStatus(prefs, record.status)
    }

    fun writeStatus(prefs: MutablePreferences, status: DurableSyncStatus) {
        when (status) {
            is DurableSyncStatus.Pending -> {
                prefs[statusType] = TYPE_PENDING
                prefs.remove(statusParamString)
                prefs.remove(statusParamLong)
            }
            is DurableSyncStatus.Running -> {
                prefs[statusType] = TYPE_RUNNING
                prefs[statusParamString] = status.step
                prefs[statusParamLong] = status.startedAtEpochMs
            }
            is DurableSyncStatus.Retrying -> {
                prefs[statusType] = TYPE_RETRYING
                prefs[statusParamString] = status.reason
                prefs[statusParamLong] = status.nextAttemptAtEpochMs
            }
            is DurableSyncStatus.Synced -> {
                prefs[statusType] = TYPE_SYNCED
                prefs.remove(statusParamString)
                prefs[statusParamLong] = status.completedAtEpochMs
            }
            is DurableSyncStatus.Blocked -> {
                prefs[statusType] = TYPE_BLOCKED
                prefs[statusParamString] = status.reason
                prefs.remove(statusParamLong)
            }
        }
    }

    val all: List<Preferences.Key<*>> = listOf(
        requestedGeneration,
        completedGeneration,
        statusType,
        statusParamString,
        statusParamLong,
        firstUnsyncedAt,
        pushDueAt,
        lastSyncedAt,
        actionRequired,
        attemptFailed
    )

    private companion object {
        const val TYPE_PENDING = "PENDING"
        const val TYPE_RUNNING = "RUNNING"
        const val TYPE_RETRYING = "RETRYING"
        const val TYPE_SYNCED = "SYNCED"
        const val TYPE_BLOCKED = "BLOCKED"
    }
}
