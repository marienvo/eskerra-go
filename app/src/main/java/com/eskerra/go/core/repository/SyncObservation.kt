package com.eskerra.go.core.repository

import com.eskerra.go.core.model.WorkspaceConfig
import java.io.File
import kotlinx.coroutines.flow.Flow

/** Whether the device has a network that actually reaches the internet. */
fun interface NetworkStatus {
    fun online(): Flow<Boolean>
}

/** How many notes differ from what was last seen on the remote; `null` when unknown. */
fun interface UnpushedNotes {
    suspend fun count(config: WorkspaceConfig, filesDir: File): Int?
}
