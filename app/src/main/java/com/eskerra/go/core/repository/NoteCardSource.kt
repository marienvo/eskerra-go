package com.eskerra.go.core.repository

import com.eskerra.go.core.markdown.NoteCard
import com.eskerra.go.core.model.NoteId

interface NoteCardSource {
    /** The last loaded card, for painting without a placeholder frame. */
    fun cached(noteId: NoteId): NoteCard?

    /** Reads the note again; `null` when it cannot be read. */
    suspend fun load(noteId: NoteId): NoteCard?
}
