package com.eskerra.go.core.todayhub

import com.eskerra.go.core.inbox.InboxNotePath
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.vault.VaultVisibility
import kotlinx.datetime.LocalDate

/** Selects the same dated-folder targets as the Studio Noteflow header. */
object NoteflowDatedNotes {
    data class Target(val folder: String, val noteId: NoteId)
    data class Neighbours(val previous: NoteId?, val next: NoteId?, val date: LocalDate)

    /** The marker whose dated folders or inbox hold [noteId], judged by its path alone. */
    fun owningMarker(markers: List<NoteId>, noteId: NoteId): NoteId? =
        markers.firstOrNull { datedIn(it, noteId) != null || isInInboxOf(it, noteId) }

    /**
     * Whether [path] has the shape of a dated note: `<folder>/YYYY-MM-DD.md`. A week beside a
     * `.flow` has that shape too; only a marker tells them apart.
     */
    fun hasDatedPath(path: String): Boolean {
        val folder = TodayHubDiscovery.directoryOf(path).substringAfterLast('/')
        val name = path.substringAfterLast('/')
        return folder.isNotEmpty() &&
            folder != "Inbox" &&
            name.endsWith(".md") &&
            TodayHubWeeks.parseRowStem(name.removeSuffix(".md")) != null
    }

    private fun isInInboxOf(marker: NoteId, noteId: NoteId): Boolean =
        InboxNotePath.isInboxRelativePath(noteId.value) &&
            InboxNotePath.inboxHubFolderOf(noteId.value) ==
            TodayHubDiscovery.directoryOf(marker.value)

    private fun datedIn(marker: NoteId, noteId: NoteId): LocalDate? {
        val folderPath = TodayHubDiscovery.directoryOf(noteId.value)
        val folder = folderPath.substringAfterLast('/')
        if (TodayHubDiscovery.directoryOf(
                folderPath
            ) != TodayHubDiscovery.directoryOf(marker.value) ||
            folder == "Inbox" ||
            VaultVisibility.isExcludedDirectorySegment(folder)
        ) {
            return null
        }
        val name = noteId.value.substringAfterLast('/')
        if (!name.endsWith(".md")) return null
        return TodayHubWeeks.parseRowStem(name.removeSuffix(".md"))
    }

    fun neighbours(registry: NoteRegistry, marker: NoteId, current: NoteId): Neighbours? {
        val date = datedIn(marker, current) ?: return null
        val folderPath = TodayHubDiscovery.directoryOf(current.value)
        val siblings = registry.notes.mapNotNull { note ->
            if (TodayHubDiscovery.directoryOf(note.id.value) != folderPath) return@mapNotNull null
            val file = note.id.value.substringAfterLast('/')
            if (!file.endsWith(".md")) return@mapNotNull null
            val siblingDate = TodayHubWeeks.parseRowStem(file.removeSuffix(".md"))
                ?: return@mapNotNull null
            siblingDate to note.id
        }.sortedBy { it.first }
        if (siblings.none { it.second == current }) return null
        return Neighbours(
            previous = siblings.lastOrNull { it.first < date }?.second,
            next = siblings.firstOrNull { it.first > date }?.second,
            date = date
        )
    }

    fun select(registry: NoteRegistry, marker: NoteId, today: LocalDate): List<Target> =
        all(registry, marker).groupBy { it.folder }.toSortedMap().map { (folder, notes) ->
            val selected = notes.lastOrNull {
                TodayHubWeeks.parseRowStem(
                    it.noteId.value.substringAfterLast('/').removeSuffix(".md")
                )!! <= today
            } ?: notes.first()
            Target(folder, selected.noteId)
        }

    fun all(registry: NoteRegistry, marker: NoteId): List<Target> {
        val hubDir = TodayHubDiscovery.directoryOf(marker.value)
        return registry.notes.mapNotNull { note ->
            val folderPath = TodayHubDiscovery.directoryOf(note.id.value)
            if (TodayHubDiscovery.directoryOf(folderPath) != hubDir) return@mapNotNull null
            val folder = folderPath.substringAfterLast('/')
            if (folder == "Inbox" || VaultVisibility.isExcludedDirectorySegment(folder)) {
                return@mapNotNull null
            }
            val name = note.id.value.substringAfterLast('/')
            if (!name.endsWith(".md")) return@mapNotNull null
            val date = TodayHubWeeks.parseRowStem(name.removeSuffix(".md"))
                ?: return@mapNotNull null
            Triple(folder, date, note.id)
        }.sortedWith(compareBy({ it.first }, { it.second })).map {
            Target(it.first, it.third)
        }
    }

    fun isIncomplete(markdown: String): Boolean = !DatedNoteReadStatus.isRead(markdown)
}
