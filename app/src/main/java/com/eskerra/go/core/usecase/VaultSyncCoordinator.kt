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
 */
class VaultSyncCoordinator(
    private val state: SyncStateRepository,
    private val scheduler: VaultSyncScheduler,
    private val clock: () -> Long = System::currentTimeMillis,
    private val inForeground: AtomicBoolean = processInForeground
) {

    /** App start, return, the sync button, pull-to-refresh and new settings. */
    suspend fun requestNow(onRequested: (Long) -> Unit = {}) {
        onRequested(state.markGenerationRequested(clock(), 0L))
        scheduler.cancelDebouncedSync()
        scheduler.scheduleSyncNow()
    }

    suspend fun requestAfterWrite(onRequested: (Long) -> Unit = {}) {
        if (!inForeground.get()) {
            requestNow(onRequested)
            return
        }
        onRequested(state.markGenerationRequested(clock(), PUSH_DEBOUNCE_MS))
        schedulePending(state.getRecord())
    }

    val isAppInForeground: Boolean get() = inForeground.get()

    fun onEnteredApp() = inForeground.set(true)

    suspend fun onLeftApp() {
        inForeground.set(false)
        flush()
        scheduler.scheduleAttentionCheck()
    }

    suspend fun onNetworkRestored() {
        if (state.getRecord().attemptFailed) flush()
    }

    /** Pushes what is waiting, unless it can only succeed after the user fixes something. */
    suspend fun flush() {
        val record = state.getRecord()
        val waiting = record.isPending &&
            record.status !is DurableSyncStatus.Running &&
            record.status !is DurableSyncStatus.Blocked
        if (waiting) {
            scheduler.cancelDebouncedSync()
            scheduler.scheduleSyncNow()
        }
    }

    /** Requests that arrived while a sync was running. */
    suspend fun onSyncFinished() {
        val record = state.getRecord()
        if (!record.isPending) return
        if (inForeground.get()) {
            schedulePending(record)
        } else {
            scheduler.scheduleBackgroundSync()
        }
    }

    private suspend fun schedulePending(record: DurableSyncRecord) {
        val delayMs = record.pushDueAtEpochMs - clock()
        if (delayMs > 0L) {
            scheduler.scheduleDebouncedSync(delayMs)
        } else {
            scheduler.scheduleSyncNow()
        }
    }

    private companion object {
        /** Process-wide, like the lifecycle it mirrors. A worker-only process starts in the background. */
        val processInForeground = AtomicBoolean(false)
    }
}
