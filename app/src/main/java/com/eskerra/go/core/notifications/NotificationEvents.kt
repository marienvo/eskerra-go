package com.eskerra.go.core.notifications

/** Stable identity of a note occurrence, independent of its display text. */
data class NotificationEvent(
    val key: String,
    val noteId: String,
    val type: NotificationEventType,
    val dueAtEpochMillis: Long,
    val message: String? = null
) {
    /** Delivered on its own, after a last look at the note. */
    val isAboutDatedNote: Boolean get() = type == NotificationEventType.DATED_NOTE ||
        type == NotificationEventType.DATED_SNOOZE
}

enum class NotificationEventType {
    INBOX,
    SNOOZE,
    DATED_NOTE,
    FUTURE_DATED_NOTE,
    DATED_SNOOZE,
    REMINDER
}

/** Computes candidates whose deadlines crossed since the last successful snapshot. */
object NotificationEvents {
    fun upcoming(current: List<NotificationEvent>, now: Long): List<NotificationEvent> =
        current.distinctBy { it.key }.filter {
            it.dueAtEpochMillis > now && it.dueAtEpochMillis != Long.MAX_VALUE
        }

    fun newlyDue(
        previous: Map<String, NotificationEvent>?,
        previousScanAt: Long,
        current: List<NotificationEvent>,
        now: Long
    ): List<NotificationEvent> {
        if (previous == null) return emptyList()
        val matches = NotificationEventMatching.match(previous, current)
        return current.distinctBy { it.key }.filter { event ->
            val old = matches[event.key]
            event.dueAtEpochMillis <= now &&
                if (old != null) {
                    (
                        old.dueAtEpochMillis != Long.MAX_VALUE &&
                            old.dueAtEpochMillis > previousScanAt
                        ) ||
                        old.type == NotificationEventType.FUTURE_DATED_NOTE &&
                        event.type == NotificationEventType.DATED_NOTE
                } else {
                    event.type != NotificationEventType.REMINDER
                }
        }
    }
}
