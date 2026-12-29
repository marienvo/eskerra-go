package com.eskerra.go.data.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.eskerra.go.core.model.DurableSyncStatus
import com.eskerra.go.core.repository.SyncStateRepository
import com.eskerra.go.core.repository.VaultSyncScheduler
import com.eskerra.go.data.notifications.PostSyncNotificationRefresh

/** Requests a fresh vault sync through the existing serialized worker queue. */
class PeriodicVaultSyncWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!PostSyncNotificationRefresh.enabled(applicationContext)) return Result.success()
        val runtime = (applicationContext as? SyncRuntimeProvider)?.syncRuntime
            ?: return Result.failure()
        requestPeriodicSync(runtime.syncStates.syncable(), runtime.vaultSyncScheduler)
        return Result.success()
    }
}

internal suspend fun requestPeriodicSync(
    states: List<SyncStateRepository>,
    scheduler: VaultSyncScheduler
) {
    val retryable = states.filter { it.getRecord().status !is DurableSyncStatus.Blocked }
    if (retryable.isEmpty()) return
    retryable.forEach { if (!it.getRecord().isPending) it.markGenerationRequested() }
    scheduler.reconcileBackground()
}
