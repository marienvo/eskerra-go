package com.eskerra.go.core.usecase

import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.data.git.GitSyncMutex
import com.eskerra.go.data.workspace.WorkspacePaths
import com.eskerra.go.data.workspace.WorkspaceStore
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Deletes a repository and everything about it from this device. The remote is never touched. The
 * active repository is refused, so no screen can hold what is being deleted.
 *
 * Holds both Git locks: a sync of this repository ends first, and none can start halfway.
 */
class RemoveRepository(
    private val workspaceStore: WorkspaceStore,
    private val gitSyncMutex: GitSyncMutex,
    /** Each forgets one kind of stored data; one that fails does not stop the next. */
    private val forget: List<suspend (WorkspaceConfig) -> Unit>,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    suspend operator fun invoke(relativePath: String, filesDir: File): Result<Unit> =
        withContext(dispatcher) {
            gitSyncMutex.exclusive {
                try {
                    val config = workspaceStore.readAll().find(relativePath)
                        ?: return@exclusive Result.success(Unit)
                    // Refuses the active one. First, so what is left can never be half a repository.
                    workspaceStore.remove(relativePath)
                    for (step in forget) attempt { step(config) }
                    WorkspacePaths.removeWorkspaceDirectory(filesDir, relativePath)
                    Result.success(Unit)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Result.failure(error)
                }
            }
        }

    private suspend fun attempt(step: suspend () -> Unit) {
        try {
            step()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // What stays behind is unreachable: a new repository never gets the same path.
        }
    }
}
