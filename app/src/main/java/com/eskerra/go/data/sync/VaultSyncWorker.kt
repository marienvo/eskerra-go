package com.eskerra.go.data.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.eskerra.go.core.model.DurableSyncRecord
import com.eskerra.go.core.model.DurableSyncStatus
import com.eskerra.go.core.model.SyncError
import com.eskerra.go.core.model.SyncException
import com.eskerra.go.core.model.SyncProgressStep
import com.eskerra.go.core.model.SyncResult
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.data.notifications.PostSyncNotificationRefresh
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class VaultSyncWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val runtimeProvider = applicationContext as? SyncRuntimeProvider ?: return Result.failure()
        return performSync(
            syncRuntime = runtimeProvider.syncRuntime,
            setForegroundInfo = {
                if (!inputData.getBoolean(KEY_BACKGROUND, false)) setForeground(it)
            },
            attempt = runAttemptCount,
            background = inputData.getBoolean(KEY_BACKGROUND, false)
        )
    }

    /** Needed for expedited work below API 31. */
    override suspend fun getForegroundInfo(): ForegroundInfo =
        SyncNotificationHelper.buildForegroundInfo(applicationContext)

    companion object {
        const val KEY_BACKGROUND = "periodic_background"
        const val MAX_RETRY_ATTEMPTS = 10
        const val INITIAL_BACKOFF_MS = 10_000L

        suspend fun performSync(
            syncRuntime: SyncRuntime,
            setForegroundInfo: suspend (ForegroundInfo) -> Unit,
            attempt: Int = 0,
            background: Boolean = false,
            syncRunner: suspend (
                WorkspaceConfig,
                File,
                (SyncProgressStep) -> Unit
            ) -> kotlin.Result<SyncResult> = { config, filesDir, onProgress ->
                syncRuntime.manualSyncNow(config, filesDir, onProgress)
            }
        ): Result {
            val waiting = syncRuntime.workspaceStore.readAll().activeFirst.filter { config ->
                needsSync(syncRuntime.syncStates.of(config.relativePath).getRecord())
            }
            if (waiting.isEmpty()) return Result.success()

            syncRuntime.context?.let { ctx ->
                runCatching {
                    setForegroundInfo(
                        SyncNotificationHelper.buildForegroundInfo(
                            context = ctx,
                            stepText = "Eskerra synchroniseert…"
                        )
                    )
                }
            }

            // One after the other, and one that fails never keeps the next from its turn.
            val outcomes = waiting.mapNotNull { (_, relativePath) ->
                // Its settings may have changed, or it may be gone, since the previous one began.
                syncRuntime.workspaceStore.readAll().find(relativePath)?.let { config ->
                    syncRepository(syncRuntime, config, attempt, background, syncRunner)
                }
            }
            val retrying = Outcome.Retry in outcomes
            // If newer generations arrived while syncing, trigger next round
            if (retrying || Outcome.Done in outcomes) {
                syncRuntime.coordinator.onSyncFinished(retrying)
            }
            return when {
                retrying -> Result.retry()
                // A failed worker takes the work queued behind it along, also that of others.
                Outcome.Done in outcomes || outcomes.isEmpty() -> Result.success()
                else -> Result.failure()
            }
        }

        private enum class Outcome { Done, Retry, Failed }

        /** A blocked repository waits for the user; a new request takes the block away. */
        private fun needsSync(record: DurableSyncRecord): Boolean =
            record.status !is DurableSyncStatus.Blocked &&
                (record.isPending || record.status !is DurableSyncStatus.Synced)

        private suspend fun syncRepository(
            syncRuntime: SyncRuntime,
            config: WorkspaceConfig,
            attempt: Int,
            background: Boolean,
            syncRunner: suspend (
                WorkspaceConfig,
                File,
                (SyncProgressStep) -> Unit
            ) -> kotlin.Result<SyncResult>
        ): Outcome = coroutineScope {
            val state = syncRuntime.syncStates.of(config.relativePath)
            val snapshotGeneration = state.getRecord().requestedGeneration
            if (!config.hasRemote) {
                if (background) {
                    state.markGenerationCompleted(
                        snapshotGeneration,
                        System.currentTimeMillis(),
                        confirmed = false
                    )
                    return@coroutineScope Outcome.Done
                }
                val error = SyncError.MissingRemoteConfig
                state.updateStatus(
                    DurableSyncStatus.Blocked(error.message())
                )
                syncRuntime.recordLastSyncAttempt.recordFailure(config.relativePath, error)
                return@coroutineScope Outcome.Failed
            }

            val preflight = syncRuntime.buildSyncPreflight(config, syncRuntime.filesDir)
            if (!preflight.canSync) {
                val error = SyncError.UnsafeLocalPath
                state.updateStatus(
                    DurableSyncStatus.Blocked(error.message())
                )
                syncRuntime.recordLastSyncAttempt.recordFailure(config.relativePath, error)
                return@coroutineScope Outcome.Failed
            }

            try {
                val startedAt = System.currentTimeMillis()
                state.updateStatus(
                    DurableSyncStatus.Running(
                        step = SyncProgressStep.ValidatingWorkspace.name,
                        startedAtEpochMs = startedAt
                    )
                )

                val syncResult = syncRunner(
                    config,
                    syncRuntime.filesDir
                ) { step ->
                    launch {
                        state.updateRunningStep(step.name)
                    }
                }

                syncResult.fold(
                    onSuccess = { result: SyncResult ->
                        syncRuntime.recordLastSyncAttempt.recordSuccess(config.relativePath, result)
                        val completedAt = System.currentTimeMillis()
                        state.markGenerationCompleted(
                            snapshot = snapshotGeneration,
                            completedAtEpochMs = completedAt
                        )

                        if (isActive(syncRuntime, config)) {
                            syncRuntime.context?.let(SyncAttentionNotifier::cancel)
                        }

                        PostSyncNotificationRefresh.run(
                            syncRuntime,
                            result.updatedConfig ?: config,
                            result
                        )
                        Outcome.Done
                    },
                    onFailure = { throwable ->
                        val syncError = when (throwable) {
                            is SyncException -> throwable.error
                            else -> SyncError.GitFailed(throwable.message ?: "Sync failed.")
                        }
                        syncRuntime.recordLastSyncAttempt.recordFailure(
                            config.relativePath,
                            syncError
                        )

                        // A network problem solves itself, so it never ends in Blocked.
                        val retry = isTransient(syncError) &&
                            (syncError !is SyncError.GitFailed || attempt < MAX_RETRY_ATTEMPTS)
                        if (retry) {
                            val backoffMs = calculateBackoffMs(attempt)
                            state.updateStatus(
                                DurableSyncStatus.Retrying(
                                    reason = syncError.message(),
                                    nextAttemptAtEpochMs = System.currentTimeMillis() + backoffMs
                                )
                            )
                            Outcome.Retry
                        } else {
                            state.updateStatus(
                                DurableSyncStatus.Blocked(reason = syncError.message())
                            )
                            if (isActive(syncRuntime, config)) {
                                warnIfAway(syncRuntime, syncError)
                            }
                            Outcome.Failed
                        }
                    }
                )
            } catch (e: CancellationException) {
                withContext(NonCancellable) {
                    state.updateStatus(DurableSyncStatus.Pending)
                }
                throw e
            }
        }

        private suspend fun isActive(syncRuntime: SyncRuntime, config: WorkspaceConfig) =
            syncRuntime.workspaceStore.read()?.relativePath == config.relativePath

        /** A blocker does not solve itself, so it is not left until the next visit. */
        private fun warnIfAway(syncRuntime: SyncRuntime, error: SyncError) {
            val context = syncRuntime.context ?: return
            if (!syncRuntime.coordinator.isAppInForeground) {
                SyncAttentionNotifier.show(context, error.message())
            }
        }

        fun isTransient(error: SyncError): Boolean = when (error) {
            SyncError.RemoteUnavailable,
            SyncError.PushRejected,
            SyncError.SyncAlreadyRunning,
            is SyncError.GitFailed -> true
            else -> false
        }

        fun calculateBackoffMs(attempt: Int): Long {
            val shift = minOf(attempt, 6)
            return INITIAL_BACKOFF_MS * (1L shl shift)
        }
    }
}
