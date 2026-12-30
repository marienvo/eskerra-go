package com.eskerra.go.core.usecase

import com.eskerra.go.core.model.EditableNote
import com.eskerra.go.core.model.NoteContentError
import com.eskerra.go.core.model.NoteContentException
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteIndexError
import com.eskerra.go.core.model.NoteIndexException
import com.eskerra.go.core.model.NotePath
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.NoteContentRepository
import com.eskerra.go.core.repository.NoteRegistryCachePort
import com.eskerra.go.core.todayhub.NoteflowConfig
import com.eskerra.go.core.todayhub.TodayHubRowColumns
import java.io.File

/**
 * Loads note content for the editor and derives editability from [NoteEditability].
 *
 * Uses the cached registry, so opening the editor does not wait for a vault scan. It scans only
 * when nothing is cached yet, or when the cache does not know the note.
 */
class LoadEditableNote(
    private val registryCache: NoteRegistryCachePort,
    private val contentRepository: NoteContentRepository,
    private val editability: NoteEditability = NoteEditability()
) {

    suspend operator fun invoke(
        config: WorkspaceConfig,
        filesDir: File,
        noteId: NoteId
    ): Result<EditableNote> {
        if (NotePath.fromRelativePath(noteId.value).isFailure) {
            return Result.failure(NoteContentException(NoteContentError.InvalidNoteId))
        }

        editability.weekOf(config, filesDir, noteId)?.let { flow ->
            return loadWeek(config, filesDir, noteId, flow)
        }

        val cached = registryCache.current(config, filesDir)?.notes?.find { it.id == noteId }
        val summary = cached ?: registryCache.refresh(config, filesDir)
            .getOrElse { return Result.failure(registryFailure(it)) }
            .notes.find { it.id == noteId }
            ?: return Result.failure(NoteContentException(NoteContentError.NotFound))

        val contentResult = contentRepository.load(config, filesDir, noteId)
        if (contentResult.isFailure) {
            return Result.failure(contentResult.exceptionOrNull()!!)
        }

        val content = contentResult.getOrThrow()
        return Result.success(
            EditableNote(
                id = summary.id,
                path = content.path,
                title = summary.title,
                markdown = content.markdown,
                isInbox = summary.isInbox,
                canEdit = editability.canEdit(config, filesDir, summary)
            )
        )
    }

    /** A week may have no file yet, and the registry then does not know it: it starts empty. */
    private suspend fun loadWeek(
        config: WorkspaceConfig,
        filesDir: File,
        noteId: NoteId,
        flow: NoteflowConfig
    ): Result<EditableNote> {
        val markdown = contentRepository.load(config, filesDir, noteId).fold(
            onSuccess = { it.markdown },
            onFailure = { error ->
                if ((error as? NoteContentException)?.error != NoteContentError.NotFound) {
                    return Result.failure(error)
                }
                ""
            }
        )
        val named = listOf<String?>(null) + flow.settings.columns
        val sections = TodayHubRowColumns.sectionCount(markdown, named.size)
        return Result.success(
            EditableNote(
                id = noteId,
                path = NotePath(noteId.value),
                title = flow.title,
                markdown = markdown,
                isInbox = false,
                canEdit = true,
                columnHeaders = List(sections) { named.getOrNull(it) }
            )
        )
    }

    internal companion object {
        private fun registryFailure(cause: Throwable?): NoteContentException {
            if (cause is NoteIndexException) {
                val error = when (cause.error) {
                    is NoteIndexError.InvalidWorkspacePath ->
                        NoteContentError.InvalidWorkspacePath
                    is NoteIndexError.WorkspaceMissing ->
                        NoteContentError.WorkspaceMissing
                    is NoteIndexError.ScanFailed ->
                        NoteContentError.ReadFailed(cause.error.detail)
                }
                return NoteContentException(error)
            }
            return NoteContentException(NoteContentError.ReadFailed(cause?.message))
        }
    }
}
