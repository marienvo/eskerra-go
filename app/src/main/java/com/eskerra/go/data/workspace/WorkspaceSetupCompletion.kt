package com.eskerra.go.data.workspace

import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.data.credentials.CredentialStore
import com.eskerra.go.data.git.GitSyncMutex
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Completes Git setup and persists workspace metadata plus optional credentials.
 * Persistence failures are returned to the setup UI; the gate must not advance on failure.
 */
interface WorkspaceSetupCompletion {
    suspend fun completeAndPersist(
        mode: WorkspaceSetupMode,
        name: String,
        branch: String,
        remoteUri: String?,
        credential: String?,
        filesDir: File
    ): Result<WorkspaceConfig>
}

/**
 * With [addsRepository] the files go to a new directory that nothing else knows until it is saved,
 * so only saving takes the locks: a long clone must not hold up saving notes in the active one.
 */
class DefaultWorkspaceSetupCompletion(
    private val setupRepository: WorkspaceSetupRepository,
    private val workspaceStore: WorkspaceStore,
    private val credentialStore: CredentialStore,
    private val gitSyncMutex: GitSyncMutex = GitSyncMutex(),
    private val addsRepository: Boolean = false
) : WorkspaceSetupCompletion {

    override suspend fun completeAndPersist(
        mode: WorkspaceSetupMode,
        name: String,
        branch: String,
        remoteUri: String?,
        credential: String?,
        filesDir: File
    ): Result<WorkspaceConfig> {
        suspend fun setUp() =
            setupRepository.completeSetup(mode, name, branch, remoteUri, credential, filesDir)

        suspend fun save(result: Result<WorkspaceConfig>) =
            result.fold({ persist(mode, it, credential, filesDir) }, { Result.failure(it) })

        return if (addsRepository) {
            removeAbandonedDirectories(filesDir)
            val result = setUp()
            gitSyncMutex.exclusive { save(result) }
        } else {
            gitSyncMutex.exclusive { save(setUp()) }
        }
    }

    /** What an interrupted clone or removal left behind. */
    private suspend fun removeAbandonedDirectories(filesDir: File) = withContext(Dispatchers.IO) {
        val stored = workspaceStore.readAll()
        File(filesDir, WorkspacePaths.ADDED_DIRECTORY).listFiles().orEmpty()
            .map { "${WorkspacePaths.ADDED_DIRECTORY}/${it.name}" }
            .filter { stored.find(it) == null }
            .forEach {
                credentialStore.clear(it)
                WorkspacePaths.removeWorkspaceDirectory(filesDir, it)
            }
    }

    private suspend fun persist(
        mode: WorkspaceSetupMode,
        config: WorkspaceConfig,
        credential: String?,
        filesDir: File
    ): Result<WorkspaceConfig> {
        val trimmedCredential = if (mode == WorkspaceSetupMode.Clone) {
            credential?.trim().orEmpty()
        } else {
            ""
        }
        var credentialWasSaved = false
        if (trimmedCredential.isNotEmpty()) {
            credentialStore.saveToken(config.relativePath, trimmedCredential).getOrElse { _ ->
                rollbackWorkspace(filesDir, config)
                return Result.failure(
                    WorkspaceSetupException(WorkspaceSetupError.CredentialSaveFailed)
                )
            }
            credentialWasSaved = true
        } else {
            credentialStore.clear(config.relativePath).getOrElse { _ ->
                rollbackWorkspace(filesDir, config)
                return Result.failure(
                    WorkspaceSetupException(WorkspaceSetupError.CredentialSaveFailed)
                )
            }
        }

        return try {
            workspaceStore.save(config)
            Result.success(config)
        } catch (error: Exception) {
            rollbackAfterMetadataSaveFailure(filesDir, config, credentialWasSaved)
            Result.failure(
                WorkspaceSetupException(WorkspaceSetupError.MetadataSaveFailed)
            )
        }
    }

    private suspend fun rollbackAfterMetadataSaveFailure(
        filesDir: File,
        config: WorkspaceConfig,
        credentialWasSaved: Boolean
    ) {
        if (credentialWasSaved) {
            credentialStore.clear(config.relativePath)
        }
        rollbackWorkspace(filesDir, config)
    }

    private fun rollbackWorkspace(filesDir: File, config: WorkspaceConfig) {
        WorkspacePaths.removeWorkspaceDirectory(filesDir, config.relativePath)
    }
}
