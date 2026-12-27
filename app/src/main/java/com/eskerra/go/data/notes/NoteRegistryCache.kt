package com.eskerra.go.data.notes

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.NoteRegistryCachePort
import com.eskerra.go.core.repository.NoteRegistryRepository
import com.eskerra.go.core.repository.NoteRegistrySnapshotStore
import com.eskerra.go.data.perf.ColdStartTrace
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Process-scoped, shared note registry with stale-while-revalidate semantics. One instance is
 * held by [com.eskerra.go.MainActivity] and consumed by every read path, so wiki-link navigation
 * and inbox/today reads no longer each re-walk the whole vault.
 *
 * - [current] serves the cached registry without scanning (in-memory → persisted snapshot → null).
 *   The in-memory hit path is lock-free, so reads stay instant even while a [refresh] is running.
 * - [refresh] incrementally rescans (reusing the cached registry as the memo base via
 *   [NoteRegistryRepository.refresh]), publishes to [registry], and persists changed snapshots
 *   asynchronously.
 * - Commit times follow in the background after a [refresh], as a second publication: reading
 *   history is slow and nothing may wait for it.
 *
 * The registry never becomes `null` again once known: a noteflow switch paints from it.
 *
 * A [Mutex] serializes refresh / cold-load so concurrent callers never trigger
 * redundant full scans or torn snapshot writes. Externally-changed files (e.g. a git pull) only
 * surface after the next [refresh]; callers must [refresh] after manual sync or when
 * external vault changes are expected.
 */
class NoteRegistryCache(
    private val repository: NoteRegistryRepository,
    private val snapshotStore: NoteRegistrySnapshotStore? = null,
    private val snapshotScope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
    private val commitTimes: CommitTimeLookup? = null
) : NoteRegistryCachePort {

    private val mutex = Mutex()
    private val datingMutex = Mutex()
    private val _registry = MutableStateFlow<NoteRegistry?>(null)

    /** Shared in-memory registry; `null` until the first successful [current] or [refresh]. */
    override val registry: StateFlow<NoteRegistry?> = _registry.asStateFlow()

    /**
     * Returns the cached registry without scanning: in-memory → persisted snapshot → `null`.
     * A persisted snapshot is promoted into memory so later reads hit the lock-free fast path.
     */
    override suspend fun current(config: WorkspaceConfig, filesDir: File): NoteRegistry? {
        _registry.value?.let { return it }
        val startedAtMs = ColdStartTrace.sinceStartMs()
        return mutex.withLock {
            _registry.value ?: snapshotStore?.read(config, filesDir)?.also { snapshot ->
                _registry.value = snapshot
            }
        }.also { resolved ->
            ColdStartTrace.markSnapshotRead(
                tookMs = ColdStartTrace.sinceStartMs() - startedAtMs,
                hit = resolved != null,
                notes = resolved?.notes?.size ?: 0
            )
        }
    }

    /**
     * Incrementally rescans the workspace, publishes the result to [registry], and asynchronously
     * persists a changed snapshot. A failed revalidation leaves the previously cached value intact
     * (stale-while-revalidate). Concurrent calls are serialized; the later one rescans against the
     * now-fresh registry, so it remains an incremental (cheap) pass.
     */
    override suspend fun refresh(config: WorkspaceConfig, filesDir: File): Result<NoteRegistry> =
        refreshAffected(config, filesDir, emptySet())

    override suspend fun refreshAffected(
        config: WorkspaceConfig,
        filesDir: File,
        noteIds: Set<NoteId>
    ): Result<NoteRegistry> = mutex.withLock {
        val startedAtMs = ColdStartTrace.sinceStartMs()
        val original = _registry.value
        val memoBase = if (noteIds.isEmpty()) {
            original
        } else {
            original?.let { NoteRegistry(it.notes.filterNot { note -> note.id in noteIds }) }
        }
        val result = if (noteIds.isEmpty()) {
            repository.refresh(config, filesDir, memoBase)
        } else {
            repository.refreshFresh(config, filesDir, memoBase)
        }
        result.onSuccess { fresh ->
            _registry.value = fresh
            if (original == null || fresh != original) persist(config, filesDir, fresh)
            addCommitTimes(config, filesDir, fresh)
        }.also {
            ColdStartTrace.markRegistryRefresh(
                tookMs = ColdStartTrace.sinceStartMs() - startedAtMs,
                hadMemoBase = memoBase != null
            )
        }
    }

    private fun persist(config: WorkspaceConfig, filesDir: File, registry: NoteRegistry) {
        snapshotScope.launch {
            runCatching { snapshotStore?.save(config, filesDir, registry) }
        }
    }

    /** One lookup at a time; a waiting one starts from what the previous one found. */
    private fun addCommitTimes(config: WorkspaceConfig, filesDir: File, registry: NoteRegistry) {
        val lookup = commitTimes?.takeIf { it.isNeeded(registry) } ?: return
        snapshotScope.launch {
            datingMutex.withLock {
                val dated = lookup.dated(config, filesDir, _registry.value ?: return@launch)
                if (dated.isEmpty()) return@launch
                mutex.withLock {
                    val current = _registry.value ?: return@launch
                    val updated = NoteRegistry(
                        current.notes.map { note ->
                            dated[note.id]?.takeIf { it.isSameRevisionAs(note) }
                                ?.let {
                                    note.copy(committedAtEpochMillis = it.committedAtEpochMillis)
                                }
                                ?: note
                        }
                    )
                    if (updated != current) {
                        _registry.value = updated
                        persist(config, filesDir, updated)
                    }
                }
            }
        }
    }
}
