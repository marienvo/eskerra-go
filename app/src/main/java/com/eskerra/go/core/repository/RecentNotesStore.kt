package com.eskerra.go.core.repository

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.WorkspaceConfig
import kotlinx.coroutines.flow.Flow

/** The notes last opened on this device, per folder. Never part of the vault. */
interface RecentNotesStore {
    /** Last opened first. A note may be gone by now. */
    fun recent(config: WorkspaceConfig, directory: String): Flow<List<NoteId>>

    suspend fun opened(config: WorkspaceConfig, directory: String, noteId: NoteId)
}
