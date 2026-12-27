package com.eskerra.go.feature.workspace

import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.core.repository.ActiveBoardStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ActiveWorkspaceViewModelTest {
    private val ideas = BoardRef("Topics/Ideas")

    private class Store(initial: String? = null) : ActiveBoardStore {
        val read = CompletableDeferred(initial)
        val saved = mutableListOf<String?>()

        override suspend fun readBoard(): String? = read.await()

        override suspend fun saveBoard(directory: String?) {
            saved += directory
        }
    }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun withoutAStoreHomeIsTheNoteflow() {
        assertEquals(ActiveWorkspace.Noteflow, ActiveWorkspaceViewModel(null).active.value)
    }

    @Test
    fun theStoredBoardComesBack() = runTest {
        val vm = ActiveWorkspaceViewModel(Store(ideas.directory))

        assertEquals(ActiveWorkspace.Board(ideas, restored = true), vm.active.value)
    }

    @Test
    fun switchingIsStored() = runTest {
        val store = Store()
        val vm = ActiveWorkspaceViewModel(store)

        vm.showBoard(ideas)
        vm.showNoteflow()
        vm.showNoteflow()

        assertEquals(listOf(ideas.directory, null), store.saved)
    }

    @Test
    fun aChoiceMadeWhileReadingWins() = runTest {
        val store = object : ActiveBoardStore {
            val read = CompletableDeferred<String?>()
            override suspend fun readBoard() = read.await()
            override suspend fun saveBoard(directory: String?) = Unit
        }
        val vm = ActiveWorkspaceViewModel(store)

        vm.showNoteflow()
        store.read.complete(ideas.directory)

        assertEquals(ActiveWorkspace.Noteflow, vm.active.value)
    }

    @Test
    fun onlyARestoredBoardThatIsGoneGivesWayToTheNoteflow() = runTest {
        val picked = ActiveWorkspaceViewModel(null).apply { showBoard(ideas) }
        picked.onBoardMissing(ideas)
        assertEquals(ActiveWorkspace.Board(ideas), picked.active.value)

        val store = Store(ideas.directory)
        val restored = ActiveWorkspaceViewModel(store)
        restored.onBoardMissing(ideas)
        assertEquals(ActiveWorkspace.Noteflow, restored.active.value)
        assertEquals(listOf<String?>(null), store.saved)
    }
}
