package com.eskerra.go.feature.inbox

import com.eskerra.go.core.inbox.InboxEntry
import com.eskerra.go.core.model.NoteId

/**
 * What is selected among the rows on screen. A selected row that left the list does not count, so
 * it cannot keep the selection mode open. Inbox notes are moved and deleted, the
 * other rows are marked done, so a selection holds only one of the two.
 */
internal class InboxSelection(
    shown: List<InboxEntry>,
    private val noteIds: Set<NoteId>,
    private val doneKeys: Set<String>
) {
    private val selected = shown.filter(::isSelected)

    val count: Int get() = selected.size
    val isActive: Boolean get() = selected.isNotEmpty()

    /** True for inbox notes (move, snooze, delete), false for the rows that are marked done. */
    val holdsNotes: Boolean get() = selected.firstOrNull() is InboxEntry.Note

    /** Every kind but an action or reminder, which is a line and not a note, can be snoozed. */
    val canSnooze: Boolean get() = isActive && selected.none { it is InboxEntry.Token }

    fun isSelected(entry: InboxEntry): Boolean = if (entry is InboxEntry.Note) {
        entry.noteId in noteIds
    } else {
        entry.key in doneKeys
    }

    fun canSelect(entry: InboxEntry): Boolean =
        !isActive || (entry is InboxEntry.Note) == holdsNotes
}
