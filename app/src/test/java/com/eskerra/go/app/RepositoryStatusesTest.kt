package com.eskerra.go.app

import com.eskerra.go.core.model.DurableSyncRecord
import com.eskerra.go.core.model.SYNC_DOT_GRACE_MS
import com.eskerra.go.core.model.SyncDot
import com.eskerra.go.core.model.SyncSituation
import com.eskerra.go.core.model.requested
import com.eskerra.go.data.workspace.StoredRepositories
import com.eskerra.go.data.workspace.repositoryA
import com.eskerra.go.data.workspace.repositoryB
import com.eskerra.go.feature.repositories.RepositoryStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RepositoryStatusesTest {
    private val local = repositoryA.copy(remoteUri = null)
    private val stored =
        flowOf(StoredRepositories(listOf(local, repositoryB), local.relativePath))

    @Test
    fun everyRepositoryHasItsOwnStatus() = runTest {
        val blocked = DurableSyncRecord(actionRequired = "Broken.")

        val statuses = repositoryStatuses(stored, { flowOf(blocked) }, online = true).first()

        assertEquals(
            listOf(
                RepositoryStatus(local, true, SyncSituation.NotSetUp),
                RepositoryStatus(repositoryB, false, SyncSituation.ActionRequired("Broken."))
            ),
            statuses
        )
        assertEquals(1, statuses.othersWithProblem().size)
    }

    @Test
    fun aPushThatStaysAwayShowsByTimeAlone() = runTest {
        val waiting = DurableSyncRecord().requested(nowEpochMs = 0L, delayMs = 0L)

        val seen = repositoryStatuses(stored, { flowOf(waiting) }, true) { currentTime }
            .take(2).toList().map { it.last().situation }

        assertEquals(listOf(SyncSituation.Syncing, SyncSituation.Overdue(0L)), seen)
        assertEquals(SYNC_DOT_GRACE_MS, currentTime)
    }

    @Test
    fun theDotOnMoreIsTheWorstOfAll() {
        fun other(situation: SyncSituation) = RepositoryStatus(repositoryB, false, situation)
        fun dot(own: SyncSituation, vararg others: RepositoryStatus) =
            ShellSyncIndicatorState(own, others.toList()).worstDot()
        val fine = SyncSituation.Synced(1L)

        assertEquals(SyncDot.None, dot(fine))
        assertEquals(SyncDot.Yellow, dot(fine, other(SyncSituation.Failed(0L))))
        assertEquals(SyncDot.Red, dot(SyncSituation.Offline(0L), other(ACTION)))
        assertEquals(SyncDot.Red, dot(ACTION, other(fine)))
    }

    @Test
    fun theViewModelsOfARepositoryEndOnceAnotherIsActive() {
        val stores = RepositoryViewModelStores()
        val a = stores.ownerOf("a")

        assertSame(a, stores.ownerOf("a"))
        stores.ownerOf("b")
        stores.keepOnly("b")

        assertNotSame(a, stores.ownerOf("a"))
    }

    private companion object {
        val ACTION = SyncSituation.ActionRequired("Broken.")
    }
}
