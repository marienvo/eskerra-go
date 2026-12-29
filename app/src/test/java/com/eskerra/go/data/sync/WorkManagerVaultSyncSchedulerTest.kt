package com.eskerra.go.data.sync

import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.PeriodicWorkRequest
import com.eskerra.go.core.model.DurableSyncStatus
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkManagerVaultSyncSchedulerTest {

    @Test
    fun scheduleSync_usesAppendOrReplacePolicy() {
        var capturedPolicy: ExistingWorkPolicy? = null
        var capturedWorkName: String? = null
        var capturedRequest: OneTimeWorkRequest? = null

        val repo = FakeSyncStateRepository()
        val scheduler = WorkManagerVaultSyncScheduler(
            context = object : android.content.ContextWrapper(null) {},
            syncStates = { listOf(repo) },
            enqueueWork = { name, policy, request ->
                capturedWorkName = name
                capturedPolicy = policy
                capturedRequest = request
            }
        )

        scheduler.scheduleSync()

        assertEquals(WorkManagerVaultSyncScheduler.WORK_NAME_VAULT_SYNC, capturedWorkName)
        assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, capturedPolicy)
        val tags = capturedRequest?.tags.orEmpty()
        assertTrue(tags.contains(WorkManagerVaultSyncScheduler.TAG_VAULT_SYNC))
    }

    @Test
    fun reconcile_whenNoActiveWorkerAndRunning_transitionsToPendingAndSchedules() = runTest {
        var enqueued = false
        val repo = FakeSyncStateRepository()
        repo.updateStatus(DurableSyncStatus.Running("Fetching", 1000L))

        val scheduler = WorkManagerVaultSyncScheduler(
            context = object : android.content.ContextWrapper(null) {},
            syncStates = { listOf(repo) },
            enqueueWork = { _, _, _ -> enqueued = true },
            periodicEnabled = { true },
            enqueuePeriodicWork = {},
            getActiveWorkInfos = { emptyList() }
        )

        scheduler.reconcile()

        assertTrue(enqueued)
        assertEquals(DurableSyncStatus.Pending, repo.getRecord().status)
    }

    @Test
    fun backgroundSyncRequestDoesNotUseForegroundPromotion() {
        var captured: OneTimeWorkRequest? = null
        val scheduler = WorkManagerVaultSyncScheduler(
            context = object : android.content.ContextWrapper(null) {},
            syncStates = { listOf(FakeSyncStateRepository()) },
            enqueueWork = { _, _, request -> captured = request }
        )
        scheduler.scheduleBackgroundSync()
        assertTrue(captured!!.workSpec.input.getBoolean(VaultSyncWorker.KEY_BACKGROUND, false))
    }

    @Test
    fun reconcileCancelsPeriodicWorkWhenNotificationsAreDisabled() = runTest {
        var cancelled = false
        val scheduler = WorkManagerVaultSyncScheduler(
            context = object : android.content.ContextWrapper(null) {},
            syncStates = { listOf(FakeSyncStateRepository()) },
            periodicEnabled = { false },
            cancelPeriodicWork = { cancelled = true },
            getActiveWorkInfos = { emptyList() }
        )
        scheduler.reconcile()
        assertTrue(cancelled)
    }

    @Test
    fun reconcileSchedulesNetworkConstrainedFifteenMinuteWorkWhenEnabled() = runTest {
        var captured: PeriodicWorkRequest? = null
        val scheduler = WorkManagerVaultSyncScheduler(
            context = object : android.content.ContextWrapper(null) {},
            syncStates = { listOf(FakeSyncStateRepository()) },
            periodicEnabled = { true },
            enqueuePeriodicWork = { captured = it },
            getActiveWorkInfos = { emptyList() }
        )
        scheduler.reconcile()
        assertEquals(15 * 60 * 1000L, captured!!.workSpec.intervalDuration)
        assertEquals(NetworkType.CONNECTED, captured!!.workSpec.constraints.requiredNetworkType)
    }
}
