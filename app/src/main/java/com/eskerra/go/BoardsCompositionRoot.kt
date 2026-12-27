package com.eskerra.go

import com.eskerra.go.app.BoardUseCases
import com.eskerra.go.core.repository.ActiveBoardStore
import com.eskerra.go.core.repository.NoteRegistryCachePort
import com.eskerra.go.core.usecase.DiscoverBoards
import com.eskerra.go.core.usecase.LoadBoard
import com.eskerra.go.data.board.FileBoardRepository
import com.eskerra.go.data.git.JGitNoteCommitTimes

internal fun buildBoardUseCases(
    registryCache: NoteRegistryCachePort,
    activeStore: ActiveBoardStore
): BoardUseCases {
    val repository = FileBoardRepository(JGitNoteCommitTimes())
    return BoardUseCases(
        discover = DiscoverBoards(registryCache, repository),
        load = LoadBoard(registryCache, repository),
        activeStore = activeStore
    )
}
