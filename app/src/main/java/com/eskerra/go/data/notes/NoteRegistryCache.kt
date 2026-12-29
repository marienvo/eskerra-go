package com.eskerra.go.data.notes

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.model.NoteSummary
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

    /** Guards publication, so a patch never waits for the scan that holds [mutex]. */
    private val publishLock = Any()
    private val patches = mutableMapOf<NoteId, Patch>()
    private var patchSequence = 0L

    /** The repository [registry] is about; nothing of another one may end up in it. */
    private var owner: String? = null

    private class Patch(val sequence: Long, val summary: NoteSummary?)

    /** Shared in-memory registry; `null` until the first successful [current] or [refresh]. */
    override val registry: StateFlow<NoteRegistry?> = _registry.asStateFlow()

    /** Makes [config] the repository this cache holds, and forgets the previous one at once. */
    fun activate(config: WorkspaceConfig) = synchronized(publishLock) {
        if (owner != config.relativePath) {
            owner = config.relativePath
            patches.clear()
            _registry.value = null
        }
    }

    /** Whether this cache holds [config]. The first repository asked for takes an unused cache. */
    private fun owns(config: WorkspaceConfig): Boolean = synchronized(publishLock) {
        if (owner == null) owner = config.relativePath
        owner == config.relativePath
    }

    /** What is cached for [config], judged in one step so a switch cannot come in between. */
    private fun held(config: WorkspaceConfig): NoteRegistry? =
        synchronized(publishLock) { _registry.value.takeIf { owns(config) } }

    private fun publish(config: WorkspaceConfig, registry: NoteRegistry) =
        synchronized(publishLock) { if (owns(config)) _registry.value = registry }

    /**
     * Returns the cached registry without scanning: in-memory → persisted snapshot → `null`.
     * A persisted snapshot is promoted into memory so later reads hit the lock-free fast path.
     */
    override suspend fun current(config: WorkspaceConfig, filesDir: File): NoteRegistry? {
        if (!owns(config)) return snapshotStore?.read(config, filesDir)
        held(config)?.let { return it }
        val startedAtMs = ColdStartTrace.sinceStartMs()
        return mutex.withLock {
            held(config) ?: snapshotStore?.read(config, filesDir)?.also { snapshot ->
                publish(config, snapshot)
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

    override suspend fun patch(
        config: WorkspaceConfig,
        filesDir: File,
        noteIds: Set<NoteId>
    ): Result<NoteRegistry> {
        val cached = held(config) ?: return refresh(config, filesDir)
        val previous = cached.notes.associateBy { it.id }
        val read = noteIds.map { id ->
            id to repository.summarize(config, filesDir, id, previous[id]).getOrElse {
                return refreshAffected(config, filesDir, noteIds)
            }
        }
        val patched = synchronized(publishLock) {
            if (!owns(config)) return@synchronized null
            read.forEach { (id, summary) -> patches[id] = Patch(++patchSequence, summary) }
            val current = _registry.value ?: cached
            current.with(read.toMap()).also { _registry.value = it }
        } ?: return Result.success(cached.with(read.toMap()))
        persist(config, filesDir, patched)
        addCommitTimes(config, filesDir, patched)
        return Result.success(patched)
    }

    private fun NoteRegistry.with(changes: Map<NoteId, NoteSummary?>): NoteRegistry =
        NoteRegistry.fromNotes(
            notes.filterNot { it.id in changes } + changes.values.filterNotNull()
        )

    /** Publishes a scan, keeping the patches that landed after it began. */
    private fun publishScan(
        config: WorkspaceConfig,
        scanned: NoteRegistry,
        startSequence: Long
    ): NoteRegistry = synchronized(publishLock) {
        if (!owns(config)) return@synchronized scanned
        patches.entries.removeAll { it.value.sequence <= startSequence }
        val merged = if (patches.isEmpty()) {
            scanned
        } else {
            scanned.with(patches.mapValues { it.value.summary })
        }
        merged.also { _registry.value = it }
    }

    override suspend fun refreshAffected(
        config: WorkspaceConfig,
        filesDir: File,
        noteIds: Set<NoteId>
    ): Result<NoteRegistry> = mutex.withLock {
        // Only read by whoever asked for it: another repository is on display.
        if (!owns(config)) return@withLock repository.refresh(config, filesDir, null)
        val startedAtMs = ColdStartTrace.sinceStartMs()
        val original = held(config)
        val memoBase = if (noteIds.isEmpty()) {
            original
        } else {
            original?.let { NoteRegistry(it.notes.filterNot { note -> note.id in noteIds }) }
        }
        val startSequence: Long
        val needsOwnScan: Boolean
        synchronized(publishLock) {
            startSequence = patchSequence
            // A scan that was already running may predate a patched note.
            needsOwnScan = noteIds.isNotEmpty() || patches.isNotEmpty()
        }
        val result = if (needsOwnScan) {
            repository.refreshFresh(config, filesDir, memoBase)
        } else {
            repository.refresh(config, filesDir, memoBase)
        }.map { publishScan(config, it, startSequence) }
        result.onSuccess { fresh ->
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
        if (!owns(config)) return
        snapshotScope.launch {
            runCatching { snapshotStore?.save(config, filesDir, registry) }
        }
    }

    /** One lookup at a time; a waiting one starts from what the previous one found. */
    private fun addCommitTimes(config: WorkspaceConfig, filesDir: File, registry: NoteRegistry) {
        val lookup = commitTimes?.takeIf { owns(config) && it.isNeeded(registry) } ?: return
        snapshotScope.launch {
            datingMutex.withLock {
                val dated = lookup.dated(config, filesDir, held(config) ?: return@launch)
                if (dated.isEmpty()) return@launch
                mutex.withLock {
                    val updated = synchronized(publishLock) {
                        if (!owns(config)) return@launch
                        val current = _registry.value ?: return@launch
                        NoteRegistry(
                            current.notes.map { note ->
                                dated[note.id]?.takeIf { it.isSameRevisionAs(note) }
                                    ?.let {
                                        note.copy(
                                            committedAtEpochMillis = it.committedAtEpochMillis
                                        )
                                    }
                                    ?: note
                            }
                        ).takeIf { it != current }?.also { _registry.value = it }
                    }
                    if (updated != null) persist(config, filesDir, updated)
                }
            }
        }
    }
}
