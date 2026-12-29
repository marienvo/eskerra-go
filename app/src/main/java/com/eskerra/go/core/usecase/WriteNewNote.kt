package com.eskerra.go.core.usecase

import com.eskerra.go.core.inbox.InboxMarkdownFileName
import com.eskerra.go.core.model.CreateInboxNoteResult
import com.eskerra.go.core.model.CreateNoteError
import com.eskerra.go.core.model.CreateNoteException
import com.eskerra.go.core.model.EditableNote
import com.eskerra.go.core.model.InboxNoteDraft
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NotePath
import com.eskerra.go.core.model.NoteWriteError
import com.eskerra.go.core.model.NoteWriteException
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.NoteRegistryCachePort
import com.eskerra.go.core.repository.NoteWriteRepository
import java.io.File

/**
 * Writes compose draft text as a new note under a name that is still free in its folder, and adds
 * it to the registry.
 */
internal class WriteNewNote(
    private val writeRepository: NoteWriteRepository,
    private val registryCache: NoteRegistryCachePort,
    private val maxCollisionAttempts: Int
) {

    suspend operator fun invoke(
        config: WorkspaceConfig,
        filesDir: File,
        draft: String,
        /** The folder, with a slash at its end. */
        prefix: String,
        isInbox: Boolean
    ): Result<CreateInboxNoteResult> {
        if (!InboxNoteDraft.hasNonBlankTitle(draft)) {
            return Result.failure(
                CreateNoteException(CreateNoteError.WriteFailed("Title must not be blank"))
            )
        }

        val markdown = InboxNoteDraft.toMarkdown(draft)
        val stem = InboxNoteDraft.toFilenameStem(InboxNoteDraft.extractTitleLine(draft))
        val notePath = allocatePath(config, filesDir, stem, prefix)
            .getOrElse { return Result.failure(it) }

        writeRepository.write(config, filesDir, notePath, markdown).getOrElse { error ->
            return Result.failure(mapWriteFailure(error))
        }

        // The note is on disk now: failing here would invite a second copy of it.
        val noteId = NoteId(notePath.value)
        val summary = registryCache.patch(config, filesDir, setOf(noteId)).getOrNull()
            ?.notes?.find { it.id == noteId }

        return Result.success(
            CreateInboxNoteResult(
                note = EditableNote(
                    id = noteId,
                    path = notePath,
                    title = summary?.title ?: InboxNoteDraft.extractTitleLine(draft),
                    markdown = markdown,
                    isInbox = isInbox
                )
            )
        )
    }

    private suspend fun allocatePath(
        config: WorkspaceConfig,
        filesDir: File,
        stem: String,
        prefix: String
    ): Result<NotePath> {
        val templatePath = NotePath.fromRelativePath(
            prefix + InboxMarkdownFileName.markdownFileNameForStem(stem)
        ).getOrElse {
            return Result.failure(CreateNoteException(CreateNoteError.WriteFailed(it.message)))
        }
        val occupiedNames = writeRepository.listSiblingNames(config, filesDir, templatePath)
            .getOrElse { error -> return Result.failure(mapWriteFailure(error)) }
            .toMutableSet()
        for (attempt in 1..maxCollisionAttempts) {
            val filename = InboxMarkdownFileName.pickNextInboxMarkdownFileName(stem, occupiedNames)
            val candidatePath = prefix + filename

            val notePath = NotePath.fromRelativePath(candidatePath).getOrElse {
                return Result.failure(
                    CreateNoteException(CreateNoteError.WriteFailed(it.message))
                )
            }

            if (!notePath.value.startsWith(prefix)) {
                return Result.failure(
                    CreateNoteException(
                        CreateNoteError.WriteFailed("Path must start with $prefix")
                    )
                )
            }

            val exists = writeRepository.exists(config, filesDir, notePath).getOrElse { error ->
                return Result.failure(mapWriteFailure(error))
            }

            if (!exists) {
                return Result.success(notePath)
            }
            occupiedNames += filename
        }

        return Result.failure(
            CreateNoteException(
                CreateNoteError.WriteFailed("Could not allocate a unique filename")
            )
        )
    }

    private companion object {
        fun mapWriteFailure(error: Throwable): CreateNoteException {
            if (error is NoteWriteException) {
                val mapped = when (error.error) {
                    NoteWriteError.InvalidWorkspacePath ->
                        CreateNoteError.InvalidWorkspacePath
                    NoteWriteError.WorkspaceMissing ->
                        CreateNoteError.WorkspaceMissing
                    NoteWriteError.InvalidNotePath,
                    NoteWriteError.NotUtf8,
                    is NoteWriteError.WriteFailed,
                    is NoteWriteError.DeleteFailed ->
                        CreateNoteError.WriteFailed(
                            (error.error as? NoteWriteError.WriteFailed)?.detail
                                ?: (error.error as? NoteWriteError.DeleteFailed)?.detail
                        )
                }
                return CreateNoteException(mapped)
            }
            return CreateNoteException(CreateNoteError.WriteFailed(error.message))
        }
    }
}
