package com.eskerra.go.core.usecase

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NotePath
import com.eskerra.go.core.model.NoteWriteError
import com.eskerra.go.core.model.NoteWriteException
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.NoteContentCachePort
import com.eskerra.go.core.repository.NoteRegistryCachePort
import com.eskerra.go.core.repository.NoteWriteRepository
import java.io.File

/** Deletes one note, wherever it is in the workspace. Asking first is up to the caller. */
class DeleteNote(
    private val writeRepository: NoteWriteRepository,
    private val registryCache: NoteRegistryCachePort,
    private val contentCache: NoteContentCachePort? = null
) {
    suspend operator fun invoke(
        config: WorkspaceConfig,
        filesDir: File,
        noteId: NoteId
    ): Result<Unit> {
        val notePath = NotePath.fromRelativePath(noteId.value).getOrElse {
            return Result.failure(NoteWriteException(NoteWriteError.InvalidNotePath))
        }
        writeRepository.delete(config, filesDir, notePath).onFailure { return Result.failure(it) }
        contentCache?.evict(noteId)
        // The file is gone, so the delete has succeeded; the next scan corrects a failed patch.
        registryCache.patch(config, filesDir, setOf(noteId))
        return Result.success(Unit)
    }
}
