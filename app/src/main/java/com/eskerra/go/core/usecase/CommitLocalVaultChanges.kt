package com.eskerra.go.core.usecase

import com.eskerra.go.core.model.SyncError
import com.eskerra.go.core.model.SyncException
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.RemoteSyncRepository
import com.eskerra.go.data.git.SyncGitErrorMapper
import java.io.File
import kotlinx.coroutines.CancellationException

/**
 * Commits everything safe in the working tree. The caller holds the worktree lock, so what is
 * committed here is all there is until it releases the lock.
 */
internal class CommitLocalVaultChanges(
    private val remoteSyncRepository: RemoteSyncRepository,
    private val recordLocalChanges: suspend (WorkspaceConfig, Set<String>) -> Unit
) {

    /** Returns the new commit, or `null` when there was nothing to commit. */
    suspend operator fun invoke(
        config: WorkspaceConfig,
        workspaceDir: File,
        branch: String
    ): Result<String?> {
        val status = remoteSyncRepository.status(workspaceDir).getOrElse { error ->
            return Result.failure(SyncGitErrorMapper.mapFailure(error, branch))
        }

        // The only hard stop left: genuinely unsafe paths (.git internals, `..`).
        // Everything else is committed and synced unconditionally.
        ensureSafe(status.changedPaths).getOrElse { return Result.failure(it) }

        if (!status.hasUncommittedChanges) return Result.success(null)
        try {
            recordLocalChanges(config, status.changedPaths)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return Result.failure(
                SyncException(SyncError.GitFailed("Notification state unavailable."))
            )
        }

        remoteSyncRepository.stageAllChanges(workspaceDir).getOrElse { error ->
            return Result.failure(SyncGitErrorMapper.mapFailure(error, branch))
        }
        val staged = remoteSyncRepository.readStagedPaths(workspaceDir).getOrElse { error ->
            return Result.failure(SyncGitErrorMapper.mapFailure(error))
        }
        ensureSafe(staged).getOrElse { return Result.failure(it) }
        return remoteSyncRepository
            .commitStaged(workingDir = workspaceDir, message = ManualSyncNow.LOCAL_COMMIT_MESSAGE)
            .fold(
                onSuccess = { Result.success(it) },
                onFailure = { Result.failure(SyncGitErrorMapper.mapFailure(it, branch)) }
            )
    }

    private fun ensureSafe(paths: Set<String>): Result<Unit> =
        if (remoteSyncRepository.partitionChanges(paths).unsafePaths.isNotEmpty()) {
            Result.failure(SyncException(SyncError.UnsafeLocalPath))
        } else {
            Result.success(Unit)
        }
}
