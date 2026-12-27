package com.eskerra.go.core.usecase

import com.eskerra.go.core.markdown.PreparedMarkdown
import com.eskerra.go.core.model.NoteContentError
import com.eskerra.go.core.model.NoteContentException
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteIndexError
import com.eskerra.go.core.model.NoteIndexException
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.NoteContentRepository
import com.eskerra.go.core.repository.NoteRegistryCachePort
import com.eskerra.go.core.repository.NoteflowRepository
import com.eskerra.go.core.repository.ParsedMarkdownCachePort
import com.eskerra.go.core.todayhub.NoteflowConfig
import com.eskerra.go.core.todayhub.NoteflowDatedNotes
import com.eskerra.go.core.todayhub.TodayHubData
import com.eskerra.go.core.todayhub.TodayHubDatedLink
import com.eskerra.go.core.todayhub.TodayHubDiscovery
import com.eskerra.go.core.todayhub.TodayHubRef
import com.eskerra.go.core.todayhub.TodayHubSnapshot
import java.io.File
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn

/**
 * Loads a Studio .flow and resolves its current dated-folder links. The intro is parsed into
 * [parsedMarkdownCache] before a result returns, so the screen can paint it in its first frame.
 */
class LoadTodayHub(
    private val registryCache: NoteRegistryCachePort,
    private val contentRepository: NoteContentRepository,
    private val noteflowRepository: NoteflowRepository,
    private val today: () -> LocalDate = { Clock.System.todayIn(TimeZone.currentSystemDefault()) },
    private val parsedMarkdownCache: ParsedMarkdownCachePort? = null
) {
    private data class Discovered(
        val config: WorkspaceConfig,
        val filesDir: File,
        val flows: List<NoteflowConfig>
    )

    @Volatile
    private var lastDiscovered: Discovered? = null

    /**
     * [hubId] built from the in-memory registry and the last discovered flows, without waiting for
     * a scan. Null when there is no registry yet or no such hub. May be stale: follow it with a full
     * load. During a sync files can already be gone, so a dated note that cannot be read is left out.
     */
    suspend fun cached(config: WorkspaceConfig, filesDir: File, hubId: NoteId): TodayHubData? {
        val registry = registryCache.registry.value ?: return null
        // Right after a start the first full load is still scanning; only find the flows then.
        val flows = lastDiscovered
            ?.takeIf { it.config == config && it.filesDir == filesDir }?.flows
            ?: discover(config, filesDir).getOrNull() ?: return null
        val active = flows.firstOrNull { it.id == hubId } ?: return null
        return resolve(config, filesDir, registry, flows, active, skipUnreadable = true).getOrNull()
    }

    /** The flows of the last discovery, or of one now; empty when that fails. */
    suspend fun markers(config: WorkspaceConfig, filesDir: File): List<NoteId> {
        val flows = lastDiscovered
            ?.takeIf { it.config == config && it.filesDir == filesDir }?.flows
            ?: discover(config, filesDir).getOrNull().orEmpty()
        return flows.map { it.id }
    }

    suspend fun currentRegistry(config: WorkspaceConfig, filesDir: File): NoteRegistry? =
        registryCache.current(config, filesDir)

    /** [markdown] as the screen draws it. Without a cache, as in tests, there is nothing to draw. */
    suspend fun parsed(markdown: String): PreparedMarkdown =
        parsedMarkdownCache?.get(markdown) ?: PreparedMarkdown(emptyList())

    /** Parses everything [snapshot] shows, so it paints complete in its first frame. */
    suspend fun prepare(snapshot: TodayHubSnapshot) {
        (listOf(snapshot.introMarkdown) + snapshot.row?.columns.orEmpty())
            .filter { it.isNotBlank() }
            .forEach { parsedMarkdownCache?.warm(it) }
    }

    suspend operator fun invoke(
        config: WorkspaceConfig,
        filesDir: File,
        preferredHubId: NoteId?
    ): Result<TodayHubData?> {
        val registry = registryCache.refresh(config, filesDir).getOrElse {
            val error = when ((it as? NoteIndexException)?.error) {
                is NoteIndexError.InvalidWorkspacePath -> NoteContentError.InvalidWorkspacePath
                is NoteIndexError.WorkspaceMissing -> NoteContentError.WorkspaceMissing
                else -> NoteContentError.ReadFailed(it.message)
            }
            return Result.failure(NoteContentException(error))
        }
        val flows = discover(config, filesDir).getOrElse {
            return Result.failure(NoteContentException(NoteContentError.ReadFailed(it.message)))
        }
        if (flows.isEmpty()) return Result.success(null)
        val preferredDirectory = preferredHubId?.let { TodayHubDiscovery.directoryOf(it.value) }
        val active = flows.firstOrNull { it.id == preferredHubId }
            ?: flows.firstOrNull {
                TodayHubDiscovery.directoryOf(it.id.value) == preferredDirectory
            }
            ?: flows.first()
        return resolve(config, filesDir, registry, flows, active)
    }

    private suspend fun discover(
        config: WorkspaceConfig,
        filesDir: File
    ): Result<List<NoteflowConfig>> = noteflowRepository.discover(config, filesDir)
        .onSuccess { lastDiscovered = Discovered(config, filesDir, it) }

    private suspend fun resolve(
        config: WorkspaceConfig,
        filesDir: File,
        registry: NoteRegistry,
        flows: List<NoteflowConfig>,
        active: NoteflowConfig,
        skipUnreadable: Boolean = false
    ): Result<TodayHubData> {
        val links = datedLinks(config, filesDir, registry, active.id, skipUnreadable).getOrElse {
            return Result.failure(it)
        }
        val intro = active.links.joinToString(" ")
        if (intro.isNotBlank()) parsedMarkdownCache?.warm(intro)
        return Result.success(
            TodayHubData(
                hubs = flows.map { flow ->
                    TodayHubRef(
                        flow.id,
                        flow.title.ifBlank {
                            TodayHubDiscovery.folderLabel(flow.id.value)
                        }
                    )
                },
                activeHubId = active.id,
                settings = active.settings,
                introMarkdown = intro,
                availableWeekStems = TodayHubDiscovery.availableWeekStems(
                    active.id.value,
                    registry
                ),
                registry = registry,
                datedLinks = links
            )
        )
    }

    suspend fun datedLinks(
        config: WorkspaceConfig,
        filesDir: File,
        registry: NoteRegistry,
        marker: NoteId,
        skipUnreadable: Boolean = false
    ): Result<List<TodayHubDatedLink>> {
        val links = mutableListOf<TodayHubDatedLink>()
        for (target in NoteflowDatedNotes.select(registry, marker, today())) {
            val loaded = contentRepository.load(config, filesDir, target.noteId)
            if (skipUnreadable && loaded.isFailure) continue
            val content = loaded.getOrElse { return Result.failure(it) }
            links += TodayHubDatedLink(
                target.folder,
                target.noteId,
                NoteflowDatedNotes.isIncomplete(content.markdown)
            )
        }
        return Result.success(links)
    }
}
