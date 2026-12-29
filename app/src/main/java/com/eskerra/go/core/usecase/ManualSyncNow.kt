package com.eskerra.go.core.usecase

import com.eskerra.go.core.model.SyncError
import com.eskerra.go.core.model.SyncException
import com.eskerra.go.core.model.SyncProgressStep
import com.eskerra.go.core.model.SyncResult
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.NoteContentCachePort
import com.eskerra.go.core.repository.NoteRegistryCachePort
import com.eskerra.go.core.repository.RemoteSyncRepository
import com.eskerra.go.data.credentials.CredentialStore
import com.eskerra.go.data.git.GitBranchNameValidator
import com.eskerra.go.data.git.GitIndexLockRecovery
import com.eskerra.go.data.git.GitSyncMutex
import com.eskerra.go.data.git.SyncGitErrorMapper
import com.eskerra.go.data.workspace.RemoteUriSecurity
import com.eskerra.go.data.workspace.WorkspacePaths
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Orchestrates explicit user-triggered vault Git sync for a configured remote workspace.
 *
 * Vault sync commits all safe local working-tree changes, integrates remote changes
 * (fast-forward when behind; auto-merge with conflict sidecars when diverged), and
 * pushes. Recovers from interrupted Git operations before proceeding.
 *
 * Holds [GitSyncMutex.syncRun] for the whole run and [GitSyncMutex.mutex] only for local phases,
 * never during fetch or push. A note saved meanwhile is committed before the next integration, so
 * fast-forward and merge only ever see a committed tree.
 * See [specs/architecture/sync-hardening-and-recovery.md].
 */
