package com.eskerra.go.core.usecase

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
    private val coordinator = VaultSyncCoordinator(state, scheduler, { now }, foreground)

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
}
