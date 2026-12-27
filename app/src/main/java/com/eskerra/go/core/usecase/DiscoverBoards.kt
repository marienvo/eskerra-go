package com.eskerra.go.core.usecase

import com.eskerra.go.core.board.BoardNotes
import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.core.inbox.NaturalOrder
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.BoardRepository
import com.eskerra.go.core.repository.NoteRegistryCachePort
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map

/**
 * The vault's Boards by name, again whenever the set of note folders changes. It checks only
 * folders the registry already knows and never walks the vault. A marker that comes or goes in a
 * known folder is seen by collecting anew.
 */
class DiscoverBoards(
    private val registryCache: NoteRegistryCachePort,
    private val repository: BoardRepository
) {
    operator fun invoke(config: WorkspaceConfig, filesDir: File): Flow<List<BoardRef>> =
        registryCache.registry.filterNotNull()
            .conflate()
            .map(BoardNotes::candidateDirectories)
            .distinctUntilChanged()
            .map { directories ->
                repository.boardsIn(config, filesDir, directories)
                    .sortedWith(
                        compareBy<BoardRef, String>(NaturalOrder) { it.name }
                            .thenBy { it.directory }
                    )
            }
            .catch { }
}
