package com.eskerra.go.core.usecase

import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.core.model.CreateInboxNoteResult
import com.eskerra.go.core.model.CreateNoteError
import com.eskerra.go.core.model.CreateNoteException
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.BoardRepository
import com.eskerra.go.core.repository.NoteRegistryCachePort
import com.eskerra.go.core.repository.NoteWriteRepository
import java.io.File

/** Creates a note directly in a Board's folder. The Board's own order is left as it is. */
class CreateBoardNote(
    private val boards: BoardRepository,
    writeRepository: NoteWriteRepository,
    registryCache: NoteRegistryCachePort,
    maxCollisionAttempts: Int = 100
) {
    private val writeNewNote = WriteNewNote(writeRepository, registryCache, maxCollisionAttempts)

    suspend operator fun invoke(
        config: WorkspaceConfig,
        filesDir: File,
        board: BoardRef,
        draft: String
    ): Result<CreateInboxNoteResult> {
        // A sync may have removed the Board: writing would bring its folder back.
        val exists = runCatching {
            boards.boardsIn(config, filesDir, setOf(board.directory)).isNotEmpty()
        }.getOrDefault(false)
        if (!exists) {
            return Result.failure(
                CreateNoteException(CreateNoteError.WriteFailed("Board not found"))
            )
        }
        return writeNewNote(
            config,
            filesDir,
            draft,
            prefix = "${board.directory}/",
            isInbox = false
        )
    }
}
