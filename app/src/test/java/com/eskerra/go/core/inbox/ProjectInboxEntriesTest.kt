package com.eskerra.go.core.inbox

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteSummary
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class ProjectInboxEntriesTest {

    private fun note(path: String, mtime: Long, snoozedUntil: Long = 0L) = NoteSummary(
        id = NoteId(path),
        title = path,
        snippet = "",
        isInbox = true,
        lastModifiedEpochMillis = mtime,
        snoozedUntilEpochMillis = snoozedUntil
    )

    private fun paths(entries: List<InboxEntry>) = entries.map { it.noteId.value }

    @Test
    fun ordersOldestFirstWithUnknownTimeOnTop() {
        val entries = ProjectInboxEntries.project(
            notes = listOf(
                note("Work/Inbox/new.md", 3),
                note("Work/Inbox/unknown.md", 0),
                note("Work/Inbox/old.md", 1)
            ),
            datedNotes = listOf(
                UnreadDatedNote("Journal", note("Work/Journal/2026-01-01.md", 2))
            ),
            hubFolder = "Work",
            nowEpochMillis = 10
        )

        assertEquals(
            listOf(
                "Work/Inbox/unknown.md",
                "Work/Inbox/old.md",
                "Work/Journal/2026-01-01.md",
                "Work/Inbox/new.md"
            ),
            paths(entries)
        )
    }

    @Test
    fun breaksTiesNumerically() {
        val entries = ProjectInboxEntries.project(
            notes = listOf("note10", "Note2", "note1").map { note("Inbox/$it.md", 5) },
            datedNotes = emptyList(),
            hubFolder = "",
            nowEpochMillis = 10
        )

        assertEquals(
            listOf("Inbox/note1.md", "Inbox/Note2.md", "Inbox/note10.md"),
            paths(entries)
        )
    }

    @Test
    fun leavesOutSnoozedNotesAndOtherHubs() {
        val entries = ProjectInboxEntries.project(
            notes = listOf(note("Inbox/later.md", 1, 20), note("Work/Inbox/other.md", 1)),
            datedNotes = emptyList(),
            hubFolder = "",
            nowEpochMillis = 10
        )

        assertEquals(emptyList<String>(), paths(entries))
    }

    @Test
    fun datedTitleAddsAgeOnlyNextToAnAbsoluteDate() {
        val today = LocalDate.of(2026, 3, 20)

        assertEquals("Log", DatedInboxTitle.of("Log", "2026-03-19", "Yesterday", today))
        assertEquals(
            "Log (last week)",
            DatedInboxTitle.of("Log", "2026-03-10", "2026-03-10", today)
        )
        assertEquals("Log (3 days ago)", DatedInboxTitle.of("Log", "2026-03-17", "\u2014", today))
    }
}
