package com.eskerra.go.app

import androidx.compose.runtime.staticCompositionLocalOf
import com.eskerra.go.core.repository.NetworkStatus
import com.eskerra.go.core.repository.UnpushedNotes
import kotlinx.coroutines.flow.flowOf

/** What the shell's sync dot observes beyond the sync record; provided by the activity. */
data class SyncObservers(val network: NetworkStatus, val unpushed: UnpushedNotes)

val LocalSyncObservers = staticCompositionLocalOf {
    SyncObservers(network = { flowOf(true) }, unpushed = { _, _ -> null })
}
