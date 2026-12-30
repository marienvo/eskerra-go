package com.eskerra.go.core.usecase

import com.eskerra.go.core.model.EditableNote
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NotePath
import com.eskerra.go.core.model.NoteWriteError
import com.eskerra.go.core.model.NoteWriteException
import com.eskerra.go.core.model.SaveNoteError
import com.eskerra.go.core.model.SaveNoteException
import com.eskerra.go.core.model.SaveNoteResult
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.NoteContentCachePort
import com.eskerra.go.core.repository.NoteRegistryCachePort
import com.eskerra.go.core.repository.NoteWriteRepository
import java.io.File

/**
 * Validates editability, writes markdown, and updates that note in the registry. It does not read Git status:
 * that walks the whole working tree, and the caller leaves the editor as soon as this returns.
 */
class SaveNote(
    private val writeRepository: NoteWriteRepository,
    private val registryCache: NoteRegistryCachePort,
    private val contentCache: NoteContentCachePort? = null,
    private val editability: NoteEditability = NoteEditability()
) {

    suspend operator fun invoke(
        config: WorkspaceConfig,
        filesDir: File,
        noteId: NoteId,
        markdown: String,
        /** When set, the write only happens if the file still holds this. */
        expectedMarkdown: String? = null
    ): Result<SaveNoteResult> {
        val notePath = NotePath.fromRelativePath(noteId.value).getOrElse {
            return Result.failure(SaveNoteException(SaveNoteError.InvalidNoteId))
        }

        if (editability.weekOf(config, filesDir, noteId) != null) {
            return saveWeek(config, filesDir, notePath, markdown, expectedMarkdown.orEmpty())
        }

        val registry = when (val cached = registryCache.current(config, filesDir)) {
            null -> {
                val registryResult = registryCache.refresh(config, filesDir)
                if (registryResult.isFailure) {
                    return Result.failure(
                        SaveNoteException(
                            SaveNoteError.RegistryRefreshFailed(
                                registryResult.exceptionOrNull()?.message
                            )
                        )
                    )
                }
                registryResult.getOrThrow()
            }
            else -> cached
        }
        val summary = registry.notes.find { it.id == noteId }
            ?: return Result.failure(SaveNoteException(SaveNoteError.NotFound))

        if (!editability.canEdit(config, filesDir, summary)) {
            return Result.failure(SaveNoteException(SaveNoteError.ReadOnlyNote))
        }

        if (expectedMarkdown == null) {
            writeRepository.write(config, filesDir, notePath, markdown).getOrElse { error ->
                return Result.failure(mapWriteFailure(error))
            }
        } else {
            val written = writeRepository
                .writeIfUnchanged(config, filesDir, notePath, expectedMarkdown, markdown)
                .getOrElse { error -> return Result.failure(mapWriteFailure(error)) }
            if (!written) {
                contentCache?.evict(noteId)
                return Result.failure(SaveNoteException(SaveNoteError.ChangedOnDisk))
            }
        }

        contentCache?.evict(noteId)
        // The note is on disk now, so the save has succeeded even if reading it back does not.
        val saved = registryCache.patch(config, filesDir, setOf(noteId)).getOrNull()
            ?.notes?.find { it.id == noteId }
            ?: summary

        return Result.success(
            SaveNoteResult(
                note = EditableNote(
                    id = saved.id,
                    path = notePath,
                    title = saved.title,
                    markdown = markdown,
                    isInbox = saved.isInbox,
                    canEdit = true
                )
            )
        )
    }

    /**
     * A week is only ever written over the version that was opened, since Studio edits it too. One
     * without a file counts as empty, and saving it empty removes the file.
     */
    private suspend fun saveWeek(
        config: WorkspaceConfig,
        filesDir: File,
        notePath: NotePath,
        markdown: String,
        expected: String
    ): Result<SaveNoteResult> {
        val noteId = NoteId(notePath.value)
        val written = writeRepository.replaceWeek(config, filesDir, notePath, expected, markdown)
            .getOrElse { error -> return Result.failure(mapWriteFailure(error)) }
        contentCache?.evict(noteId)
        if (!written) return Result.failure(SaveNoteException(SaveNoteError.ChangedOnDisk))
        val saved = registryCache.patch(config, filesDir, setOf(noteId)).getOrNull()
            ?.notes?.find { it.id == noteId }
        return Result.success(
            SaveNoteResult(
                note = EditableNote(
                    id = noteId,
                    path = notePath,
                    title = saved?.title.orEmpty(),
                    markdown = markdown,
                    isInbox = false,
                    canEdit = true
                )
            )
        )
    }

    internal companion object {
        private fun mapWriteFailure(error: Throwable): SaveNoteException {
            if (error is NoteWriteException) {
                val mapped = when (error.error) {
                    NoteWriteError.InvalidWorkspacePath ->
                        SaveNoteError.InvalidWorkspacePath
                    NoteWriteError.WorkspaceMissing ->
                        SaveNoteError.WorkspaceMissing
                    NoteWriteError.InvalidNotePath ->
                        SaveNoteError.InvalidNoteId
                    is NoteWriteError.WriteFailed ->
                        SaveNoteError.WriteFailed(error.error.detail)
                    is NoteWriteError.DeleteFailed ->
                        SaveNoteError.WriteFailed(error.error.detail)
                }
                return SaveNoteException(mapped)
            }
            return SaveNoteException(SaveNoteError.WriteFailed(error.message))
        }
    }
}
