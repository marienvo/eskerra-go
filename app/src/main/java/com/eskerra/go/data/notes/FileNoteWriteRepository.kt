package com.eskerra.go.data.notes

import com.eskerra.go.core.model.NotePath
import com.eskerra.go.core.model.NoteWriteError
import com.eskerra.go.core.model.NoteWriteException
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.DatedNoteReadStatusRepository
import com.eskerra.go.core.repository.NoteWriteRepository
import com.eskerra.go.core.todayhub.DatedNoteReadStatus
import com.eskerra.go.data.git.GitSyncMutex
import com.eskerra.go.data.git.WorkspaceGitRepository
import com.eskerra.go.data.workspace.WorkspacePaths
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class FileNoteWriteRepository(
    private val gitRepository: WorkspaceGitRepository,
    private val syncMutex: GitSyncMutex = GitSyncMutex()
) : NoteWriteRepository,
    DatedNoteReadStatusRepository {

    override suspend fun setRead(
        config: WorkspaceConfig,
        filesDir: File,
        notePath: NotePath,
        read: Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
        val workspaceDir = resolveWorkspace(config, filesDir).getOrElse {
            return@withContext Result.failure(it)
        }

        val result = syncMutex.mutex.withLock {
            val canonicalNote = try {
                File(workspaceDir, notePath.value).canonicalFile
            } catch (error: Exception) {
                return@withLock Result.failure(
                    NoteWriteException(NoteWriteError.WriteFailed(error.message))
                )
            }
            if (!FileNoteContentRepository.isStrictlyInsideWorkspace(
                    workspaceDir.canonicalFile,
                    canonicalNote
                )
            ) {
                return@withLock Result.failure(
                    NoteWriteException(NoteWriteError.InvalidNotePath)
                )
            }
            if (!Files.isRegularFile(canonicalNote.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                return@withLock Result.failure(
                    NoteWriteException(NoteWriteError.WriteFailed("Dated note not found"))
                )
            }
            val current = try {
                canonicalNote.readText(Charsets.UTF_8)
            } catch (error: Exception) {
                return@withLock Result.failure(
                    NoteWriteException(NoteWriteError.WriteFailed(error.message))
                )
            }
            val updated = DatedNoteReadStatus.setRead(current, read)
                ?: return@withLock Result.failure(
                    NoteWriteException(NoteWriteError.WriteFailed("Dated note has no H1 title"))
                )
            if (updated == current) {
                Result.success(current)
            } else {
                gitRepository.writeFile(workspaceDir, notePath.value, updated).map { updated }
            }
        }
        result.fold(
            onSuccess = { Result.success(it) },
            onFailure = { error ->
                Result.failure(
                    if (error is NoteWriteException) {
                        error
                    } else {
                        NoteWriteException(NoteWriteError.WriteFailed(error.message))
                    }
                )
            }
        )
    }

    override suspend fun listSiblingNames(
        config: WorkspaceConfig,
        filesDir: File,
        notePath: NotePath
    ): Result<Set<String>> = withContext(Dispatchers.IO) {
        val workspaceDir = resolveWorkspace(config, filesDir).getOrElse {
            return@withContext Result.failure(it)
        }
        val parent = File(workspaceDir, notePath.value).parentFile
            ?: return@withContext Result.failure(
                NoteWriteException(NoteWriteError.InvalidNotePath)
            )
        val canonicalParent = try {
            parent.canonicalFile
        } catch (error: Exception) {
            return@withContext Result.failure(
                NoteWriteException(NoteWriteError.WriteFailed(error.message))
            )
        }
        val canonicalWorkspace = workspaceDir.canonicalFile
        val insideWorkspace = FileNoteContentRepository.isStrictlyInsideWorkspace(
            canonicalWorkspace,
            canonicalParent
        )
        if (!insideWorkspace) {
            return@withContext Result.failure(
                NoteWriteException(NoteWriteError.InvalidNotePath)
            )
        }
        val names = canonicalParent.listFiles()?.mapTo(linkedSetOf()) { it.name } ?: emptySet()
        Result.success(names)
    }

    override suspend fun write(
        config: WorkspaceConfig,
        filesDir: File,
        notePath: NotePath,
        markdown: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val workspaceDir = resolveWorkspace(config, filesDir).getOrElse {
            return@withContext Result.failure(it)
        }

        val result = syncMutex.mutex.withLock {
            gitRepository.writeFile(workspaceDir, notePath.value, markdown)
        }
        result.fold(
            onSuccess = { Result.success(Unit) },
            onFailure = { error ->
                Result.failure(
                    NoteWriteException(NoteWriteError.WriteFailed(error.message))
                )
            }
        )
    }

    override suspend fun writeIfUnchanged(
        config: WorkspaceConfig,
        filesDir: File,
        notePath: NotePath,
        expected: String,
        markdown: String
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val workspaceDir = resolveWorkspace(config, filesDir).getOrElse {
            return@withContext Result.failure(it)
        }
        syncMutex.mutex.withLock {
            runCatching {
                val file = File(workspaceDir, notePath.value)
                val current = if (file.isFile) file.readBytes() else null
                if (current == null || current.toString(Charsets.UTF_8) != expected) {
                    false
                } else {
                    if (!current.contentEquals(expected.toByteArray(Charsets.UTF_8))) {
                        throw NoteWriteException(NoteWriteError.NotUtf8)
                    }
                    gitRepository.writeFile(workspaceDir, notePath.value, markdown).getOrThrow()
                    true
                }
            }.recoverCatching { error ->
                throw error as? NoteWriteException
                    ?: NoteWriteException(NoteWriteError.WriteFailed(error.message))
            }
        }
    }

    override suspend fun replaceWeek(
        config: WorkspaceConfig,
        filesDir: File,
        notePath: NotePath,
        expected: String,
        markdown: String
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val workspaceDir = resolveWorkspace(config, filesDir).getOrElse {
            return@withContext Result.failure(it)
        }
        syncMutex.mutex.withLock {
            runCatching {
                val root = workspaceDir.canonicalFile
                val file = File(root, notePath.value)
                if (!FileNoteContentRepository.isStrictlyInsideWorkspace(
                        root,
                        file.canonicalFile
                    )
                ) {
                    throw NoteWriteException(NoteWriteError.InvalidNotePath)
                }
                // A sync may have removed the noteflow: writing would bring its folder back.
                check(isRegularFile(File(file.parentFile, ".flow"))) { "Noteflow not found" }
                val exists = Files.exists(file.toPath(), LinkOption.NOFOLLOW_LINKS)
                check(!exists || isRegularFile(file)) { "Week is not a file" }
                val current = if (exists) file.readBytes() else ByteArray(0)
                if (current.toString(Charsets.UTF_8) != expected) return@runCatching false
                if (!current.contentEquals(expected.toByteArray(Charsets.UTF_8))) {
                    throw NoteWriteException(NoteWriteError.NotUtf8)
                }
                if (markdown.isNotEmpty()) {
                    gitRepository.writeFile(workspaceDir, notePath.value, markdown).getOrThrow()
                } else if (exists) {
                    gitRepository.deleteFile(workspaceDir, notePath.value).getOrThrow()
                }
                true
            }.recoverCatching { error ->
                throw error as? NoteWriteException
                    ?: NoteWriteException(NoteWriteError.WriteFailed(error.message))
            }
        }
    }

    private fun isRegularFile(file: File) =
        Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS)

    override suspend fun exists(
        config: WorkspaceConfig,
        filesDir: File,
        notePath: NotePath
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val workspaceDir = resolveWorkspace(config, filesDir).getOrElse {
            return@withContext Result.failure(it)
        }

        val noteFile = File(workspaceDir, notePath.value)
        val canonicalWorkspace = workspaceDir.canonicalFile
        val canonicalNote = try {
            noteFile.canonicalFile
        } catch (error: Exception) {
            return@withContext Result.failure(
                NoteWriteException(NoteWriteError.WriteFailed(error.message))
            )
        }

        if (
            !FileNoteContentRepository.isStrictlyInsideWorkspace(
                canonicalWorkspace,
                canonicalNote
            )
        ) {
            return@withContext Result.failure(
                NoteWriteException(NoteWriteError.InvalidNotePath)
            )
        }

        Result.success(
            Files.isRegularFile(canonicalNote.toPath(), LinkOption.NOFOLLOW_LINKS)
        )
    }

    override suspend fun delete(
        config: WorkspaceConfig,
        filesDir: File,
        notePath: NotePath
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val workspaceDir = resolveWorkspace(config, filesDir).getOrElse {
            return@withContext Result.failure(it)
        }

        syncMutex.mutex.withLock { gitRepository.deleteFile(workspaceDir, notePath.value) }.fold(
            onSuccess = { Result.success(Unit) },
            onFailure = { error ->
                Result.failure(
                    NoteWriteException(NoteWriteError.DeleteFailed(error.message))
                )
            }
        )
    }

    override suspend fun move(
        config: WorkspaceConfig,
        filesDir: File,
        from: NotePath,
        to: NotePath
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val workspaceDir = resolveWorkspace(config, filesDir).getOrElse {
            return@withContext Result.failure(it)
        }

        syncMutex.mutex.withLock {
            try {
                val root = workspaceDir.canonicalFile
                val source = File(root, from.value)
                val target = File(root, to.value)
                val inside = listOf(source, target).all {
                    FileNoteContentRepository.isStrictlyInsideWorkspace(root, it.canonicalFile)
                }
                if (!inside) {
                    return@withLock Result.failure(
                        NoteWriteException(NoteWriteError.InvalidNotePath)
                    )
                }
                check(Files.isRegularFile(source.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                    "Note not found"
                }
                target.parentFile?.let { Files.createDirectories(it.toPath()) }
                // Without REPLACE_EXISTING an occupied target throws.
                Files.move(source.toPath(), target.toPath())
                Result.success(Unit)
            } catch (error: IOException) {
                Result.failure(NoteWriteException(NoteWriteError.WriteFailed(error.message)))
            } catch (error: IllegalStateException) {
                Result.failure(NoteWriteException(NoteWriteError.WriteFailed(error.message)))
            }
        }
    }

    private fun resolveWorkspace(config: WorkspaceConfig, filesDir: File): Result<File> {
        val workspaceResult = WorkspacePaths.resolve(filesDir, config.relativePath)
        if (workspaceResult.isFailure) {
            return Result.failure(
                NoteWriteException(NoteWriteError.InvalidWorkspacePath)
            )
        }

        val workspaceDir = workspaceResult.getOrThrow()
        if (!workspaceDir.isDirectory) {
            return Result.failure(
                NoteWriteException(NoteWriteError.WorkspaceMissing)
            )
        }

        return Result.success(workspaceDir)
    }
}
