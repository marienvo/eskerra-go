package com.eskerra.go.core.usecase

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.NoteflowRepository
import com.eskerra.go.core.todayhub.NoteflowConfig
import com.eskerra.go.core.todayhub.TodayHubDiscovery
import java.io.File

/** The noteflow that a note is a week of: the one whose marker is beside it. */
class FlowOfWeek(private val noteflows: NoteflowRepository) {

    /** The week needs no file yet. */
    suspend operator fun invoke(
        config: WorkspaceConfig,
        filesDir: File,
        noteId: NoteId
    ): NoteflowConfig? {
        if (!TodayHubDiscovery.hasRowFileName(noteId)) return null
        return noteflows.at(config, filesDir, TodayHubDiscovery.directoryOf(noteId.value))
    }
}
