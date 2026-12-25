package com.eskerra.go.core.inbox

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.NoteToken
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class NoteTokensTest {

    private val zone = ZoneId.of("Europe/Amsterdam")
    private val now = ZonedDateTime.of(2026, 9, 10, 12, 0, 0, 0, zone).toInstant().toEpochMilli()

    private fun displays(markdown: String) = NoteTokens.scan(markdown).map { it.display }

    @Test
    fun readsActionLinesLikeStudio() {
        val markdown = "- [ ] Buy milk @[work]2026-09-07_1300\r\n" +
            "```\n@[work]2026-09-07_1100\n```\n" +
            "@~~[work]2026-09-07_1200~~ done\n" +
            "not@[work]2026-09-07_1200 and @[a--b]2026-09-07_1200 and @[work]2026-09-07_12000"

        assertEquals(listOf("Buy milk"), displays(markdown))
    }

    @Test
    fun numbersRepeatedTokens() {
        val tokens = NoteTokens.scan("a @[w]2026-09-07_1300\nb @[w]2026-09-07_1300")

        assertEquals(listOf(0, 1), tokens.map { it.ordinal })
    }

    @Test
    fun readsLiveRemindersOnly() {
        assertEquals(listOf("call"), displays("> call @2026-09-07\n@~~2026-09-07~~ old"))
    }

    @Test
    fun derivesTheWorkspaceSlug() {
        assertEquals("my-work-2", NoteTokens.workspaceSlug("  My Work (2) "))
        assertEquals(null, NoteTokens.workspaceSlug("--"))
    }

    @Test
    fun scopesActionsBySlugAndRemindersByNoteflow() {
        fun note(path: String, markdown: String) = NoteSummary(
            id = NoteId(path),
            title = path,
            snippet = "",
            isInbox = false,
            tokens = NoteTokens.scan(markdown)
        )
        val notes = listOf(
            note("general.md", "general @2026-09-01\nlater @2026-09-11"),
            note("Work/plan.md", "work @2026-09-01"),
            note("Home/plan.md", "home @2026-09-01\nfor work @[work]2026-09-02_0900")
        )
        val scope = InboxScope("Work", noteflowFolders = listOf("Work", "Home"))

        val entries = ProjectInboxEntries.project(notes, scope, now, zone)

        assertEquals(
            listOf("general", "work", "for work"),
            entries.map { (it as InboxEntry.Token).token.display }
        )
        val unknown = ProjectInboxEntries.project(notes, InboxScope("Work"), now, zone)
        assertEquals(
            listOf(NoteToken.Kind.ACTION),
            unknown.map { (it as InboxEntry.Token).token.kind }
        )
        assertEquals(
            ZonedDateTime.of(2026, 9, 11, 9, 0, 0, 0, zone).toInstant().toEpochMilli(),
            ProjectInboxEntries.nextChange(notes, now, zone)
        )
    }
}
