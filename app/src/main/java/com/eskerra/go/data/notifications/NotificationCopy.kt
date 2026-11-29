package com.eskerra.go.data.notifications

import com.eskerra.go.core.notifications.NoteNotificationPreview
import com.eskerra.go.core.notifications.NotificationEvent
import com.eskerra.go.core.notifications.NotificationEventType
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class NotificationCopy(
    val title: String,
    val text: String? = null,
    val expandedText: String? = null,
    val lines: List<String> = emptyList()
)

internal object NotificationCopyFormatter {
    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

    fun format(events: List<NotificationEvent>, zone: ZoneId): NotificationCopy {
        val single = events.singleOrNull()
        if (single != null) return individual(single, zone)
        return NotificationCopy(
            title = "${events.size} notifications",
            text = "Choose a note to open",
            lines = events.take(5).map { event ->
                val name = noteName(event.noteId)
                val copy = individual(event, zone)
                val preview = copy.text?.takeUnless { it == name }
                val line = when {
                    preview != null -> "$name: $preview"
                    copy.text == null -> copy.title
                    else -> name
                }
                NoteNotificationPreview.abbreviate(line, 120)
            }
        )
    }

    private fun individual(event: NotificationEvent, zone: ZoneId): NotificationCopy {
        val name = noteName(event.noteId)
        val title = when (event.type) {
            NotificationEventType.INBOX -> "New inbox item"
            NotificationEventType.SNOOZE -> "Snooze ended"
            NotificationEventType.DATED_NOTE,
            NotificationEventType.FUTURE_DATED_NOTE,
            NotificationEventType.DATED_REMINDER ->
                event.noteId.substringBeforeLast('/', "").substringAfterLast('/')
                    .ifEmpty { name }
            NotificationEventType.REMINDER -> return reminder(event, name, zone)
        }
        val preview = event.message?.let(NoteNotificationPreview::limit)
            ?.takeIf(String::isNotEmpty) ?: NoteNotificationPreview.limit(name)
        return withPreview(title, preview)
    }

    private fun reminder(event: NotificationEvent, name: String, zone: ZoneId): NotificationCopy {
        val line = event.message?.let(NoteNotificationPreview::limit)
            ?: return withPreview("Reminder", name)
        val time = Instant.ofEpochMilli(event.dueAtEpochMillis).atZone(zone).format(timeFormat)
        val suffix = " ($time)"
        if (line.isEmpty()) return NotificationCopy(name + suffix)
        val preview = NoteNotificationPreview.abbreviate(line, 500 - suffix.length)
        return withPreview(name, preview + suffix)
    }

    private fun withPreview(title: String, preview: String) =
        NotificationCopy(title, preview.substringBefore('\n'), preview)

    private fun noteName(noteId: String) = noteId.substringAfterLast('/').removeSuffix(".md")
}
