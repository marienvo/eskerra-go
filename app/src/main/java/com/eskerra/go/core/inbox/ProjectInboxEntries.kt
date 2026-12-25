package com.eskerra.go.core.inbox

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteSummary

/** A dated-folder note that still waits to be read. */
data class UnreadDatedNote(val folder: String, val note: NoteSummary)

/** One row of the inbox. The sort fields are known before first paint, so rows never move. */
sealed interface InboxEntry {
    val noteId: NoteId
    val sortMillis: Long?
    val sortTitle: String

    /** Position within a note, for rows that share a time, title and path. */
    val ordinal: Int get() = 0

    data class Note(val note: NoteSummary) : InboxEntry {
        override val noteId get() = note.id
        override val sortMillis get() = note.lastModifiedEpochMillis.takeIf { it > 0L }
        override val sortTitle get() = note.fileName
    }

    data class DatedNote(val note: NoteSummary, val folder: String) : InboxEntry {
        override val noteId get() = note.id
        override val sortMillis get() = note.lastModifiedEpochMillis.takeIf { it > 0L }
        override val sortTitle get() = note.fileName
    }
}

/** The single definition of what is in an inbox. Mirrors Studio's `projectInboxEntries.ts`. */
object ProjectInboxEntries {

    private val order = Comparator<InboxEntry> { a, b ->
        compareValues(a.sortMillis, b.sortMillis)
            .orElse { NaturalOrder.compare(a.sortTitle, b.sortTitle) }
            .orElse { NaturalOrder.compare(a.noteId.value, b.noteId.value) }
            .orElse { a.ordinal.compareTo(b.ordinal) }
    }

    fun project(
        notes: List<NoteSummary>,
        datedNotes: List<UnreadDatedNote>,
        hubFolder: String,
        nowEpochMillis: Long
    ): List<InboxEntry> {
        val inbox = notes.filter {
            InboxNotePath.inboxHubFolderOf(it.id.value) == hubFolder &&
                it.snoozedUntilEpochMillis <= nowEpochMillis
        }.map { InboxEntry.Note(it) }
        val dated = datedNotes.map { InboxEntry.DatedNote(it.note, it.folder) }
        return (inbox + dated).sortedWith(order)
    }

    private inline fun Int.orElse(next: () -> Int): Int = if (this != 0) this else next()
}
