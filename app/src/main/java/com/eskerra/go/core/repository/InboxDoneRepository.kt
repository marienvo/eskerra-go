package com.eskerra.go.core.repository

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.NoteToken
import com.eskerra.go.core.model.WorkspaceConfig
import java.io.File

/** The rows of one note to mark done. */
data class NoteDoneRequest(
    val noteId: NoteId,
    /** The listed revision of a dated note whose own row is marked done. */
    val dated: NoteSummary? = null,
    val tokens: List<NoteToken> = emptyList(),
    /** The revision the tokens were read from, when known. */
    val listed: NoteSummary? = null
)

/** Writes the done marks of one note's inbox rows. */
interface InboxDoneRepository {
    /** One write for everything in [request]; returns the tokens that could not be found. */
    suspend fun markDone(
        config: WorkspaceConfig,
        filesDir: File,
        request: NoteDoneRequest
    ): Result<List<NoteToken>>
}
