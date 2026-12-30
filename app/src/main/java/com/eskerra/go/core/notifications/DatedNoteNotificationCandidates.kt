package com.eskerra.go.core.notifications

import com.eskerra.go.core.inbox.InboxSnoozeFrontmatter
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.todayhub.NoteflowDatedNotes
import kotlinx.datetime.LocalDate

/**
 * Registers every dated-folder note and announces it once: when an incomplete note becomes
 * available, or when its snooze ends.
 */
object DatedNoteNotificationCandidates {
    fun select(
        registry: NoteRegistry,
        markers: List<NoteId>,
        today: LocalDate,
        content: Map<NoteId, String>
    ): List<NotificationEvent> = markers.flatMap { marker ->
        // As in the inbox, only the current note of a folder still asks for attention.
        val current = NoteflowDatedNotes.select(registry, marker, today).map { it.noteId }.toSet()
        NoteflowDatedNotes.all(registry, marker).flatMap { target ->
            val markdown = content[target.noteId]
            if (markdown == null) {
                emptyList()
            } else {
                events(target.noteId, markdown, today, isCurrent = target.noteId in current)
            }
        }
    }.distinctBy { it.key }

    /** Whether [event] still holds for the latest [markdown] of its note. */
    fun isStillDue(event: NotificationEvent, markdown: String, now: Long): Boolean {
        if (!NoteflowDatedNotes.isIncomplete(markdown)) return false
        val until = snoozedUntil(markdown)
        return if (event.type == NotificationEventType.DATED_SNOOZE) {
            until == event.dueAtEpochMillis
        } else {
            until == null || until <= now
        }
    }

    private fun events(
        noteId: NoteId,
        markdown: String,
        today: LocalDate,
        isCurrent: Boolean
    ): List<NotificationEvent> {
        val dateText = noteId.value.substringAfterLast('/').removeSuffix(".md")
        val date = runCatching { LocalDate.parse(dateText) }.getOrNull() ?: return emptyList()
        val available = date <= today
        val incomplete = NoteflowDatedNotes.isIncomplete(markdown)
        val snoozedUntil = snoozedUntil(markdown)
        val note = NotificationEvent(
            key = "dated:${noteId.value}",
            noteId = noteId.value,
            type = if (available) {
                NotificationEventType.DATED_NOTE
            } else {
                NotificationEventType.FUTURE_DATED_NOTE
            },
            // The end of a snooze takes the place of the first notification.
            dueAtEpochMillis = if (available && incomplete && snoozedUntil == null) {
                0L
            } else {
                Long.MAX_VALUE
            },
            message = DatedNoteNotificationText.resolve(noteId.value, markdown)
        )
        if (snoozedUntil == null) return listOf(note)
        // Stays registered when it is not due, so that it is never taken for a new one later.
        val snooze = note.copy(
            key = "dated-snooze:${noteId.value}:$snoozedUntil",
            type = NotificationEventType.DATED_SNOOZE,
            dueAtEpochMillis = if (incomplete && isCurrent) snoozedUntil else Long.MAX_VALUE
        )
        return listOf(note, snooze)
    }

    private fun snoozedUntil(markdown: String): Long? =
        InboxSnoozeFrontmatter.read(markdown)?.toEpochMilli()
}
