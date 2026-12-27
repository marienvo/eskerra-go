package com.eskerra.go.core.repository

import com.eskerra.go.core.board.BoardNoteColor
import com.eskerra.go.core.board.BoardOrder
import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.WorkspaceConfig
import java.io.File

/** What a Board reads beside the note registry. */
data class BoardFiles(
    val order: BoardOrder,
    val colors: Map<NoteId, BoardNoteColor>,
    /** Commit times found earlier; 0 when the content was not committed then. */
    val knownCommitTimes: Map<NoteId, Long>
)

/** Read-only access to Board markers and what their cards show. */
interface BoardRepository {
    /** Those of [directories] that are a Board. */
    suspend fun boardsIn(
        config: WorkspaceConfig,
        filesDir: File,
        directories: Set<String>
    ): List<BoardRef>

    /** `null` when [board] is not a Board (any more). */
    suspend fun read(
        config: WorkspaceConfig,
        filesDir: File,
        board: BoardRef,
        notes: List<NoteSummary>
    ): BoardFiles?

    /** Commit time per note, 0 when its content is not committed. May take seconds. */
    suspend fun commitTimes(
        config: WorkspaceConfig,
        filesDir: File,
        notes: List<NoteSummary>
    ): Map<NoteId, Long>
}
