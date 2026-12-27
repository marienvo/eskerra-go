package com.eskerra.go.data.git

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Process-wide locks around the vault repository. A single instance must be shared by all users.
 *
 * [mutex] serializes every working-tree and index mutation and is held only for local work, so
 * saving a note never waits for the network. [syncRun] keeps one sync (or one change of branch,
 * remote or workspace) running at a time. Take [syncRun] before [mutex], never the other way round.
 */
class GitSyncMutex {
    val mutex = Mutex()
    val syncRun = Mutex()

    /** For changes that must not happen while a sync is between two of its local phases. */
    suspend inline fun <T> exclusive(block: () -> T): T =
        syncRun.withLock { mutex.withLock { block() } }
}
