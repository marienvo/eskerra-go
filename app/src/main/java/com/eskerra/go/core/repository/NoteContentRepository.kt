package com.eskerra.go.core.repository

import com.eskerra.go.core.model.NoteContent
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.WorkspaceConfig
import java.io.File

/** Loads the markdown body for a single note from the configured workspace. */
interface NoteContentRepository {
    suspend fun load(config: WorkspaceConfig, filesDir: File, noteId: NoteId): Result<NoteContent>

    /**
     * What is in memory for [noteId], without checking that it is current; null when nothing is.
     * For a first picture only: follow it with [load].
     */
    fun peek(config: WorkspaceConfig, noteId: NoteId): NoteContent? = null
}
