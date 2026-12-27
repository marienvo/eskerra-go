package com.eskerra.go.core.repository

/**
 * Enqueues durable vault synchronization.
 */
interface VaultSyncScheduler {
    fun scheduleSync()
    fun scheduleBackgroundSync() = scheduleSync()

    /** Like [scheduleSync], but does not wait behind the backoff of an earlier failed attempt. */
    suspend fun scheduleSyncNow() = scheduleSync()

    /** Starts a sync after [delayMs], replacing an earlier delayed request. */
    fun scheduleDebouncedSync(delayMs: Long) = scheduleSync()
    fun cancelDebouncedSync() {}

    /** Checks some time from now whether the user needs to be told something is not synced. */
    fun scheduleAttentionCheck() {}
    fun cancelSync()
    suspend fun reconcile()
    suspend fun reconcileBackground() = reconcile()
}

class NoOpVaultSyncScheduler : VaultSyncScheduler {
    override fun scheduleSync() {}
    override fun cancelSync() {}
    override suspend fun reconcile() {}
}
