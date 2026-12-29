package com.eskerra.go.data.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.eskerra.go.MainActivity
import com.eskerra.go.R
import com.eskerra.go.core.notifications.NotificationEvent
import com.eskerra.go.core.notifications.NotificationEventType
import com.eskerra.go.core.notifications.ReminderCandidates
import java.time.ZoneId

fun interface NotificationEventDelivery {
    /** [repository] is the path of the repository the [events] are about. */
    fun deliver(events: List<NotificationEvent>, repository: String): Boolean
}

class NotificationDelivery(private val context: Context) : NotificationEventDelivery {
    override fun deliver(events: List<NotificationEvent>, repository: String): Boolean {
        if (events.isEmpty()) return true
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return false
        createChannel()
        val dated = events.singleOrNull()?.let {
            it.type == NotificationEventType.DATED_NOTE ||
                it.type == NotificationEventType.DATED_REMINDER
        } == true
        val notificationId = if (dated) {
            runCatching { DatedNotificationIdStore(context).idFor(events.single().noteId) }
                .getOrElse { return false }
        } else {
            NOTIFICATION_ID
        }
        val noteIds = events.map { it.noteId }.distinct()
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_REPOSITORY, repository)
            putStringArrayListExtra(EXTRA_NOTE_IDS, ArrayList(noteIds))
            putStringArrayListExtra(EXTRA_NOTE_ANCHORS, ArrayList(anchorsFor(noteIds, events)))
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val copy = NotificationCopyFormatter.format(events, ZoneId.systemDefault())
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(copy.title)
            .setContentText(copy.text)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        if (copy.lines.isNotEmpty()) {
            val style = NotificationCompat.InboxStyle()
            copy.lines.forEach { style.addLine(it) }
            builder.setStyle(style)
        } else if (copy.expandedText != null) {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(copy.expandedText))
        }
        return try {
            manager.notify(notificationId, builder.build())
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Vault notifications",
            NotificationManager.IMPORTANCE_DEFAULT
        )
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        const val EXTRA_NOTE_IDS = "com.eskerra.go.extra.NOTIFICATION_NOTE_IDS"
        const val EXTRA_NOTE_ANCHORS = "com.eskerra.go.extra.NOTIFICATION_NOTE_ANCHORS"

        /** The line each note's first reminder is on, parallel to [noteIds]. */
        internal fun anchorsFor(
            noteIds: List<String>,
            events: List<NotificationEvent>
        ): List<String> = noteIds.map { noteId ->
            events.asSequence()
                .filter { it.noteId == noteId }
                .firstNotNullOfOrNull(ReminderCandidates::anchorOf)
                .orEmpty()
        }
        const val EXTRA_REPOSITORY = "com.eskerra.go.extra.NOTIFICATION_REPOSITORY"
        internal const val CHANNEL_ID = "vault_events"
        private const val NOTIFICATION_ID = 4200
    }
}