class ManualSyncNow(
    private val remoteSyncRepository: RemoteSyncRepository,
    private val credentialStore: CredentialStore,
    private val registryCache: NoteRegistryCachePort,
    private val contentCache: NoteContentCachePort? = null,
    private val loadSyncStatus: LoadSyncStatus,
    private val reconcileWorkspaceSyncBranch: ReconcileWorkspaceSyncBranch? = null,
    private val gitSyncMutex: GitSyncMutex = GitSyncMutex(),
    private val clock: () -> Instant = Instant::now,
    private val zoneId: ZoneId = ZoneId.systemDefault(),
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val recordLocalChanges: suspend (WorkspaceConfig, Set<String>) -> Unit = { _, _ -> },
    /** Whether [WorkspaceConfig] is still how that repository is set up on this device. */
    private val isCurrentWorkspace: suspend (WorkspaceConfig) -> Boolean = { true },
    /** Only the active repository is on display; the caches are about no other one. */
    private val isActive: suspend (WorkspaceConfig) -> Boolean = { true }
) {

    private val commitLocalChanges =
        CommitLocalVaultChanges(remoteSyncRepository, recordLocalChanges)

    suspend operator fun invoke(
        config: WorkspaceConfig,
        filesDir: File,
        onProgress: (SyncProgressStep) -> Unit = {}
    ): Result<SyncResult> = withContext(dispatcher) {
        if (!gitSyncMutex.syncRun.tryLock()) {
            return@withContext Result.failure(SyncException(SyncError.SyncAlreadyRunning))
        }
        try {
            val isCurrent = try {
                isCurrentWorkspace(config)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return@withContext Result.failure(
                    SyncException(SyncError.GitFailed("Workspace configuration unavailable."))
                )
            }
            if (!isCurrent) {
                return@withContext Result.failure(SyncException(SyncError.SyncAlreadyRunning))
            }
            sync(config, filesDir, onProgress)
        } finally {
            gitSyncMutex.syncRun.unlock()
        }
    }

    private suspend fun sync(
        config: WorkspaceConfig,
        filesDir: File,
        onProgress: (SyncProgressStep) -> Unit
    ): Result<SyncResult> {
        onProgress(SyncProgressStep.ValidatingWorkspace)

        val workspaceDir = WorkspacePaths.resolve(filesDir, config.relativePath).getOrElse {
            return Result.failure(SyncException(SyncError.WorkspaceUnavailable))
        }
        if (!workspaceDir.isDirectory || !WorkspacePaths.isValidGitWorkspace(workspaceDir)) {
            return Result.failure(SyncException(SyncError.WorkspaceUnavailable))
        }

        gitSyncMutex.mutex.withLock { recoverRepository(workspaceDir) }
            .getOrElse { return Result.failure(it) }

        val remoteUri = config.remoteUri?.trim().orEmpty()
        if (remoteUri.isBlank()) {
            return Result.failure(SyncException(SyncError.MissingRemoteConfig))
        }
        RemoteUriSecurity.validateNoEmbeddedCredentials(remoteUri).getOrElse {
            return Result.failure(SyncException(SyncError.InvalidRemoteUri))
        }
        if (!RemoteUriSecurity.isSupportedRemoteScheme(remoteUri)) {
            return Result.failure(SyncException(SyncError.UnsupportedRemoteScheme))
        }

        val branch = config.branch.trim()
        GitBranchNameValidator.validate(branch).getOrElse {
            return Result.failure(SyncException(SyncError.InvalidBranch))
        }

        onProgress(SyncProgressStep.ReadingCredentials)
        val httpsToken = readHttpsToken(config, remoteUri).getOrElse { error ->
            return Result.failure(error)
        }

        onProgress(SyncProgressStep.FetchingRemote)
        remoteSyncRepository.fetch(workspaceDir, httpsToken).getOrElse { error ->
            return Result.failure(SyncGitErrorMapper.mapFailure(error, branch))
        }

        onProgress(SyncProgressStep.InspectingStatus)
        var resolvedConfig = config
        var effectiveBranch = branch
        var commitId: String? = null
        gitSyncMutex.mutex.withLock {
            resolvedConfig = reconcileWorkspaceSyncBranch
                ?.reconcileWithoutLock(config, filesDir, fetchIfNeeded = false)
                ?.getOrElse { return Result.failure(it) }
                ?: config
            val configured = resolvedConfig.branch.trim()
            effectiveBranch = remoteSyncRepository
                .ensureLocalBranch(workspaceDir, configured, httpsToken, fetchIfNeeded = false)
                .getOrElse { error ->
                    return Result.failure(SyncGitErrorMapper.mapFailure(error, configured))
                }
            onProgress(SyncProgressStep.CommittingInboxChanges)
            commitId = commitLocalChanges(resolvedConfig, workspaceDir, effectiveBranch)
                .getOrElse { return Result.failure(it) }
        }

        var pulled = false
        var pushed = false
        val conflictCopies = mutableListOf<String>()

        var attempt = 0
        while (true) {
            attempt++
            var needsPush = false
            gitSyncMutex.mutex.withLock {
                // Saved while the network was busy: commit it before anything touches the tree.
                commitId = commitLocalChanges(resolvedConfig, workspaceDir, effectiveBranch)
                    .getOrElse { return Result.failure(it) }
                    ?: commitId
                val integration = integrate(workspaceDir, effectiveBranch, onProgress)
                    .getOrElse { return Result.failure(it) }
                pulled = pulled || integration.pulled
                conflictCopies += integration.conflictCopies
                needsPush = integration.needsPush
            }
            if (!needsPush) break

            onProgress(SyncProgressStep.PushingLocalCommits)
            val pushResult = remoteSyncRepository.push(workspaceDir, effectiveBranch, httpsToken)
            if (pushResult.isFailure) {
                val mapped = SyncGitErrorMapper.mapFailure(
                    pushResult.exceptionOrNull() ?: RuntimeException("push failed"),
                    effectiveBranch
                )
                // A rejected push means the remote advanced mid-sync: re-fetch and
                // re-integrate so we still end up pushed, no matter what.
                if (mapped.error is SyncError.PushRejected && attempt < MAX_PUSH_ATTEMPTS) {
                    remoteSyncRepository.fetch(workspaceDir, httpsToken).getOrElse { error ->
                        return Result.failure(
                            SyncGitErrorMapper.mapFailure(error, effectiveBranch)
                        )
                    }
                    continue
                }
                return Result.failure(mapped)
            }
            pushed = true
            remoteSyncRepository.fetch(workspaceDir, httpsToken).getOrElse { error ->
                return Result.failure(SyncGitErrorMapper.mapFailure(error, effectiveBranch))
            }
            break
        }

        onProgress(SyncProgressStep.RefreshingNotes)
        val active = isActive(config)
        if (active) contentCache?.evictAll()
        // The registry stays readable meanwhile. Pulled files have a new file time, so the
        // incremental scan reads them; dropping the rest would make every reader wait for it.
        val registryRefreshed = !active || registryCache.refresh(config, filesDir).isSuccess

        onProgress(SyncProgressStep.Complete)
        val status = loadSyncStatus(config, filesDir)
        return Result.success(
            SyncResult(
                status = status,
                committed = commitId != null,
                commitId = commitId,
                pushed = pushed,
                pulled = pulled,
                registryRefreshed = registryRefreshed,
                conflictCopies = conflictCopies.toList(),
                updatedConfig = resolvedConfig.takeIf { it != config }
            )
        )
    }

    private fun recoverRepository(workspaceDir: File): Result<Unit> {
        // Recover from a half-finished Git operation instead of refusing to sync.
        if (remoteSyncRepository.requiresManualIntervention(workspaceDir)) {
            remoteSyncRepository.abortInProgressOperation(workspaceDir).getOrElse { error ->
                return Result.failure(SyncGitErrorMapper.mapFailure(error))
            }
        }
        return GitIndexLockRecovery.clearStaleLock(workspaceDir).fold(
            onSuccess = { Result.success(Unit) },
            onFailure = { Result.failure(SyncGitErrorMapper.mapFailure(it)) }
        )
    }

    private class Integration(
        val pulled: Boolean,
        val conflictCopies: List<String>,
        val needsPush: Boolean
    )

    /**
     * Integrates remote into local: fast-forward when purely behind, otherwise merge (saving
     * local copies of any conflicts; remote wins the canonical file). Needs the worktree lock.
     */
    private fun integrate(
        workspaceDir: File,
        branch: String,
        onProgress: (SyncProgressStep) -> Unit
    ): Result<Integration> {
        fun failed(error: Throwable): Result<Integration> =
            Result.failure(SyncGitErrorMapper.mapFailure(error, branch))

        val comparison = remoteSyncRepository.compareWithRemote(workspaceDir, branch)
            .getOrElse { return failed(it) }
        if (comparison.remoteBranchMissing) {
            return Result.failure(SyncException(SyncError.RemoteBranchNotFound(branch)))
        }

        var pulled = false
        var conflictCopies = emptyList<String>()
        if (comparison.localIsAncestorOfRemote && !comparison.isEqual) {
            onProgress(SyncProgressStep.IntegratingRemote)
            remoteSyncRepository.fastForwardToRemote(workspaceDir, branch)
                .getOrElse { return failed(it) }
            pulled = true
        } else if (comparison.isDiverged ||
            (comparison.aheadCount > 0 && comparison.behindCount > 0)
        ) {
            onProgress(SyncProgressStep.IntegratingRemote)
            conflictCopies = remoteSyncRepository
                .mergeRemote(workspaceDir, branch, conflictLabel())
                .getOrElse { return failed(it) }
                .conflictCopies
            pulled = true
        }

        val after = remoteSyncRepository.compareWithRemote(workspaceDir, branch)
            .getOrElse { return failed(it) }
        return Result.success(
            Integration(pulled, conflictCopies, after.remoteIsAncestorOfLocal && !after.isEqual)
        )
    }

    private fun conflictLabel(): String =
        "conflict " + CONFLICT_TIMESTAMP.format(clock().atZone(zoneId))

    private suspend fun readHttpsToken(
        config: WorkspaceConfig,
        remoteUri: String
    ): Result<String?> {
        if (!remoteUri.startsWith("https://", ignoreCase = true)) {
            return Result.success(null)
        }
        val token = credentialStore.readToken(config.relativePath).getOrElse {
            return Result.failure(SyncException(SyncError.MissingCredential))
        }
        if (token.isNullOrBlank()) {
            return Result.failure(SyncException(SyncError.MissingCredential))
        }
        return Result.success(token)
    }

    companion object {
        const val LOCAL_COMMIT_MESSAGE = "Sync local changes from Eskerra Go"

        /** Max integrate+push cycles before giving up on a racing remote. */
        private const val MAX_PUSH_ATTEMPTS = 3

        private val CONFLICT_TIMESTAMP: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss")
    }
}
