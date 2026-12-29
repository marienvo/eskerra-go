package com.eskerra.go.core.usecase

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.RecentNotesStore
import java.io.File

/** Remembers that a note was opened, when it is a card of a Board. */
class RecordOpenedNote(private val boardOf: BoardOfNote, private val store: RecentNotesStore) {
    suspend operator fun invoke(config: WorkspaceConfig, filesDir: File, noteId: NoteId) {
        val board = boardOf(config, filesDir, noteId) ?: return
        store.opened(config, board.directory, noteId)
    }
}
