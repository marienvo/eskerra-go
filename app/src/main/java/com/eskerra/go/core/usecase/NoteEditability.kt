package com.eskerra.go.core.usecase

import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.BoardRepository
import com.eskerra.go.core.repository.NoteflowRepository
import com.eskerra.go.core.todayhub.NoteflowConfig
import com.eskerra.go.core.todayhub.TodayHubDiscovery
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Which notes may be edited: those in an inbox, those directly in a Board, and the weeks of a
 * noteflow.
 */
class NoteEditability(
    private val boards: BoardRepository? = null,
    private val noteflows: NoteflowRepository? = null
) {

    private val knownFolders = ConcurrentHashMap<Pair<String, String>, Boolean>()

    suspend fun canEdit(config: WorkspaceConfig, filesDir: File, note: NoteSummary): Boolean =
        note.isInbox ||
            boardOf(config, filesDir, note.id) != null ||
            weekOf(config, filesDir, note.id) != null

    /** What the last look at the note's folder said, for a first picture without waiting. */
    fun lastKnown(config: WorkspaceConfig, note: NoteSummary): Boolean =
        note.isInbox || knownFolders[folderKey(config, note.id)] == true

    /** The Board that [noteId] is a card of. */
    suspend fun boardOf(config: WorkspaceConfig, filesDir: File, noteId: NoteId): BoardRef? {
        val directory = TodayHubDiscovery.directoryOf(noteId.value)
        if (directory.isEmpty() || !noteId.value.endsWith(".md", ignoreCase = true)) return null
        val board = runCatching { boards?.boardsIn(config, filesDir, setOf(directory)) }
            .getOrElse { return null }
            ?.firstOrNull()
        knownFolders[folderKey(config, noteId)] = board != null
        return board
    }

    /** The noteflow that [noteId] is a week of. The week needs no file yet. */
    suspend fun weekOf(config: WorkspaceConfig, filesDir: File, noteId: NoteId): NoteflowConfig? {
        if (!TodayHubDiscovery.hasRowFileName(noteId)) return null
        return noteflows?.at(config, filesDir, TodayHubDiscovery.directoryOf(noteId.value))
    }

    private fun folderKey(config: WorkspaceConfig, noteId: NoteId) =
        config.relativePath to TodayHubDiscovery.directoryOf(noteId.value)
}
