package com.eskerra.go.data.notifications

import com.eskerra.go.core.notifications.NotificationEvent
import com.eskerra.go.core.notifications.NotificationEventType
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationCopyFormatterTest {
    private val zone = ZoneId.of("Europe/Amsterdam")
    private val reminder = NotificationEvent(
        "reminder",
        "Inbox/Tandarts.md",
        NotificationEventType.REMINDER,
        Instant.parse("2026-12-01T08:30:00Z").toEpochMilli(),
        "Bel de tandarts"
    )

    @Test
    fun showsDatedSeriesNameOnFirstAndDailyDelivery() {
        val types = listOf(NotificationEventType.DATED_NOTE, NotificationEventType.DATED_REMINDER)
        for (type in types) {
            val event = NotificationEvent(
                "dated",
                "Werk/Reflectie/2026-12-01.md",
                type,
                0,
                "Eerste\nTweede"
            )
            assertEquals(
                NotificationCopy("Reflectie", "Eerste", "Eerste\nTweede"),
                NotificationCopyFormatter.format(listOf(event), zone)
            )
        }
    }

    @Test
    fun includesLocalTimeAndDistinguishesTokenOnlyAndLegacyEvents() {
        assertEquals(
            NotificationCopy("Tandarts", "Bel de tandarts (09:30)", "Bel de tandarts (09:30)"),
            NotificationCopyFormatter.format(listOf(reminder), zone)
        )
        assertEquals(
            NotificationCopy("Tandarts (09:30)"),
            NotificationCopyFormatter.format(listOf(reminder.copy(message = "")), zone)
        )
        assertEquals(
            NotificationCopy("Reminder", "Tandarts", "Tandarts"),
            NotificationCopyFormatter.format(listOf(reminder.copy(message = null)), zone)
        )
    }

    @Test
    fun bundleShowsShortPreviewsAndCountsEventsOutsideThePreview() {
        val inbox = NotificationEvent(
            "inbox",
            "Inbox/Werk.md",
            NotificationEventType.INBOX,
            0,
            "Eerste\nTweede"
        )
        val snooze = NotificationEvent("snooze", "Inbox/Kort.md", NotificationEventType.SNOOZE, 0)
        val events = listOf(reminder, inbox, snooze, inbox, snooze, reminder)
        val copy = NotificationCopyFormatter.format(events, zone)
        assertEquals("6 notifications", copy.title)
        assertEquals(
            listOf(
                "Tandarts: Bel de tandarts (09:30)",
                "Werk: Eerste",
                "Kort",
                "Werk: Eerste",
                "Kort"
            ),
            copy.lines
        )
    }
}
