package com.eskerra.go.data.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/**
 * Ends the quiet period after a save. It only queues the sync, so a later save can replace this
 * timer without cancelling a push that is already running.
 */
class VaultSyncKickWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val runtime = (applicationContext as? SyncRuntimeProvider)?.syncRuntime
            ?: return Result.failure()
        if (runtime.syncStates.syncable().any { it.getRecord().isPending }) {
            runtime.vaultSyncScheduler.scheduleSyncNow()
        }
        return Result.success()
    }
}
