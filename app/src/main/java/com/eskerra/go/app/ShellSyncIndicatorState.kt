package com.eskerra.go.app

import com.eskerra.go.core.model.SyncSituation
import com.eskerra.go.feature.repositories.RepositoryStatus

/** The shell's sync dot and the tile on More that explains it. */
data class ShellSyncIndicatorState(
    val situation: SyncSituation,
    /** Every repository; empty until launch has settled. */
    val repositories: List<RepositoryStatus> = emptyList(),
    val countNotes: suspend () -> Int? = { null }
)
