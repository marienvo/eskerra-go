package com.eskerra.go.core.model

/** Saves within this time of each other are pushed together. */
const val PUSH_DEBOUNCE_MS = 30_000L

/** Continuous saving never postpones a push longer than this. */
const val MAX_PUSH_WAIT_MS = 120_000L

/** A new sync request, to be pushed after [delayMs] without further requests. */
fun DurableSyncRecord.requested(nowEpochMs: Long, delayMs: Long): DurableSyncRecord {
    val first = firstUnsyncedAtEpochMs.takeIf { isPending && it > 0L } ?: nowEpochMs
    // A request nobody picked up yet stays overdue; more saves must not reset that.
    val waiting = isPending && status !is DurableSyncStatus.Running
    val overdue = pushDueAtEpochMs.takeIf { waiting && it in 1L..nowEpochMs }
    val due = overdue ?: if (delayMs <= 0L) {
        nowEpochMs
    } else {
        minOf(nowEpochMs + delayMs, first + MAX_PUSH_WAIT_MS)
    }
    val busy = status is DurableSyncStatus.Running || status is DurableSyncStatus.Retrying
    return copy(
        requestedGeneration = requestedGeneration + 1L,
        status = if (busy) status else DurableSyncStatus.Pending,
        firstUnsyncedAtEpochMs = first,
        pushDueAtEpochMs = due
    )
}

/**
 * A sync that covered every request up to [snapshot]. [confirmed] is false when there was no remote
 * to compare with.
 */
fun DurableSyncRecord.completed(
    snapshot: Long,
    completedAtEpochMs: Long,
    confirmed: Boolean
): DurableSyncRecord {
    val completed = maxOf(completedGeneration, snapshot)
    val all = completed >= requestedGeneration
    return copy(
        completedGeneration = completed,
        status = if (all) {
            DurableSyncStatus.Synced(completedAtEpochMs)
        } else {
            DurableSyncStatus.Pending
        },
        firstUnsyncedAtEpochMs = if (all) 0L else completedAtEpochMs,
        pushDueAtEpochMs = if (all) 0L else pushDueAtEpochMs,
        lastSyncedAtEpochMs = if (confirmed) completedAtEpochMs else lastSyncedAtEpochMs,
        actionRequired = null,
        attemptFailed = false
    )
}

fun DurableSyncRecord.withStatus(next: DurableSyncStatus): DurableSyncRecord = copy(
    status = next,
    actionRequired = (next as? DurableSyncStatus.Blocked)?.reason ?: actionRequired,
    attemptFailed = attemptFailed ||
        next is DurableSyncStatus.Blocked ||
        next is DurableSyncStatus.Retrying
)
