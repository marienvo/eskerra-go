package com.eskerra.go.app

import com.eskerra.go.core.model.DurableSyncRecord
import com.eskerra.go.core.model.SyncDot
import com.eskerra.go.core.model.SyncSituation
import com.eskerra.go.core.model.dot
import com.eskerra.go.core.model.nextSituationChangeAt
import com.eskerra.go.core.model.syncSituation
import com.eskerra.go.data.workspace.StoredRepositories
import com.eskerra.go.feature.repositories.RepositoryStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.transformLatest

/** How the sync of every repository stands, the active one included. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun repositoryStatuses(
    stored: Flow<StoredRepositories>,
    recordOf: (relativePath: String) -> Flow<DurableSyncRecord>,
    online: Boolean,
    clock: () -> Long = System::currentTimeMillis
): Flow<List<RepositoryStatus>> = stored.distinctUntilChanged().flatMapLatest { repositories ->
    if (repositories.all.isEmpty()) return@flatMapLatest flowOf(emptyList())
    combine(
        repositories.all.map { config ->
            val hasRemote = !config.remoteUri.isNullOrBlank()
            recordOf(config.relativePath).situations(online, hasRemote, clock)
        }
    ) { situations ->
        repositories.all.mapIndexed { index, config ->
            RepositoryStatus(
                config = config,
                active = config.relativePath == repositories.activePath,
                situation = situations[index]
            )
        }
    }
}

/** Also tells what changes by time alone, such as a push that is overdue. */
@OptIn(ExperimentalCoroutinesApi::class)
private fun Flow<DurableSyncRecord>.situations(
    online: Boolean,
    hasRemote: Boolean,
    clock: () -> Long
): Flow<SyncSituation> = transformLatest { record ->
    while (true) {
        val now = clock()
        emit(syncSituation(record, online, hasRemote, now))
        val next = nextSituationChangeAt(record, now) ?: break
        delay(next - now)
    }
}.distinctUntilChanged()

/** The repositories other than the active one that did not sync as they should. */
internal fun List<RepositoryStatus>.othersWithProblem(): List<RepositoryStatus> =
    filter { !it.active && it.situation.dot != SyncDot.None }

/** The dot on More: the worst of all repositories. */
internal fun ShellSyncIndicatorState.worstDot(): SyncDot =
    (repositories.othersWithProblem().map { it.situation.dot } + situation.dot).max()
