package com.eskerra.go.core.model

/** How long after its due time a push may still be running before the dot turns yellow. */
const val SYNC_DOT_GRACE_MS = 15_000L

/** Yellow means "not certainly equal to the remote"; red means the user has to do something. */
enum class SyncDot { None, Yellow, Red }

/** What the dot stands for, spelled out at the top of the menu. */
sealed interface SyncSituation {
    data object NotSetUp : SyncSituation
    data class ActionRequired(val reason: String) : SyncSituation
    data class Offline(val lastSyncedAtEpochMs: Long) : SyncSituation
    data class Failed(val lastSyncedAtEpochMs: Long) : SyncSituation
    data class Overdue(val lastSyncedAtEpochMs: Long) : SyncSituation
    data object Syncing : SyncSituation
    data object Waiting : SyncSituation
    data class Synced(val atEpochMs: Long) : SyncSituation
}

val SyncSituation.dot: SyncDot
    get() = when (this) {
        is SyncSituation.ActionRequired -> SyncDot.Red
        is SyncSituation.Offline,
        is SyncSituation.Failed,
        is SyncSituation.Overdue -> SyncDot.Yellow
        SyncSituation.NotSetUp,
        SyncSituation.Syncing,
        SyncSituation.Waiting,
        is SyncSituation.Synced -> SyncDot.None
    }

/** The first matching rule wins, so red always beats yellow. */
fun syncSituation(
    record: DurableSyncRecord,
    online: Boolean,
    remoteConfigured: Boolean,
    nowEpochMs: Long
): SyncSituation {
    val action = record.actionRequired
    val last = record.lastSyncedAtEpochMs
    return when {
        !remoteConfigured -> SyncSituation.NotSetUp
        action != null -> SyncSituation.ActionRequired(action)
        !record.isPending -> SyncSituation.Synced(last)
        !online -> SyncSituation.Offline(last)
        record.attemptFailed -> SyncSituation.Failed(last)
        nowEpochMs >= record.pushDueAtEpochMs + SYNC_DOT_GRACE_MS -> SyncSituation.Overdue(last)
        record.status is DurableSyncStatus.Running ||
            record.pushDueAtEpochMs <= nowEpochMs -> SyncSituation.Syncing
        else -> SyncSituation.Waiting
    }
}

/** When [syncSituation] can next change by time alone, or `null` when it cannot. */
fun nextSituationChangeAt(record: DurableSyncRecord, nowEpochMs: Long): Long? {
    if (!record.isPending) return null
    return listOf(record.pushDueAtEpochMs, record.pushDueAtEpochMs + SYNC_DOT_GRACE_MS)
        .firstOrNull { it > nowEpochMs }
}
