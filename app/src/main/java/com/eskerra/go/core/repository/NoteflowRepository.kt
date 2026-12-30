package com.eskerra.go.core.repository

import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.todayhub.NoteflowConfig
import com.eskerra.go.core.todayhub.TodayHubDiscovery
import java.io.File

fun interface NoteflowRepository {
    suspend fun discover(config: WorkspaceConfig, filesDir: File): Result<List<NoteflowConfig>>

    /** The noteflow whose marker is directly in [directory], as it is on disk now. */
    suspend fun at(config: WorkspaceConfig, filesDir: File, directory: String): NoteflowConfig? =
        discover(config, filesDir).getOrNull()
            ?.firstOrNull { TodayHubDiscovery.directoryOf(it.id.value) == directory }
}
