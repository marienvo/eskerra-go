package com.eskerra.go.core.usecase

import com.eskerra.go.core.inbox.InboxEntry
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.InboxDoneRepository
import com.eskerra.go.core.repository.NoteContentCachePort
import com.eskerra.go.core.repository.NoteRegistryCachePort
import java.io.File

data class MarkDoneResult(
    /** Keys of the entries that are still open. */
    val failed: Set<String>,
    val changedNotes: List<NoteId>
)

/** Marks inbox rows done, one write per note, then refreshes the registry the list follows. */
class MarkInboxEntriesDone(
    private val repository: InboxDoneRepository,
    private val registryCache: NoteRegistryCachePort,
    private val contentCache: NoteContentCachePort? = null
) {
    suspend operator fun invoke(
        config: WorkspaceConfig,
        filesDir: File,
        entries: List<InboxEntry>
    ): MarkDoneResult {
        val failed = mutableSetOf<String>()
        val changed = mutableListOf<NoteId>()
        for (entry in entries.filterIsInstance<InboxEntry.DatedNote>()) {
            repository.markDone(config, filesDir, entry.note).fold(
                onSuccess = { changed += entry.noteId },
                onFailure = { failed += entry.key }
            )
        }
        changed.forEach { contentCache?.evict(it) }
        if (changed.isNotEmpty()) {
            registryCache.refreshAffected(config, filesDir, changed.toSet())
        }
        return MarkDoneResult(failed, changed)
    }
}
