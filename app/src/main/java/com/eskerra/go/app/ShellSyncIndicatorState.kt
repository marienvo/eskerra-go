package com.eskerra.go.app

import com.eskerra.go.core.model.SyncSituation

/** The shell's sync dot and the menu line that explains it. */
data class ShellSyncIndicatorState(
    val situation: SyncSituation,
    val countNotes: suspend () -> Int? = { null }
)
