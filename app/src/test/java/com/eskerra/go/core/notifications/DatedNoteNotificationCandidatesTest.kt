package com.eskerra.go.core.notifications

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.model.NoteSummary
import java.time.Instant
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DatedNoteNotificationCandidatesTest {
    @Test
    fun registersEveryNewNoteInTheSameFolder() {
        val first = NoteId("Flow/Work/2026-10-31.md")
        val second = NoteId("Flow/Work/2026-11-01.md")
        val registry = NoteRegistry.fromNotes(
            listOf(first, second).map { NoteSummary(it, "", "", false) }
        )
        val actual = DatedNoteNotificationCandidates.select(
            registry,
            listOf(NoteId("Flow/.flow")),
            LocalDate(2026, 11, 1),
            mapOf(first to "# First", second to "# Second")
        )
        assertEquals(listOf(first.value, second.value), actual.map { it.noteId })
        assertEquals(setOf(0L), actual.map { it.dueAtEpochMillis }.toSet())
    }

    @Test
    fun excludesFutureAndCompletedDatedNotes() {
        val current = NoteId("Flow/Work/2026-11-01.md")
        val future = NoteId("Flow/Home/2026-11-02.md")
        val completed = NoteId("Flow/Done/2026-11-01.md")
        val registry = NoteRegistry.fromNotes(
            listOf(current, future, completed).map {
                NoteSummary(it, "", "", false)
            }
        )
        val content = mapOf(current to "# Work", future to "# Home", completed to "# ✅ Done")
        val actual = DatedNoteNotificationCandidates.select(
            registry,
            listOf(NoteId("Flow/.flow")),
            LocalDate(2026, 11, 1),
            content
        )
        assertEquals(
            listOf(current.value),
            actual.filter {
                it.dueAtEpochMillis == 0L
            }.map { it.noteId }
        )
        assertEquals(
            Long.MAX_VALUE,
            actual.single {
                it.noteId == completed.value
            }.dueAtEpochMillis
        )
        assertEquals(
            NotificationEventType.FUTURE_DATED_NOTE,
            actual.single { it.noteId == future.value }.type
        )
    }

    @Test
    fun carriesFrontmatterMessageAndBodyFallback() {
        val first = NoteId("Flow/Work/2026-11-01.md")
        val second = NoteId("Flow/Home/2026-11-01.md")
        val registry = NoteRegistry.fromNotes(
            listOf(first, second).map { NoteSummary(it, "", "", false) }
        )
        val actual = DatedNoteNotificationCandidates.select(
            registry,
            listOf(NoteId("Flow/.flow")),
            LocalDate(2026, 11, 1),
            mapOf(
                first to "---\nnotification: Focus today\n---\n# Work",
                second to "---\nnotification: false\n---\n# Home"
            )
        )
        assertEquals(
            mapOf(first.value to "Focus today", second.value to "Home"),
            actual.associate { it.noteId to it.message }
        )
    }

    @Test
    fun snoozeMovesTheOneNotificationToItsDeadline() {
        val events = select(CURRENT to snoozed("# Open"))
        assertEquals(Long.MAX_VALUE, events.due("dated:$CURRENT"))
        assertEquals(UNTIL, events.due("dated-snooze:$CURRENT:$UNTIL"))
        assertEquals(NotificationEventType.DATED_SNOOZE, events.last().type)
    }

    @Test
    fun invalidSnoozeIsIgnored() {
        val events = select(CURRENT to "---\nsnoozed_until: tomorrow\n---\n# Open")
        assertEquals(0L, events.single().dueAtEpochMillis)
    }

    @Test
    fun snoozeOfDoneOrReplacedNoteStaysRegisteredButSilent() {
        val done = select(CURRENT to snoozed("# Done ✅"))
        assertEquals(Long.MAX_VALUE, done.due("dated-snooze:$CURRENT:$UNTIL"))
        val replaced = select(OLDER to snoozed("# Open"), CURRENT to "# Open")
        assertEquals(Long.MAX_VALUE, replaced.due("dated-snooze:$OLDER:$UNTIL"))

        // Reopening it after the deadline must not announce it after all.
        val reopened = select(CURRENT to snoozed("# Open"))
        assertEquals(
            emptyList<NotificationEvent>(),
            NotificationEvents.newlyDue(done.associateBy { it.key }, 1, reopened, UNTIL + 1)
        )
    }

    @Test
    fun snoozeIsAnnouncedOnceAfterItsDeadline() {
        val events = select(CURRENT to snoozed("# Open"))
        val previous = events.associateBy { it.key }
        val due = NotificationEvents.newlyDue(previous, UNTIL - 1, events, UNTIL)
        assertEquals(listOf(NotificationEventType.DATED_SNOOZE), due.map { it.type })
        assertEquals(
            emptyList<NotificationEvent>(),
            NotificationEvents.newlyDue(previous, UNTIL, events, UNTIL + 1)
        )
    }

    @Test
    fun deliveryIsCheckedAgainstTheLatestNote() {
        val first = select(CURRENT to "# Open").single()
        val snooze = select(CURRENT to snoozed("# Open")).last()
        fun due(event: NotificationEvent, markdown: String) =
            DatedNoteNotificationCandidates.isStillDue(event, markdown, UNTIL)

        assertTrue(due(first, "# Open"))
        assertFalse(due(first, "# Open ✅"))
        assertFalse(due(first, snoozed("# Open", "2026-11-09T08:00:00Z")))
        assertTrue(due(snooze, snoozed("# Open")))
        assertFalse(due(snooze, snoozed("# Open ✅")))
        assertFalse(due(snooze, snoozed("# Open", "2026-11-09T08:00:00Z")))
        assertFalse(due(snooze, "# Open"))
    }

    private fun select(vararg notes: Pair<String, String>): List<NotificationEvent> {
        val content = notes.associate { (path, markdown) -> NoteId(path) to markdown }
        return DatedNoteNotificationCandidates.select(
            NoteRegistry.fromNotes(content.keys.map { NoteSummary(it, "", "", false) }),
            listOf(NoteId("Flow/.flow")),
            LocalDate(2026, 11, 1),
            content
        )
    }

    private fun List<NotificationEvent>.due(key: String) = single { it.key == key }.dueAtEpochMillis

    private fun snoozed(body: String, until: String = "2026-11-02T08:00:00Z") =
        "---\nsnoozed_until: \"$until\"\n---\n$body"

    private companion object {
        const val OLDER = "Flow/Work/2026-10-31.md"
        const val CURRENT = "Flow/Work/2026-11-01.md"
        val UNTIL = Instant.parse("2026-11-02T08:00:00Z").toEpochMilli()
    }
}
