package com.eskerra.go.data.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.eskerra.go.core.notifications.NotificationEvent
import com.eskerra.go.core.notifications.NotificationEventType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotificationDeliveryTest {
    @Test
    fun androidReceivesCompactAndExpandedCopyForSingleAndBundledEvents() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            InstrumentationRegistry.getInstrumentation().uiAutomation
                .grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
        val manager = context.getSystemService(NotificationManager::class.java)
        val delivery = NotificationDelivery(context)
        val dated = NotificationEvent(
            "dated",
            "Werk/Reflectie/2026-12-01.md",
            NotificationEventType.DATED_NOTE,
            0,
            "Eerste regel\nTweede regel"
        )
        val datedId = DatedNotificationIdStore(context).idFor(dated.noteId)
        val inbox = NotificationEvent(
            "inbox",
            "Inbox/Tandarts.md",
            NotificationEventType.INBOX,
            0,
            "Bellen"
        )
        val snooze = NotificationEvent(
            "snooze",
            "Inbox/Werk.md",
            NotificationEventType.SNOOZE,
            0,
            "Lezen"
        )
        try {
            assertTrue(delivery.deliver(listOf(dated), "workspace"))
            val single = awaitNotification(manager, "Reflectie")
            assertEquals("Eerste regel", single.extras.getCharSequence(Notification.EXTRA_TEXT))
            assertEquals(
                "Eerste regel\nTweede regel",
                single.extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            )
            assertEquals(context.packageName, single.contentIntent.creatorPackage)

            assertTrue(delivery.deliver(listOf(inbox, snooze), "workspace"))
            val bundle = awaitNotification(manager, "2 notifications")
            assertEquals(
                listOf("Tandarts: Bellen", "Werk: Lezen"),
                bundle.extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.toList()
            )
            assertEquals(context.packageName, bundle.contentIntent.creatorPackage)
        } finally {
            manager.cancel(datedId)
            manager.activeNotifications.firstOrNull {
                val title = it.notification.extras.getCharSequence(Notification.EXTRA_TITLE)
                title == "2 notifications"
            }?.let { manager.cancel(it.id) }
        }
    }

    private fun awaitNotification(manager: NotificationManager, title: String): Notification {
        val deadline = SystemClock.elapsedRealtime() + 3_000
        while (SystemClock.elapsedRealtime() < deadline) {
            manager.activeNotifications.firstOrNull {
                it.notification.extras.getCharSequence(Notification.EXTRA_TITLE) == title
            }?.let { return it.notification }
            SystemClock.sleep(50)
        }
        error("Android did not post notification titled $title")
    }
}
