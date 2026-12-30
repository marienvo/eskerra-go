package com.eskerra.go.data.notifications

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.eskerra.go.core.notifications.DesktopActivityGate
import com.eskerra.go.core.notifications.DesktopActivityStatus
import com.eskerra.go.core.notifications.NotificationEvent
import com.eskerra.go.core.notifications.NotificationEventType
import java.time.Instant
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotificationAlarmCoordinatorTest {
    @Test
    fun unfinishedDatedNoteIsNeverAnnouncedAgain() = runTest {
        val fixture = Fixture(markdown = mapOf(NEWEST to "# Open"))
        fixture.seedNew(event(NEWEST))
        fixture.coordinator.reconcile(fixture.config)
        assertEquals(listOf(NEWEST), fixture.deliveries.flatten().map { it.noteId })
        assertEquals(null, fixture.scheduler.next)

        for (day in 1..3) {
            val later = NOW + day * 24 * 60 * 60 * 1000L
            fixture.scan(listOf(event(NEWEST)), later)
            fixture.newCoordinator { later }.reconcile(fixture.config)
        }
        assertEquals(1, fixture.deliveries.size)
        assertEquals(null, fixture.scheduler.next)
    }

    @Test
    fun firstNotificationUsesFreshFrontmatterAndMutexBoundaries() = runTest {
        val markdown = "---\nnotification: Fresh text\n---\n# Open"
        val fixture = Fixture(markdown = mapOf(NEWEST to markdown))
        fixture.seedNew(event(NEWEST))
        fixture.coordinator.reconcile(fixture.config)
        assertEquals(listOf(NEWEST), fixture.reads)
        assertEquals("Fresh text", fixture.deliveries.flatten().single().message)
        assertTrue(fixture.desktopChecksOutsideMutex.all { it })
        assertTrue(fixture.noteReadsInsideMutex.all { it })
        assertTrue(fixture.deliveriesInsideMutex.all { it })
    }

    @Test
    fun activeDesktopDropsFirstNotificationWithoutReadingNote() = runTest {
        val fixture = Fixture(
            markdown = mapOf(NEWEST to "# Open"),
            activity = DesktopActivityStatus.Inactive to NOW - 1
        )
        fixture.seedNew(event(NEWEST))
        fixture.coordinator.reconcile(fixture.config)
        assertTrue(fixture.reads.isEmpty())
        assertTrue(fixture.deliveries.isEmpty())
        assertTrue(fixture.pending().isEmpty())
    }

    @Test
    fun temporaryDesktopFailureRetries() = runTest {
        val fixture = Fixture(
            markdown = mapOf(NEWEST to "# Open"),
            activity = DesktopActivityStatus.Unavailable to null
        )
        fixture.seedNew(event(NEWEST))
        fixture.coordinator.reconcile(fixture.config)
        assertEquals(listOf(event(NEWEST)), fixture.pending())
        assertEquals(NOW + DesktopActivityGate.RETRY_DELAY_MILLIS, fixture.scheduler.next)
    }

    @Test
    fun missingPermissionLeavesFirstNotificationForRetry() = runTest {
        val fixture = Fixture(markdown = mapOf(NEWEST to "# Open"), deliverResult = false)
        fixture.seedNew(event(NEWEST))
        fixture.coordinator.reconcile(fixture.config)
        assertEquals(listOf(event(NEWEST)), fixture.pending())
        assertEquals(NOW + DesktopActivityGate.RETRY_DELAY_MILLIS, fixture.scheduler.next)
    }

    @Test
    fun aSnoozedDatedNoteIsAnnouncedOnceAtItsDeadline() = runTest {
        val deadline = at("2026-11-23T09:00:00")
        val until = Instant.ofEpochMilli(deadline)
        val fixture = Fixture(
            markdown = mapOf(NEWEST to "---\nsnoozed_until: \"$until\"\n---\n# Open")
        )
        val events = listOf(
            event(NEWEST, Long.MAX_VALUE),
            event(NEWEST, deadline, NotificationEventType.DATED_SNOOZE)
                .copy(key = "dated-snooze:$NEWEST:$deadline")
        )
        fixture.seed(listOf(event(NEWEST)))
        fixture.scan(events, NOW)
        fixture.coordinator.reconcile(fixture.config)
        assertTrue(fixture.deliveries.isEmpty())
        assertEquals(deadline, fixture.scheduler.next)

        fixture.newCoordinator { deadline }.reconcile(fixture.config)
        fixture.scan(events, deadline + 1)
        fixture.newCoordinator { deadline + 2 }.reconcile(fixture.config)
        assertEquals(
            listOf(NotificationEventType.DATED_SNOOZE),
            fixture.deliveries.flatten().map { it.type }
        )
        assertEquals(null, fixture.scheduler.next)
    }

    @Test
    fun firstNotificationStopsWhenNoteWasCheckedLocally() = runTest {
        val fixture = Fixture(markdown = mapOf(NEWEST to "# ✅ Done"))
        fixture.seedNew(event(NEWEST))
        fixture.coordinator.reconcile(fixture.config)
        assertTrue(fixture.deliveries.isEmpty())
        assertEquals(listOf(NEWEST), fixture.reads)
        assertTrue(fixture.pending().isEmpty())
    }

    @Test
    fun workspaceChangeDuringLateDesktopCheckKeepsOldBundlePending() = runTest {
        val deadline = at("2026-11-22T07:00:00")
        var clockReads = 0
        var current = true
        val fixture = Fixture(
            markdown = emptyMap(),
            onDesktopCheck = { current = false },
            currentTime = {
                if (clockReads++ == 0) deadline - 1_000 else deadline
            },
            workspaceCurrent = { current }
        )
        val bundled = NotificationEvent(
            "reminder:old-workspace",
            "Inbox/old.md",
            NotificationEventType.REMINDER,
            deadline
        )
        fixture.seed(listOf(bundled))
        fixture.coordinator.reconcile(fixture.config)
        assertEquals(listOf(true), fixture.desktopChecksOutsideMutex)
        assertTrue(fixture.deliveries.isEmpty())
        assertEquals(listOf(bundled), fixture.pending())
        assertEquals(null, fixture.scheduler.next)
    }

    @Test
    fun simultaneousFirstNotificationsAreDeliveredSeparately() = runTest {
        val other = "Flow/Home/2026-11-22.md"
        val fixture = Fixture(markdown = mapOf(NEWEST to "# Work", other to "# Home"))
        NotificationSnapshotStore(fixture.context).use { store ->
            store.replaceSnapshot(fixture.workspace, emptyList(), FIRST_SEEN)
            store.replaceSnapshot(fixture.workspace, listOf(event(NEWEST), event(other)), NOW - 1)
        }
        fixture.coordinator.reconcile(fixture.config)
        assertEquals(2, fixture.deliveries.size)
        assertTrue(fixture.deliveries.all { it.size == 1 })
        assertEquals(setOf(NEWEST, other), fixture.deliveries.flatten().map { it.noteId }.toSet())
    }
}
