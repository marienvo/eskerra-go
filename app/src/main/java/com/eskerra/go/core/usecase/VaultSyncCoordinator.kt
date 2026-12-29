package com.eskerra.go.core.usecase

import com.eskerra.go.core.model.DurableSyncRecord
import com.eskerra.go.core.model.DurableSyncStatus
import com.eskerra.go.core.model.PUSH_DEBOUNCE_MS
import com.eskerra.go.core.repository.SyncStateRepository
import com.eskerra.go.core.repository.VaultSyncScheduler
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Decides when a requested sync runs: saves are bundled while the app is in use, and everything
 * pending goes out as soon as it is not. Every request is recorded before anything else, so it
 * survives whatever goes wrong afterwards.
 *
 * Every request is for all repositories at once. [states] lists the ones that can sync, the active
 * one first; the generation handed to a caller is that of the first.
 */
class VaultSyncCoordinator(
    private val states: suspend () -> List<SyncStateRepository>,
    private val scheduler: VaultSyncScheduler,
    private val clock: () -> Long = System::currentTimeMillis,
    private val inForeground: AtomicBoolean = processInForeground
) {

    /** App start, return, the sync button, pull-to-refresh and new settings. */
    suspend fun requestNow(onRequested: (Long) -> Unit = {}) {
        if (!markAll(0L, onRequested)) return
        scheduler.cancelDebouncedSync()
        scheduler.scheduleSyncNow()
    }

    suspend fun requestAfterWrite(onRequested: (Long) -> Unit = {}) {
        if (!inForeground.get()) {
            requestNow(onRequested)
            return
        }
        if (!markAll(PUSH_DEBOUNCE_MS, onRequested)) return
        // One that keeps failing is always overdue, and would make every save push at once.
        val waiting = waiting()
        schedulePending(waiting.filterNot { it.attemptFailed }.ifEmpty { waiting })
    }

    private suspend fun markAll(delayMs: Long, onRequested: (Long) -> Unit): Boolean {
        val all = states()
        val now = clock()
        all.forEachIndexed { index, state ->
            val generation = state.markGenerationRequested(now, delayMs)
            if (index == 0) onRequested(generation)
        }
        return all.isNotEmpty()
    }

    /** The records with a request that only needs a sync, not the user. */
    private suspend fun waiting(): List<DurableSyncRecord> = states().map { it.getRecord() }
        .filter { it.isPending && it.status !is DurableSyncStatus.Blocked }

    val isAppInForeground: Boolean get() = inForeground.get()

    fun onEnteredApp() = inForeground.set(true)

    suspend fun onLeftApp() {
        inForeground.set(false)
        flush()
        scheduler.scheduleAttentionCheck()
    }

    suspend fun onNetworkRestored() {
        if (states().any { it.getRecord().attemptFailed }) flush()
    }

    /** Pushes what is waiting, unless it can only succeed after the user fixes something. */
    suspend fun flush() {
        if (waiting().any { it.status !is DurableSyncStatus.Running }) {
            scheduler.cancelDebouncedSync()
            scheduler.scheduleSyncNow()
        }
    }

    /**
     * Requests that arrived while a sync was running. With [retrying] that sync is run again after
     * a backoff that can grow to hours, so work queued behind it would wait that long; the timer
     * replaces it instead.
     */
    suspend fun onSyncFinished(retrying: Boolean = false) {
        val records = waiting().filter { it.status !is DurableSyncStatus.Retrying }
        if (records.isEmpty()) return
        if (retrying) {
            scheduler.scheduleDebouncedSync(maxOf(delayOf(records), REPLACE_RETRY_DELAY_MS))
        } else if (inForeground.get()) {
            schedulePending(records)
        } else {
            scheduler.scheduleBackgroundSync()
        }
    }

    private fun delayOf(records: List<DurableSyncRecord>): Long =
        records.minOf { it.pushDueAtEpochMs } - clock()

    private suspend fun schedulePending(records: List<DurableSyncRecord>) {
        if (records.isEmpty()) return
        val delayMs = delayOf(records)
        if (delayMs > 0L) {
            scheduler.scheduleDebouncedSync(delayMs)
        } else {
            scheduler.scheduleSyncNow()
        }
    }

    companion object {
        /** Long enough for the worker that asks for it to have ended. */
        const val REPLACE_RETRY_DELAY_MS = 5_000L

        /** Process-wide, like the lifecycle it mirrors. A worker-only process starts in the background. */
        private val processInForeground = AtomicBoolean(false)
    }
}
