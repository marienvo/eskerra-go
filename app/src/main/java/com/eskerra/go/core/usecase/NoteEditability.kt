package com.eskerra.go.core.usecase

import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.BoardRepository
import com.eskerra.go.core.todayhub.TodayHubDiscovery
import java.io.File

/** Which notes may be edited: those in an inbox and those directly in a Board. */
class NoteEditability(private val boards: BoardRepository? = null) {

    suspend fun canEdit(config: WorkspaceConfig, filesDir: File, note: NoteSummary): Boolean =
        note.isInbox || boardOf(config, filesDir, note.id) != null

    /** The Board that [noteId] is a card of. */
    suspend fun boardOf(config: WorkspaceConfig, filesDir: File, noteId: NoteId): BoardRef? {
        val directory = TodayHubDiscovery.directoryOf(noteId.value)
        if (directory.isEmpty() || !noteId.value.endsWith(".md", ignoreCase = true)) return null
        return runCatching { boards?.boardsIn(config, filesDir, setOf(directory)) }
            .getOrNull()
            ?.firstOrNull()
    }
}
