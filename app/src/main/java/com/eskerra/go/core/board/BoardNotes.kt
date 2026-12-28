package com.eskerra.go.core.board

import com.eskerra.go.core.inbox.NaturalOrder
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.todayhub.TodayHubDiscovery

/** Which notes a Board shows, and in what order. */
object BoardNotes {

    /** Folders that hold notes and so may be a Board. The vault root never is one. */
    fun candidateDirectories(registry: NoteRegistry): Set<String> =
        registry.notes.mapTo(sortedSetOf()) { TodayHubDiscovery.directoryOf(it.id.value) }
            .apply { remove("") }

    /** Only the `.md` notes directly in [directory]; subfolders do not count. */
    fun membersOf(registry: NoteRegistry, directory: String): List<NoteSummary> =
        registry.notes.filter {
            TodayHubDiscovery.directoryOf(it.id.value) == directory &&
                it.fileName.endsWith(".md", ignoreCase = true)
        }

    /**
     * What the stored [order] does not list comes first, last changed on top, so that a new note is
     * in sight. Studio puts those last.
     */
    fun arrange(notes: List<BoardNote>, order: BoardOrder): List<BoardNote> {
        val listed = order.stems.toSet()
        val (placed, others) = notes.partition { it.stem in listed }
        return others.sortedWith(lastChangedFirst) +
            BoardConfig.arrange(placed, order.stems, BoardNote::stem)
    }

    /** [recent] in its order, without the notes that are gone. */
    fun recent(notes: List<BoardNote>, recent: List<NoteId>): List<BoardNote> {
        val byId = notes.associateBy { it.id }
        return recent.mapNotNull(byId::get)
    }

    private val lastChangedFirst = compareByDescending<BoardNote> {
        it.changedAtEpochMillis ?: it.summary.changedAtEpochMillis
    }.thenBy(NaturalOrder) { it.stem }
}
