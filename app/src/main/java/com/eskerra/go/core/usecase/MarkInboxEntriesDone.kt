package com.eskerra.go.core.usecase

import com.eskerra.go.core.inbox.InboxEntry
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.InboxDoneRepository
import com.eskerra.go.core.repository.NoteContentCachePort
import com.eskerra.go.core.repository.NoteDoneRequest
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
        val listed = registryCache.registry.value?.notes.orEmpty().associateBy { it.id }
        val markable = entries.filterNot { it is InboxEntry.Note }
        for ((noteId, rows) in markable.groupBy { it.noteId }) {
            val tokens = rows.filterIsInstance<InboxEntry.Token>()
            val request = NoteDoneRequest(
                noteId = noteId,
                dated = rows.filterIsInstance<InboxEntry.DatedNote>().firstOrNull()?.note,
                tokens = tokens.map { it.token },
                // Its ordinals only mean something for the revision that holds these tokens.
                listed = listed[noteId]?.takeIf { note ->
                    tokens.all { it.token in note.tokens }
                }
            )
            repository.markDone(config, filesDir, request).fold(
                onSuccess = { unresolved ->
                    changed += noteId
                    failed += tokens.filter { it.token in unresolved }.map { it.key }
                },
                onFailure = { failed += rows.map { it.key } }
            )
        }
        changed.forEach { contentCache?.evict(it) }
        if (changed.isNotEmpty()) {
            registryCache.refreshAffected(config, filesDir, changed.toSet())
        }
        return MarkDoneResult(failed, changed)
    }
}
