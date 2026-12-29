package com.eskerra.go.core.usecase

import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.data.git.GitSyncMutex
import com.eskerra.go.data.workspace.WorkspacePaths
import com.eskerra.go.data.workspace.WorkspaceStore
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Makes another repository on this device the active one: the one on display, and the only one
 * that notifies. Syncing does not depend on it.
 *
 * Holds [GitSyncMutex.mutex], under which notifications are scanned and delivered, so none of the
 * previous repository appears afterwards. Never waits for the network phase of a sync.
 */
class SwitchRepository(
    private val workspaceStore: WorkspaceStore,
    private val gitSyncMutex: GitSyncMutex,
    /** Forgets what is cached in memory about the previous repository. */
    private val activateCaches: suspend (WorkspaceConfig) -> Unit,
    /** Withdraws the notifications of the previous repository. */
    private val silence: suspend (WorkspaceConfig) -> Unit,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    suspend operator fun invoke(relativePath: String, filesDir: File): Result<WorkspaceConfig> =
        withContext(dispatcher) {
            try {
                val directory = WorkspacePaths.resolve(filesDir, relativePath).getOrThrow()
                check(WorkspacePaths.isValidGitWorkspace(directory)) {
                    "The files of this repository are missing or damaged."
                }
                gitSyncMutex.mutex.withLock {
                    val stored = workspaceStore.readAll()
                    val target = checkNotNull(stored.find(relativePath)) {
                        "This repository is no longer on this device."
                    }
                    val previous = stored.active
                    if (previous?.relativePath != relativePath) {
                        workspaceStore.setActive(relativePath)
                        activateCaches(target)
                        if (previous != null) silenceOrLeave(previous)
                    }
                    Result.success(target)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Result.failure(error)
            }
        }

    /**
     * The switch is stored by now, so this can no longer make it fail. What stays behind is not
     * delivered, as only the active repository is.
     */
    private suspend fun silenceOrLeave(previous: WorkspaceConfig) {
        try {
            silence(previous)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Its next scan or reconciliation works with the queue as it is.
        }
    }
}
