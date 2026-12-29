package com.eskerra.go.data.notifications

import android.app.NotificationManager
import android.content.Context
import com.eskerra.go.core.model.WorkspaceConfig

/** What a change of repository means for notifications. */
object RepositoryNotifications {

    /**
     * Withdraws everything about a repository that is no longer active: its queue, the alarm and
     * what is on display. Clearing the baseline too makes the first scan after a return silent, so
     * it does not announce all that happened in between.
     */
    fun silence(context: Context, config: WorkspaceConfig) {
        NotificationAlarmScheduler(context).cancel()
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.activeNotifications
            .filter { it.notification.channelId == NotificationDelivery.CHANNEL_ID }
            .forEach { manager.cancel(it.tag, it.id) }
        forget(context, config)
    }

    fun forget(context: Context, config: WorkspaceConfig) {
        NotificationSnapshotStore(context).use {
            it.clearWorkspace(notificationWorkspaceKey(config))
        }
    }
}
