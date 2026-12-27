package com.eskerra.go.core.usecase

import com.eskerra.go.core.board.Board
import com.eskerra.go.core.board.BoardNote
import com.eskerra.go.core.board.BoardNotes
import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.BoardFiles
import com.eskerra.go.core.repository.BoardRepository
import com.eskerra.go.core.repository.NoteRegistryCachePort
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.transformLatest

/**
 * One Board, again for every registry the app publishes; `null` when it is no Board any more.
 * Cards come first; dates that must be read from history follow as a second value.
 */
class LoadBoard(
    private val registryCache: NoteRegistryCachePort,
    private val repository: BoardRepository
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    operator fun invoke(config: WorkspaceConfig, filesDir: File, ref: BoardRef): Flow<Board?> =
        registryCache.registry
            // Promotes the stored registry after a restart; it does not scan.
            .onStart { registryCache.current(config, filesDir) }
            .filterNotNull()
            .transformLatest { emitBoard(config, filesDir, ref, it) }
            .distinctUntilChanged()

    private suspend fun FlowCollector<Board?>.emitBoard(
        config: WorkspaceConfig,
        filesDir: File,
        ref: BoardRef,
        registry: NoteRegistry
    ) {
        val notes = BoardNotes.membersOf(registry, ref.directory)
        val files = repository.read(config, filesDir, ref, notes) ?: return emit(null)
        emit(board(ref, notes, files, files.knownCommitTimes))
        val undated = notes.filter {
            it.committedAtEpochMillis == 0L && (files.knownCommitTimes[it.id] ?: 0L) == 0L
        }
        if (undated.isEmpty()) return
        val found = repository.commitTimes(config, filesDir, undated)
        emit(board(ref, notes, files, files.knownCommitTimes + found))
    }

    private fun board(
        ref: BoardRef,
        notes: List<NoteSummary>,
        files: BoardFiles,
        commitTimes: Map<NoteId, Long>
    ) = Board(
        ref = ref,
        order = files.order,
        notes = notes.map { note ->
            val committedAt = note.committedAtEpochMillis.takeIf { it > 0L } ?: commitTimes[note.id]
            BoardNote(
                summary = note,
                color = files.colors[note.id],
                changedAtEpochMillis = committedAt
                    ?.let { note.copy(committedAtEpochMillis = it).changedAtEpochMillis }
            )
        }
    )
}
