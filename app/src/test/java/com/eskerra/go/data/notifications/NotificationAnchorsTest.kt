package com.eskerra.go.data.notifications

import com.eskerra.go.core.notifications.NotificationEvent
import com.eskerra.go.core.notifications.NotificationEventType
import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationAnchorsTest {
    private fun event(noteId: String, key: String, type: NotificationEventType) =
        NotificationEvent(key, noteId, type, 0L)

    @Test
    fun eachNoteGetsTheLineOfItsFirstReminder() {
        val events = listOf(
            event("inbox.md", "inbox:inbox.md", NotificationEventType.INBOX),
            event("week.md", "reminder:group:first:1:0:stable", NotificationEventType.REMINDER),
            event("week.md", "reminder:group:second:1:0:stable", NotificationEventType.REMINDER)
        )

        assertEquals(
            listOf("", "first"),
            NotificationDelivery.anchorsFor(listOf("inbox.md", "week.md"), events)
        )
    }
}
