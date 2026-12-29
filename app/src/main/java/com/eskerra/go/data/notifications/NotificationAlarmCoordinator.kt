package com.eskerra.go.data.notifications

import android.content.Context
import android.os.SystemClock
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.notifications.DatedNoteNotificationText
import com.eskerra.go.core.notifications.DatedNoteRecord
import com.eskerra.go.core.notifications.DatedReminderHandled
import com.eskerra.go.core.notifications.DatedReminderPlanner
import com.eskerra.go.core.notifications.DatedReminderSchedule
import com.eskerra.go.core.notifications.DesktopActivityGate
import com.eskerra.go.core.notifications.DesktopActivityStatus
import com.eskerra.go.core.notifications.NotificationAlarmTiming
import com.eskerra.go.core.notifications.NotificationEvent
import com.eskerra.go.core.notifications.NotificationEventType
import com.eskerra.go.core.repository.DatedReminderSettingsRepository
import com.eskerra.go.core.repository.NoteContentRepository
import com.eskerra.go.core.todayhub.NoteflowDatedNotes
import com.eskerra.go.data.git.GitSyncMutex
import com.eskerra.go.data.notes.FileNoteContentRepository
import com.eskerra.go.data.perf.ColdStartTrace
import java.io.File
import java.time.ZoneId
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
    private val reminderSettings: DatedReminderSettingsRepository =
        SharedPreferencesDatedReminderSettingsRepository(context),
    private val delivery: NotificationEventDelivery = NotificationDelivery(context),
    private val isCurrentWorkspace: suspend (WorkspaceConfig) -> Boolean = { true },
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault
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
        var localZone = zone()
        var today = java.time.Instant.ofEpochMilli(now).atZone(localZone).toLocalDate()
        val initialState = loadState(workspace)
        val initialSchedules = DatedReminderPlanner.schedules(
            initialState.records,
            initialState.handled,
            reminderSettings.load(),
            now,
            localZone
        )
        val hasDue = initialState.pending.any { it.dueAtEpochMillis <= now } ||
            initialSchedules.any { it.dueAtEpochMillis <= now }
        val desktopChecked = hasDue
        var activity = if (hasDue) {
            loadDesktopActivity(config, filesDir)
        } else {
            DesktopActivityStatus.Inactive to null
        }
        if (!canDeliver(config)) return stop()
        now = clock()
        localZone = zone()
        today = java.time.Instant.ofEpochMilli(now).atZone(localZone).toLocalDate()
        var state = loadState(workspace)
        var settings = reminderSettings.load()
        var schedules = DatedReminderPlanner.schedules(
            state.records,
            state.handled,
            settings,
            now,
            localZone
        )
        val hasNewDueWork = state.pending.any { it.dueAtEpochMillis <= now } ||
            schedules.any { it.dueAtEpochMillis <= now }
        if (hasNewDueWork && !desktopChecked) {
            activity = loadDesktopActivity(config, filesDir)
            if (!canDeliver(config)) return stop()
            now = clock()
            localZone = zone()
            today = java.time.Instant.ofEpochMilli(now).atZone(localZone).toLocalDate()
            state = loadState(workspace)
            settings = reminderSettings.load()
            schedules = DatedReminderPlanner.schedules(
                state.records,
                state.handled,
                settings,
                now,
                localZone
            )
        }
        val decision = DesktopActivityGate.decide(
            state.pending,
            activity.first,
            activity.second,
            now
        )
        for (event in state.pending.filter { it.key in decision.skippedEventKeys }) {
            acknowledge(workspace, event)
            if (event.type == NotificationEventType.DATED_NOTE) {
                markHandled(workspace, event.noteId, today.toString())
            }
        }
        val deliverable = state.pending.filter { it.key in decision.deliverableEventKeys }
        for (event in deliverable.filter { it.type == NotificationEventType.DATED_NOTE }) {
            deliverFirstDated(config, workspace, event, today.toString())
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
        if (activity.first != DesktopActivityStatus.Unavailable) {
            for (schedule in schedules.filter { it.dueAtEpochMillis <= now }) {
                deliverDaily(config, workspace, schedule, activity.second)
            }
        }
        if (!canDeliver(config)) return stop()
        now = clock()
        localZone = zone()
        val finalState = loadState(workspace)
        val nextDaily = DatedReminderPlanner.schedules(
            finalState.records,
            finalState.handled,
            reminderSettings.load(),
            now,
            localZone
        )
        val next = NotificationAlarmTiming.next(finalState.pending, nextDaily, now)
        if (next == null) scheduler.cancel() else scheduler.schedule(next)
    }

    /** The alarm of a repository that is no longer active is already the one of another. */
    private fun stop() {
        if (!PostSyncNotificationRefresh.enabled(context)) scheduler.cancel()
    }

    private suspend fun deliverFirstDated(
        config: WorkspaceConfig,
        workspace: String,
        event: NotificationEvent,
        day: String
    ) {
        val startedAt = SystemClock.elapsedRealtime()
        gitSyncMutex.mutex.withLock {
            if (!canDeliver(config)) return@withLock
            val markdown = readLatestLocked(config, event.noteId) ?: return@withLock
            if (!NoteflowDatedNotes.isIncomplete(markdown)) {
                acknowledge(workspace, event)
                markHandled(workspace, event.noteId, day)
                return@withLock
            }
            val fresh = event.copy(
                message = DatedNoteNotificationText.resolve(event.noteId, markdown)
            )
            if (delivery.deliver(listOf(fresh), config.relativePath)) {
                acknowledge(workspace, event)
                markHandled(workspace, event.noteId, day)
            }
        }
        ColdStartTrace.log(
            "notification.firstMutex",
            "took=${SystemClock.elapsedRealtime() - startedAt}ms"
        )
    }

    private suspend fun deliverDaily(
        config: WorkspaceConfig,
        workspace: String,
        schedule: DatedReminderSchedule,
        lastActivityAtEpochMillis: Long?
    ) {
        val startedAt = SystemClock.elapsedRealtime()
        gitSyncMutex.mutex.withLock {
            if (!canDeliver(config)) return@withLock
            val settings = reminderSettings.load()
            if (!settings.enabled) return@withLock
            val now = clock()
            val zone = zone()
            val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            val state = loadState(workspace)
            val currentSchedule = DatedReminderPlanner.schedules(
                state.records,
                state.handled,
                settings,
                now,
                zone
            ).singleOrNull { it.folder == schedule.folder } ?: return@withLock
            if (currentSchedule.dueAtEpochMillis > now) return@withLock
            val record = DatedReminderPlanner.latestAvailable(
                state.records,
                schedule.folder,
                today
            ) ?: return@withLock
            val handled = DatedReminderHandled(record.noteId, today.toString())
            if (handled in state.handled) return@withLock
            if (state.pending.any {
                    it.type == NotificationEventType.DATED_NOTE && it.noteId == record.noteId
                }
            ) {
                markHandled(workspace, record.noteId, today.toString())
                return@withLock
            }
            if (lastActivityAtEpochMillis?.let {
                    DesktopActivityGate.isActive(it, now)
                } == true
            ) {
                markHandled(workspace, record.noteId, today.toString())
                return@withLock
            }
            val markdown = readLatestLocked(config, record.noteId) ?: return@withLock
            if (!NoteflowDatedNotes.isIncomplete(markdown)) {
                markHandled(workspace, record.noteId, today.toString())
                return@withLock
            }
            val event = NotificationEvent(
                "dated-reminder:${record.folder}",
                record.noteId,
                NotificationEventType.DATED_REMINDER,
                currentSchedule.dueAtEpochMillis,
                DatedNoteNotificationText.resolve(record.noteId, markdown)
            )
            if (delivery.deliver(listOf(event), config.relativePath)) {
                markHandled(workspace, record.noteId, today.toString())
            }
        }
        ColdStartTrace.log(
            "notification.dailyMutex",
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

    private fun loadState(workspace: String): AlarmState = NotificationSnapshotStore(context).use {
        AlarmState(
            it.pending(workspace),
            it.datedNotes(workspace),
            it.datedReminderHandled(workspace)
        )
    }

    private fun acknowledge(workspace: String, event: NotificationEvent) {
        NotificationSnapshotStore(context).use {
            it.acknowledge(workspace, event.key, event.dueAtEpochMillis)
        }
    }

    private fun markHandled(workspace: String, noteId: String, day: String) {
        NotificationSnapshotStore(context).use {
            it.markDatedReminderHandled(workspace, noteId, day)
        }
    }

    private data class AlarmState(
        val pending: List<NotificationEvent>,
        val records: List<DatedNoteRecord>,
        val handled: Set<DatedReminderHandled>
    )

    private companion object {
        val RECONCILE_MUTEX = Mutex()
    }
}
