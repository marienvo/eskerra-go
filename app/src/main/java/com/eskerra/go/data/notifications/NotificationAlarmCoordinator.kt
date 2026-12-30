package com.eskerra.go.data.notifications

import android.content.Context
import android.os.SystemClock
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.notifications.DatedNoteNotificationText
import com.eskerra.go.core.notifications.DesktopActivityGate
import com.eskerra.go.core.notifications.DesktopActivityStatus
import com.eskerra.go.core.notifications.NotificationAlarmTiming
import com.eskerra.go.core.notifications.NotificationEvent
import com.eskerra.go.core.notifications.NotificationEventType
import com.eskerra.go.core.repository.NoteContentRepository
import com.eskerra.go.core.todayhub.NoteflowDatedNotes
import com.eskerra.go.data.git.GitSyncMutex
import com.eskerra.go.data.notes.FileNoteContentRepository
import com.eskerra.go.data.perf.ColdStartTrace
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class NotificationAlarmCoordinator(
    private val context: Context,
    private val filesDir: File,
    private val loadDesktopActivity: suspend (
        WorkspaceConfig,
        File
    ) -> Pair<DesktopActivityStatus, Long?>,
    private val scheduler: NotificationAlarmScheduling,
    private val gitSyncMutex: GitSyncMutex,
    private val notes: NoteContentRepository = FileNoteContentRepository(),
    private val delivery: NotificationEventDelivery = NotificationDelivery(context),
    private val isCurrentWorkspace: suspend (WorkspaceConfig) -> Boolean = { true },
    private val clock: () -> Long = System::currentTimeMillis
) {
    suspend fun reconcile(config: WorkspaceConfig) {
        RECONCILE_MUTEX.withLock { reconcileLocked(config) }
    }

    private suspend fun reconcileLocked(config: WorkspaceConfig) {
        if (!PostSyncNotificationRefresh.enabled(context)) {
            scheduler.cancel()
            return
        }
        val workspace = notificationWorkspaceKey(config)
        var now = clock()
        val desktopChecked = loadPending(workspace).hasDue(now)
        var activity = if (desktopChecked) {
            loadDesktopActivity(config, filesDir)
        } else {
            DesktopActivityStatus.Inactive to null
        }
        if (!canDeliver(config)) return stop()
        now = clock()
        var pending = loadPending(workspace)
        if (!desktopChecked && pending.hasDue(now)) {
            activity = loadDesktopActivity(config, filesDir)
            if (!canDeliver(config)) return stop()
            now = clock()
            pending = loadPending(workspace)
        }
        val decision = DesktopActivityGate.decide(
            pending,
            activity.first,
            activity.second,
            now
        )
        for (event in pending.filter { it.key in decision.skippedEventKeys }) {
            acknowledge(workspace, event)
        }
        val deliverable = pending.filter { it.key in decision.deliverableEventKeys }
        for (event in deliverable.filter { it.type == NotificationEventType.DATED_NOTE }) {
            deliverDated(config, workspace, event)
        }
        val bundled = deliverable.filterNot { it.type == NotificationEventType.DATED_NOTE }
        if (bundled.isNotEmpty()) {
            // Under the lock that a switch of repository takes, so none appears after it.
            gitSyncMutex.mutex.withLock {
                if (canDeliver(config) && delivery.deliver(bundled, config.relativePath)) {
                    for (event in bundled) acknowledge(workspace, event)
                }
            }
        }
        if (!canDeliver(config)) return stop()
        val next = NotificationAlarmTiming.next(loadPending(workspace), clock())
        if (next == null) scheduler.cancel() else scheduler.schedule(next)
    }

    /** The alarm of a repository that is no longer active is already the one of another. */
    private fun stop() {
        if (!PostSyncNotificationRefresh.enabled(context)) scheduler.cancel()
    }

    private suspend fun deliverDated(
        config: WorkspaceConfig,
        workspace: String,
        event: NotificationEvent
    ) {
        val startedAt = SystemClock.elapsedRealtime()
        gitSyncMutex.mutex.withLock {
            if (!canDeliver(config)) return@withLock
            val markdown = readLatestLocked(config, event.noteId) ?: return@withLock
            if (!NoteflowDatedNotes.isIncomplete(markdown)) {
                acknowledge(workspace, event)
                return@withLock
            }
            val fresh = event.copy(
                message = DatedNoteNotificationText.resolve(event.noteId, markdown)
            )
            if (delivery.deliver(listOf(fresh), config.relativePath)) {
                acknowledge(workspace, event)
            }
        }
        ColdStartTrace.log(
            "notification.datedMutex",
            "took=${SystemClock.elapsedRealtime() - startedAt}ms"
        )
    }

    private suspend fun canDeliver(config: WorkspaceConfig) =
        PostSyncNotificationRefresh.enabled(context) && isCurrentWorkspace(config)

    private suspend fun readLatestLocked(config: WorkspaceConfig, noteId: String): String? = try {
        notes.load(config, filesDir, NoteId(noteId)).getOrThrow().markdown
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private fun loadPending(workspace: String): List<NotificationEvent> =
        NotificationSnapshotStore(context).use { it.pending(workspace) }

    private fun List<NotificationEvent>.hasDue(now: Long) = any { it.dueAtEpochMillis <= now }

    private fun acknowledge(workspace: String, event: NotificationEvent) {
        NotificationSnapshotStore(context).use {
            it.acknowledge(workspace, event.key, event.dueAtEpochMillis)
        }
    }

    private companion object {
        val RECONCILE_MUTEX = Mutex()
    }
}
