package com.eskerra.go.core.repository

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.model.WorkspaceConfig
import java.io.File
import kotlinx.coroutines.flow.StateFlow

/** Cache abstraction for the shared note registry; implemented by `NoteRegistryCache`. */
interface NoteRegistryCachePort {
    /** Shared in-memory registry; `null` until the first successful [current]/[refresh]. */
    val registry: StateFlow<NoteRegistry?>

    suspend fun current(config: WorkspaceConfig, filesDir: File): NoteRegistry?
    suspend fun refresh(config: WorkspaceConfig, filesDir: File): Result<NoteRegistry>

    /**
     * Publishes the current state of just these notes, without waiting for a running scan. Falls
     * back to [refresh] when nothing is cached yet.
     */
    suspend fun patch(
        config: WorkspaceConfig,
        filesDir: File,
        noteIds: Set<NoteId>
    ): Result<NoteRegistry> = refresh(config, filesDir)
    suspend fun refreshAffected(
        config: WorkspaceConfig,
        filesDir: File,
        noteIds: Set<NoteId>
    ): Result<NoteRegistry> = refresh(config, filesDir)
}
