package com.eskerra.go.data.sync

import androidx.work.ListenableWorker.Result
import com.eskerra.go.core.model.DurableSyncRecord
import com.eskerra.go.core.model.DurableSyncStatus
import com.eskerra.go.core.model.SyncError
import com.eskerra.go.core.model.SyncException
import com.eskerra.go.core.model.SyncResult
import com.eskerra.go.core.model.SyncStatusState
import com.eskerra.go.core.model.SyncStatusSummary
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.data.git.JGitWorkspaceRepository
import com.eskerra.go.data.workspace.repositoryA
import com.eskerra.go.data.workspace.repositoryB
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** One worker run is for every repository. */
class VaultSyncWorkerRepositoriesTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val a = repositoryA.copy(remoteUri = "file:///remote/a")
    private val b = repositoryB.copy(remoteUri = "file:///remote/b")
    private val states = listOf(a, b).associate { it.relativePath to FakeSyncStateRepository() }
    private val stateA = states.getValue(a.relativePath)
    private val stateB = states.getValue(b.relativePath)
    private val scheduler = FakeVaultSyncScheduler()
    private val synced = mutableListOf<String>()

    @Before
    fun createRepositories() {
        listOf(a, b).forEach {
            val dir = File(temp.root, it.relativePath).apply { mkdirs() }
            JGitWorkspaceRepository().initOrOpen(dir).getOrThrow()
        }
    }

    private fun runtime(vararg repositories: WorkspaceConfig) =
        testSyncRuntime(temp.root, repositories.toList(), scheduler, states::getValue)

    private suspend fun SyncRuntime.run(failing: Map<String, SyncError> = emptyMap()) =
        VaultSyncWorker.performSync(this, setForegroundInfo = {}) { config, _, _ ->
            synced += config.name
            failing[config.name]?.let { kotlin.Result.failure(SyncException(it)) }
                ?: kotlin.Result.success(upToDate)
        }

    @Test
    fun theActiveRepositoryGoesFirst() = runTest {
        val runtime = runtime(a, b)
        runtime.workspaceStore.setActive(b.relativePath)
        runtime.coordinator.requestNow()

        assertEquals(Result.success(), runtime.run())

        assertEquals(listOf("B", "A"), synced)
        assertFalse(stateA.getRecord().isPending)
        assertFalse(stateB.getRecord().isPending)
    }

    @Test
    fun aBlockedRepositoryDoesNotHoldUpAnother() = runTest {
        val runtime = runtime(a, b)
        runtime.coordinator.requestNow()

        val result = runtime.run(mapOf("A" to SyncError.AuthenticationFailed))

        assertEquals(Result.success(), result)
        assertTrue(stateA.getRecord().status is DurableSyncStatus.Blocked)
        assertTrue(stateB.getRecord().status is DurableSyncStatus.Synced)
    }

    @Test
    fun aRetryLeavesOutWhatIsSyncedOrBlocked() = runTest {
        val runtime = runtime(a, b)
        runtime.coordinator.requestNow()
        val offline = mapOf("B" to SyncError.RemoteUnavailable)

        assertEquals(Result.retry(), runtime.run(offline))
        assertEquals(Result.success(), runtime.run())

        assertEquals(listOf("A", "B", "B"), synced)
    }

    @Test
    fun whenNoneCanSyncTheRunHasFailed() = runTest {
        val runtime = runtime(a, b)
        runtime.coordinator.requestNow()
        val rejected = SyncError.AuthenticationFailed

        assertEquals(Result.failure(), runtime.run(mapOf("A" to rejected, "B" to rejected)))
        assertEquals(listOf("A", "B"), synced)
    }

    @Test
    fun anActiveRepositoryWithoutRemoteDoesNotStopTheOthers() = runTest {
        val runtime = runtime(a.copy(remoteUri = null), b)
        runtime.coordinator.requestNow()

        assertEquals(Result.success(), runtime.run())

        assertEquals(listOf("B"), synced)
        assertEquals(DurableSyncRecord(), stateA.getRecord())
    }

    @Test
    fun aRepositoryRemovedMeanwhileIsLeftOut() = runTest {
        val runtime = runtime(a, b)
        runtime.coordinator.requestNow()

        VaultSyncWorker.performSync(runtime, setForegroundInfo = {}) { config, _, _ ->
            synced += config.name
            runBlocking { runtime.workspaceStore.remove(b.relativePath) }
            kotlin.Result.success(upToDate)
        }

        assertEquals(listOf("A"), synced)
    }

    private val upToDate = SyncResult(
        status = SyncStatusSummary(SyncStatusState.Clean, "main", 0, 0, 0, "Up to date."),
        committed = false,
        commitId = null,
        pushed = false,
        pulled = false,
        registryRefreshed = true
    )
}
