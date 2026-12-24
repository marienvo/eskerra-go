package com.eskerra.go.feature.sync

import com.eskerra.go.core.model.DurableSyncStatus
import com.eskerra.go.core.model.SafeSyncDiagnostic
import com.eskerra.go.core.model.SyncPreflightSummary
import com.eskerra.go.core.model.SyncStatusState
import com.eskerra.go.core.model.SyncStatusSummary
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.data.sync.FakeSyncStateRepository
import com.eskerra.go.data.sync.FakeVaultSyncScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** A finished sync must be reported even when the collector never saw it running. */
@OptIn(ExperimentalCoroutinesApi::class)
class AppSyncCompletionTest {
    private val repository = FakeSyncStateRepository()

    @After
    fun resetDispatcher() = Dispatchers.resetMain()

    @Test
    fun firstObservedRecord_reportsNothing() = runTest {
        val viewModel = observingViewModel()

        assertNull(completionOf(viewModel))
    }

    @Test
    fun syncedToSynced_reportsCompletion() = runTest {
        val viewModel = observingViewModel()

        repository.updateStatus(DurableSyncStatus.Synced(2_000L))
        advanceUntilIdle()

        assertNotNull(completionOf(viewModel))
    }

    @Test
    fun retryingToSynced_reportsCompletion() = runTest {
        repository.updateStatus(DurableSyncStatus.Retrying("offline", 1_000L))
        val viewModel = observingViewModel()

        repository.updateStatus(DurableSyncStatus.Synced(2_000L))
        advanceUntilIdle()

        assertNotNull(completionOf(viewModel))
    }

    @Test
    fun completionWithANewerRequestStillPending_reportsCompletion() = runTest {
        val first = repository.markGenerationRequested()
        repository.markGenerationRequested()
        val viewModel = observingViewModel()

        repository.markGenerationCompleted(first, 2_000L)
        advanceUntilIdle()

        assertNotNull(completionOf(viewModel))
    }

    private suspend fun completionOf(viewModel: AppSyncViewModel): WorkspaceConfig? =
        withTimeoutOrNull(1) { viewModel.syncCompletions.first() }

    private fun TestScope.observingViewModel(): AppSyncViewModel {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val status = SyncStatusSummary(SyncStatusState.Clean, "main", 0, 0, 0, "Up to date.")
        val viewModel = AppSyncViewModel(
            config = WorkspaceConfig("Test", "vault", "file:///remote.git", "main", 1),
            loadSyncStatus = { status },
            refreshRemoteSyncStatus = { status },
            buildSyncPreflight = {
                SyncPreflightSummary(
                    true, null, true, true, false, 0, 0, 0, 0, 0, 0, 0, false, ""
                )
            },
            buildSafeSyncDiagnostic = { SafeSyncDiagnostic("main", null, 0, 0, 0, 0, null) },
            syncStateRepository = repository,
            vaultSyncScheduler = FakeVaultSyncScheduler(repository)
        )
        viewModel.reconcileOnBoot()
        advanceUntilIdle()
        return viewModel
    }
}
