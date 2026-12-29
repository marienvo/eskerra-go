package com.eskerra.go.feature.repositories

import com.eskerra.go.data.workspace.repositoryB
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RepositoriesViewModelTest {
    private val removed = mutableListOf<String>()
    private val count = CompletableDeferred<Int?>()
    private var result = Result.success(Unit)
    private lateinit var viewModel: RepositoriesViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        viewModel = RepositoriesViewModel(
            countUnpushed = { count.await() },
            remove = {
                removed += it
                result
            }
        )
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun nothingIsRemovedBeforeTheUserKnowsWhatIsLost() = runTest {
        viewModel.askToRemove(repositoryB)
        viewModel.confirm()
        assertTrue(removed.isEmpty())

        count.complete(3)
        assertEquals(RemovalLoss.Notes(3), viewModel.uiState.value.loss)
        viewModel.confirm()

        assertEquals(listOf(repositoryB.relativePath), removed)
        assertEquals(RepositoriesUiState(), viewModel.uiState.value)
    }

    @Test
    fun aFailedCountIsNotTakenForZero() = runTest {
        viewModel.askToRemove(repositoryB)
        count.complete(null)

        assertEquals(RemovalLoss.Unknown, viewModel.uiState.value.loss)
        assertTrue(removalText(RemovalLoss.Unknown).startsWith("Could not check"))
    }

    @Test
    fun withoutARemoteEverythingIsLost() = runTest {
        viewModel.askToRemove(repositoryB.copy(remoteUri = null))

        assertEquals(RemovalLoss.Everything, viewModel.uiState.value.loss)
    }

    @Test
    fun cancellingRemovesNothing() = runTest {
        viewModel.askToRemove(repositoryB)
        viewModel.dismiss()
        count.complete(0)
        viewModel.confirm()

        assertNull(viewModel.uiState.value.confirming)
        assertTrue(removed.isEmpty())
    }

    @Test
    fun aFailureIsShown() = runTest {
        result = Result.failure(IllegalStateException("busy"))
        count.complete(0)
        viewModel.askToRemove(repositoryB)
        viewModel.confirm()

        assertEquals("Could not remove \"B\".", viewModel.uiState.value.errorMessage)
        assertNull(viewModel.uiState.value.removing)
    }
}
