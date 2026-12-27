package com.eskerra.go.core.model

sealed interface DurableSyncStatus {
    data object Pending : DurableSyncStatus
    data class Running(val step: String, val startedAtEpochMs: Long) : DurableSyncStatus
    data class Retrying(val reason: String, val nextAttemptAtEpochMs: Long) : DurableSyncStatus
    data class Synced(val completedAtEpochMs: Long) : DurableSyncStatus
    data class Blocked(val reason: String) : DurableSyncStatus
}

/** Times are epoch milliseconds, with 0 for "not applicable". */
data class DurableSyncRecord(
    val requestedGeneration: Long = 0L,
    val completedGeneration: Long = 0L,
    val status: DurableSyncStatus = DurableSyncStatus.Synced(0L),
    val firstUnsyncedAtEpochMs: Long = 0L,
    /** When the pending request is meant to be pushed; in the future while saves are bundled. */
    val pushDueAtEpochMs: Long = 0L,
    /** When a sync last confirmed that the workspace matched the remote. */
    val lastSyncedAtEpochMs: Long = 0L,
    /** Set by a blocked sync and only cleared by a successful one, so a retry does not hide it. */
    val actionRequired: String? = null,
    val attemptFailed: Boolean = false
) {
    val isPending: Boolean get() = requestedGeneration > completedGeneration
}
