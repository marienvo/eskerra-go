package com.eskerra.go.core.repository

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.WorkspaceConfig
import java.io.File

/** Refreshes the in-memory note registry from the configured workspace directory. */
interface NoteRegistryRepository {
    /**
     * Walks the workspace and rebuilds the registry. When [previousRegistry] is supplied, the
     * scan reuses summaries for files whose mtime + size are unchanged (incremental rescan);
     * pass `null` to force a full read of every note.
     */
    suspend fun refresh(
        config: WorkspaceConfig,
        filesDir: File,
        previousRegistry: NoteRegistry? = null
    ): Result<NoteRegistry>

    /** A scan started after this call, for changes already written to disk. */
    suspend fun refreshFresh(
        config: WorkspaceConfig,
        filesDir: File,
        previousRegistry: NoteRegistry?
    ): Result<NoteRegistry> = refresh(config, filesDir, previousRegistry)

    /**
     * Reads one note without walking the workspace. A success holding `null` means a scan would not
     * list it; a failure means only a full [refresh] can tell.
     */
    suspend fun summarize(
        config: WorkspaceConfig,
        filesDir: File,
        noteId: NoteId,
        previous: NoteSummary?
    ): Result<NoteSummary?> = Result.failure(UnsupportedOperationException())
}
