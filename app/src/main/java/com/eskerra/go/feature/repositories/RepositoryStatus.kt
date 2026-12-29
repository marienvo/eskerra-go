package com.eskerra.go.feature.repositories

import com.eskerra.go.core.model.SyncSituation
import com.eskerra.go.core.model.WorkspaceConfig

/** One repository on this device, and how its sync stands. */
data class RepositoryStatus(
    val config: WorkspaceConfig,
    val active: Boolean,
    val situation: SyncSituation
)
