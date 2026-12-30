package com.eskerra.go.feature.inbox

import com.eskerra.go.core.inbox.InboxEntry
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.NoteToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InboxSelectionTest {

    private val note = InboxEntry.Note(note("Inbox/a.md"))
    private val other = InboxEntry.Note(note("Inbox/b.md"))
    private val action = InboxEntry.DatedNote(note("Diary/2026-01-01.md"), "Diary")
    private val shown = listOf(note, other, action)

    @Test
    fun nothingSelected_allowsEveryRow() {
        val selection = InboxSelection(shown, emptySet(), emptySet())

        assertFalse(selection.isActive)
        assertTrue(shown.all(selection::canSelect))
    }

    @Test
    fun selectedNote_blocksTheOtherKind() {
        val selection = InboxSelection(shown, setOf(note.noteId), emptySet())

        assertEquals(1, selection.count)
        assertTrue(selection.holdsNotes)
        assertTrue(selection.canSelect(other))
        assertFalse(selection.canSelect(action))
    }

    @Test
    fun selectedDoneRow_blocksNotes() {
        val selection = InboxSelection(shown, emptySet(), setOf(action.key))

        assertFalse(selection.holdsNotes)
        assertTrue(selection.isSelected(action))
        assertFalse(selection.canSelect(note))
    }

    @Test
    fun notesAndDatedNotesCanBeSnoozedButNoLines() {
        val token = NoteToken(
            kind = NoteToken.Kind.ACTION,
            slug = "a",
            stamp = "2026-01-01_0900",
            text = "@[a]2026-01-01_0900",
            anchor = "",
            ordinal = 0,
            position = 0,
            display = "Plan"
        )
        val line = InboxEntry.Token(NoteId("Plan.md"), token, 1L)
        val rows = shown + line

        assertTrue(InboxSelection(rows, setOf(note.noteId), emptySet()).canSnooze)
        assertTrue(InboxSelection(rows, emptySet(), setOf(action.key)).canSnooze)
        assertFalse(InboxSelection(rows, emptySet(), setOf(action.key, line.key)).canSnooze)
        assertFalse(InboxSelection(rows, emptySet(), emptySet()).canSnooze)
    }

    @Test
    fun selectedRowThatLeftTheList_doesNotCount() {
        val selection = InboxSelection(listOf(other), setOf(NoteId("Inbox/a.md")), emptySet())

        assertFalse(selection.isActive)
        assertTrue(selection.canSelect(other))
    }

    private fun note(path: String) =
        NoteSummary(id = NoteId(path), title = path, snippet = "", isInbox = true)
}
