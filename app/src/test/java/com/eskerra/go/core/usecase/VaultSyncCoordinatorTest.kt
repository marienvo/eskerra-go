package com.eskerra.go.core.usecase

import com.eskerra.go.core.model.DurableSyncRecord
import com.eskerra.go.core.model.DurableSyncStatus
import com.eskerra.go.core.repository.VaultSyncScheduler
import com.eskerra.go.data.sync.FakeSyncStateRepository
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultSyncCoordinatorTest {

    private var now = 1_000_000L
    private val state = FakeSyncStateRepository()
    private val scheduler = RecordingScheduler()
    private val foreground = AtomicBoolean(true)
    private val coordinator =
        VaultSyncCoordinator({ listOf(state) }, scheduler, { now }, foreground)

    @Test
    fun savesShortlyAfterEachOther_onlyMoveTheTimer() = runTest {
        repeat(5) {
            coordinator.requestAfterWrite()
            now += 5_000L
        }

        assertEquals(List(5) { 30_000L }, scheduler.debounced)
        assertEquals(0, scheduler.immediate)
    }

    @Test
    fun continuousSaving_stillPushesWithinTwoMinutes() = runTest {
        val start = now
        repeat(10) {
            coordinator.requestAfterWrite()
            now += 20_000L
        }

        assertEquals(start + 120_000L, state.getRecord().pushDueAtEpochMs)
        assertTrue(scheduler.immediate > 0)
    }

    @Test
    fun leavingTheApp_pushesWhatIsWaitingAtOnce() = runTest {
        coordinator.requestAfterWrite()

        coordinator.onLeftApp()

        assertEquals(1, scheduler.immediate)
        assertEquals(1, scheduler.cancelled)
    }

    @Test
    fun leavingTheApp_duringABackoff_retriesAtOnce() = runTest {
        coordinator.requestAfterWrite()
        state.updateStatus(DurableSyncStatus.Retrying("offline", now + 600_000L))

        coordinator.onLeftApp()

        assertEquals(1, scheduler.immediate)
    }

    @Test
    fun leavingTheApp_withNothingPending_doesNothing() = runTest {
        coordinator.onLeftApp()

        assertEquals(0, scheduler.immediate)
    }

    @Test
    fun saveThatFinishesAfterLeaving_isPushedAtOnce() = runTest {
        coordinator.onLeftApp()

        coordinator.requestAfterWrite()

        assertEquals(1, scheduler.immediate)
        assertEquals(emptyList<Long>(), scheduler.debounced)
    }

    @Test
    fun saveDuringARunningSync_isPushedAfterIt() = runTest {
        coordinator.requestNow()
        state.updateStatus(DurableSyncStatus.Running("Pushing", now))
        coordinator.requestAfterWrite()
        state.markGenerationCompleted(1L, now)
        scheduler.debounced.clear()

        coordinator.onSyncFinished()

        assertEquals(1, scheduler.debounced.size)
    }

    private class RecordingScheduler : VaultSyncScheduler {
        var immediate = 0
        var cancelled = 0
        val debounced = mutableListOf<Long>()

        override fun scheduleSync() {
            immediate++
        }

        override fun scheduleDebouncedSync(delayMs: Long) {
            debounced += delayMs
        }

        override fun cancelDebouncedSync() {
            cancelled++
        }

        override fun cancelSync() = Unit
        override suspend fun reconcile() = Unit
    }

    @Test
    fun everyRepositoryIsAskedToSync_andTheCallerGetsTheActiveGeneration() = runTest {
        val other = FakeSyncStateRepository(DurableSyncRecord(requestedGeneration = 8L))
        val generations = mutableListOf<Long>()

        coordinatorOf(state, other).requestAfterWrite { generations += it }

        assertEquals(listOf(1L), generations)
        assertEquals(9L, other.getRecord().requestedGeneration)
        assertEquals(1, scheduler.debounced.size)
    }

    @Test
    fun aRepositoryThatKeepsFailingDoesNotUndoTheBundling() = runTest {
        val broken = FakeSyncStateRepository()
        broken.markGenerationRequested(now, 0L)
        broken.updateStatus(DurableSyncStatus.Blocked("Broken."))
        now += 600_000L

        coordinatorOf(state, broken).requestAfterWrite()

        assertEquals(0, scheduler.immediate)
        assertEquals(listOf(30_000L), scheduler.debounced)
    }

    @Test
    fun withoutAnyRemoteNothingIsScheduled() = runTest {
        coordinatorOf().requestNow()
        coordinatorOf().requestAfterWrite()

        assertEquals(0, scheduler.immediate)
        assertTrue(scheduler.debounced.isEmpty())
    }

    @Test
    fun aBlockedRepositoryDoesNotKeepWorkGoing() = runTest {
        state.markGenerationRequested(now, 0L)
        state.updateStatus(DurableSyncStatus.Blocked("Broken."))

        coordinatorOf(state).onSyncFinished()

        assertEquals(0, scheduler.immediate)
    }

    /** Work queued behind a retry waits for its backoff, which can take hours. */
    @Test
    fun aRequestDuringTheSyncIsNotHeldUpByTheRetryOfAnother() = runTest {
        val offline = FakeSyncStateRepository()
        offline.markGenerationRequested(now, 0L)
        offline.updateStatus(DurableSyncStatus.Retrying("offline", now + 600_000L))
        state.markGenerationRequested(now, 0L)

        coordinatorOf(state, offline).onSyncFinished(retrying = true)

        assertEquals(0, scheduler.immediate)
        assertEquals(listOf(5_000L), scheduler.debounced)
    }

    private fun coordinatorOf(vararg states: FakeSyncStateRepository) =
        VaultSyncCoordinator({ states.toList() }, scheduler, { now }, foreground)
}
