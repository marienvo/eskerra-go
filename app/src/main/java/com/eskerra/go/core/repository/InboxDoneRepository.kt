package com.eskerra.go.core.repository

import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.WorkspaceConfig
import java.io.File

/** Writes the done marks of one note's inbox rows. */
interface InboxDoneRepository {
    /** [dated] is the listed revision of a dated note whose row is marked done. */
    suspend fun markDone(config: WorkspaceConfig, filesDir: File, dated: NoteSummary): Result<Unit>
}
