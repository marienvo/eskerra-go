package com.eskerra.go.core.usecase

import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.BoardRepository
import com.eskerra.go.core.todayhub.TodayHubDiscovery
import java.io.File

/** The Board that a note is a card of: the one whose folder directly holds it. */
class BoardOfNote(private val boards: BoardRepository) {

    suspend operator fun invoke(
        config: WorkspaceConfig,
        filesDir: File,
        noteId: NoteId
    ): BoardRef? {
        val directory = TodayHubDiscovery.directoryOf(noteId.value)
        if (directory.isEmpty() || !noteId.value.endsWith(".md", ignoreCase = true)) return null
        return runCatching { boards.boardsIn(config, filesDir, setOf(directory)) }
            .getOrElse { return null }
            .firstOrNull()
    }
}
