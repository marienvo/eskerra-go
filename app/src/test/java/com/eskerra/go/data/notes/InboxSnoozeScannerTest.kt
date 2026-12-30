package com.eskerra.go.data.notes

import com.eskerra.go.core.model.GateFingerprint
import com.eskerra.go.core.model.NoteRegistry
import java.io.File
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class InboxSnoozeScannerTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun readsInboxMetadataAndReusesItOnLaterScans() {
        val root = temp.newFolder()
        File(root, "Inbox").mkdirs()
        File(root, "Inbox/note.md").writeText(
            "---\nsnoozed_until: \"2026-11-02T08:00:00Z\"\n---\n# Note\n"
        )
        val scanner = MarkdownNoteScanner()
        val first = scanner.scan(root).getOrThrow()
        val expected = Instant.parse("2026-11-02T08:00:00Z").toEpochMilli()
        assertEquals(expected, first.inboxSummaries.single().snoozedUntilEpochMillis)
        val fingerprint = GateFingerprint("test")
        val snapshot = NoteRegistrySnapshotCodec.encode(fingerprint, 0L, first)
        val restored = NoteRegistrySnapshotCodec.decode(snapshot, fingerprint)
        assertEquals(
            first.inboxSummaries.single().inboxContentSha256,
            restored.inboxSummaries.single().inboxContentSha256
        )
        val second = scanner.scan(root, restored).getOrThrow()
        assertEquals(expected, second.inboxSummaries.single().snoozedUntilEpochMillis)
    }

    @Test
    fun readsDatedNotesAlsoWhenAnOlderSnapshotKnowsThemUnchanged() {
        val root = temp.newFolder()
        File(root, "Flow/Work").mkdirs()
        val markdown = "---\nsnoozed_until: \"2026-11-02T08:00:00Z\"\n---\n# Note\n"
        File(root, "Flow/Work/2026-11-01.md").writeText(markdown)
        File(root, "Flow/Work/plan.md").writeText(markdown)
        val scanner = MarkdownNoteScanner()
        val expected = Instant.parse("2026-11-02T08:00:00Z").toEpochMilli()
        val first = scanner.scan(root).getOrThrow()
        val snoozes = first.notes.associate { it.id.value to it.snoozedUntilEpochMillis }
        assertEquals(
            mapOf("Flow/Work/2026-11-01.md" to expected, "Flow/Work/plan.md" to 0L),
            snoozes
        )
        val older = NoteRegistry(
            first.notes.map { it.copy(snoozedUntilEpochMillis = 0L, inboxContentSha256 = null) }
        )
        assertEquals(first, scanner.scan(root, older).getOrThrow())
    }
}
