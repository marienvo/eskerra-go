package com.eskerra.go

import android.content.Context
import com.eskerra.go.app.BoardUseCases
import com.eskerra.go.core.repository.ActiveBoardStore
import com.eskerra.go.core.repository.BoardRepository
import com.eskerra.go.core.repository.NoteRegistryCachePort
import com.eskerra.go.core.repository.NoteWriteRepository
import com.eskerra.go.core.usecase.CreateBoardNote
import com.eskerra.go.core.usecase.DiscoverBoards
import com.eskerra.go.core.usecase.LoadBoard
import com.eskerra.go.core.usecase.NoteEditability
import com.eskerra.go.core.usecase.RecordOpenedNote
import com.eskerra.go.data.board.DataStoreRecentNotesStore

internal fun buildBoardUseCases(
    context: Context,
    repository: BoardRepository,
    registryCache: NoteRegistryCachePort,
    writeRepository: NoteWriteRepository,
    activeStore: ActiveBoardStore
): BoardUseCases {
    val recents = DataStoreRecentNotesStore(context)
    return BoardUseCases(
        discover = DiscoverBoards(registryCache, repository),
        load = LoadBoard(registryCache, repository),
        activeStore = activeStore,
        create = CreateBoardNote(repository, writeRepository, registryCache),
        recents = recents,
        recordOpened = RecordOpenedNote(NoteEditability(repository), recents)
    )
}
