package com.eskerra.go.core.board

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteSummary

/** A folder that holds a Board marker. [directory] is relative to the vault. */
data class BoardRef(val directory: String) {
    val name: String get() = directory.substringAfterLast('/')
}

/** One card. [changedAtEpochMillis] is null until the version history has been asked. */
data class BoardNote(
    val summary: NoteSummary,
    val color: BoardNoteColor?,
    val changedAtEpochMillis: Long?
) {
    val id: NoteId get() = summary.id
    val stem: String get() = BoardConfig.stemOf(summary.fileName)
}

data class Board(val ref: BoardRef, val order: BoardOrder, val notes: List<BoardNote>)
