package com.eskerra.go.core.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotificationAlarmTimingTest {
    private val now = 1_000_000L

    @Test
    fun undeliveredDueEventRetriesAfterTemporaryFailureOrMissingPermission() {
        val pending = NotificationEvent("a", "a.md", NotificationEventType.DATED_NOTE, now)
        assertEquals(
            now + DesktopActivityGate.RETRY_DELAY_MILLIS,
            NotificationAlarmTiming.next(listOf(pending), now)
        )
    }

    @Test
    fun earliestFutureAlarmWins() {
        val pending = NotificationEvent("a", "a.md", NotificationEventType.REMINDER, now + 20_000)
        val earlier = pending.copy(key = "b", dueAtEpochMillis = now + 10_000)
        assertEquals(
            earlier.dueAtEpochMillis,
            NotificationAlarmTiming.next(listOf(pending, earlier), now)
        )
    }

    @Test
    fun emptyQueuesCancelTheAlarm() {
        assertNull(NotificationAlarmTiming.next(emptyList(), now))
    }
}
