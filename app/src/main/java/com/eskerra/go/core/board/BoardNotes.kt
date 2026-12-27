package com.eskerra.go.core.board

import com.eskerra.go.core.inbox.NaturalOrder
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.todayhub.TodayHubDiscovery

enum class BoardSort { CUSTOM, TITLE, MODIFIED }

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

    fun filter(notes: List<BoardNote>, query: String): List<BoardNote> {
        val needle = query.trim()
        if (needle.isEmpty()) return notes
        return notes.filter { note ->
            listOf(note.stem, note.summary.title, note.summary.snippet)
                .any { it.contains(needle, ignoreCase = true) }
        }
    }

    /** Without a stored order, [BoardSort.CUSTOM] is the title order. */
    fun sort(notes: List<BoardNote>, sort: BoardSort, order: BoardOrder): List<BoardNote> = when {
        sort == BoardSort.MODIFIED -> notes.sortedWith(
            compareByDescending<BoardNote> {
                it.changedAtEpochMillis ?: it.summary.changedAtEpochMillis
            }.thenBy(NaturalOrder) { it.stem }
        )
        sort == BoardSort.CUSTOM && order.stems.isNotEmpty() ->
            BoardConfig.arrange(notes, order.stems, BoardNote::stem)
        else -> notes.sortedWith(
            compareBy<BoardNote, String>(NaturalOrder) { it.summary.title }
                .thenBy { it.id.value }
        )
    }
}
