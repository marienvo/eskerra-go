package com.eskerra.go.core.inbox

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.NoteToken
import org.junit.Assert.assertEquals
import org.junit.Test

class InboxPreviewTest {

    @Test
    fun `newest notes come first`() {
        assertEquals(
            listOf("d", "c", "b"),
            preview(note("a", 1), note("b", 2), note("c", 3), note("d", 4))
        )
    }

    @Test
    fun `reminders lead, the latest due first, and leave a place for the rest`() {
        assertEquals(
            listOf("r3", "r2", "new"),
            preview(reminder("r1", 1), reminder("r2", 2), reminder("r3", 3), note("new", 9))
        )
    }

    @Test
    fun `reminders take every place when there is nothing else`() {
        assertEquals(
            listOf("r3", "r2", "r1"),
            preview(reminder("r1", 1), reminder("r2", 2), reminder("r3", 3), reminder("r0", 0))
        )
    }

    @Test
    fun `actions and rows without a time come after the dated ones`() {
        assertEquals(
            listOf("dated", "note", "action"),
            preview(action("action"), note("undated", null), note("note", 1), dated("dated", 2))
        )
    }

    @Test
    fun `fewer rows than places are all shown`() {
        assertEquals(emptyList<String>(), preview())
        assertEquals(listOf("a", "action"), preview(action("action"), note("a", 1)))
    }

    private fun preview(vararg entries: InboxEntry) =
        InboxPreview.of(entries.toList()).map { it.noteId.value }

    private fun summary(name: String, millis: Long?) =
        NoteSummary(NoteId(name), name, "", isInbox = true, lastModifiedEpochMillis = millis ?: 0L)

    private fun note(name: String, millis: Long?) = InboxEntry.Note(summary(name, millis))

    private fun dated(name: String, millis: Long) =
        InboxEntry.DatedNote(summary(name, millis), "Daily")

    private fun reminder(name: String, due: Long) = token(name, NoteToken.Kind.REMINDER, due)

    private fun action(name: String) = token(name, NoteToken.Kind.ACTION, null)

    private fun token(name: String, kind: NoteToken.Kind, millis: Long?) = InboxEntry.Token(
        NoteId(name),
        NoteToken(kind, "", "2026-12-27", "", name, 0, 0, name),
        millis
    )
}
