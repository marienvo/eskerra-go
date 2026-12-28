package com.eskerra.go.feature.board

import com.eskerra.go.core.board.Board
import com.eskerra.go.core.board.BoardNote
import com.eskerra.go.core.board.BoardOrder
import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BoardViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val loads = mutableListOf<MutableSharedFlow<Board?>>()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** Stands for the screen: the Board is read only while its state is collected. */
    private fun TestScope.viewModel(load: () -> Flow<Board?> = ::nextLoad) =
        BoardViewModel({ load() }, dispatcher = dispatcher).also { vm ->
            backgroundScope.launch(dispatcher) { vm.uiState.collect {} }
        }

    private fun nextLoad(): Flow<Board?> = MutableSharedFlow<Board?>().also { loads += it }

    private fun board(vararg names: String, order: List<String> = emptyList(), at: Long? = null) =
        Board(
            BoardRef("B"),
            BoardOrder(order),
            names.map { BoardNote(NoteSummary(NoteId("B/$it.md"), it, "", false), null, at) }
        )

    private fun BoardViewModel.content() = uiState.value as BoardUiState.Content
    private fun BoardViewModel.names() = content().notes.map { it.stem }
    private suspend fun publish(board: Board?) = loads.last().emit(board)

    @Test
    fun theStoredOrderHoldsAndDatesFollow() = runTest {
        val vm = viewModel()
        assertEquals(BoardUiState.Loading, vm.uiState.value)

        publish(board("a", "b", order = listOf("b", "a")))
        assertEquals(listOf("b", "a"), vm.names())

        publish(board("a", "b", order = listOf("b", "a"), at = 7L))
        assertEquals(listOf("b", "a"), vm.names())
        assertEquals(7L, vm.content().notes.first().changedAtEpochMillis)
    }

    @Test
    fun recentHasTheCardsBeforeItIsShown_andFollowsWhatIsOpenedWhileCovered() = runTest {
        val recent = MutableStateFlow(listOf(NoteId("B/a.md"), NoteId("B/b.md")))
        val vm = BoardViewModel({ nextLoad() }, recent, dispatcher)
        fun recentNames() = (vm.recentState.value as BoardUiState.Content).notes.map { it.stem }
        val home = backgroundScope.launch(dispatcher) { vm.uiState.collect {} }
        publish(board("a", "b", "c"))
        assertEquals(listOf("a", "b"), recentNames())

        home.cancel()
        recent.value = recent.value.reversed()
        assertEquals(listOf("b", "a"), recentNames())

        backgroundScope.launch(dispatcher) { vm.recentState.collect {} }
        publish(board("b", "c"))
        assertEquals(listOf("b"), recentNames())
        assertEquals(listOf("b", "c"), vm.names())
    }

    @Test
    fun aMovedRefreshSignalLoadsAnewAndDropsTheOldLoad() = runTest {
        val vm = viewModel()
        vm.onRefreshSignal(4)
        vm.onRefreshSignal(4)
        assertEquals(1, loads.size)
        publish(board("old"))

        vm.onRefreshSignal(5)
        assertEquals(2, loads.size)
        publish(board("new"))
        loads.first().emit(board("late"))

        assertEquals(listOf("new"), vm.names())
    }

    @Test
    fun aBoardThatDisappearsIsMissing() = runTest {
        val vm = viewModel()
        publish(board("a"))
        publish(null)

        assertEquals(BoardUiState.Missing, vm.uiState.value)
    }

    @Test
    fun aFailureShowsOnlyWhenThereAreNoCards() = runTest {
        var failing = true
        val vm = viewModel {
            flow { if (failing) error("disk") else emit(board("a")) }
        }
        assertEquals(BoardUiState.Error, vm.uiState.value)

        failing = false
        vm.reload()
        assertEquals(listOf("a"), vm.names())

        failing = true
        vm.reload()
        assertTrue(vm.uiState.value is BoardUiState.Content)
    }

    @Test
    fun aBoardNobodyShowsStopsReadingAndReadsAgainOnReturn() = runTest {
        val vm = BoardViewModel({ nextLoad() }, dispatcher = dispatcher)
        val screen = backgroundScope.launch(dispatcher) { vm.uiState.collect {} }
        publish(board("a"))

        screen.cancel()
        assertEquals(0, loads.last().subscriptionCount.value)

        backgroundScope.launch(dispatcher) { vm.uiState.collect {} }
        assertEquals(2, loads.size)
        assertEquals(listOf("a"), vm.names())
    }

    @Test
    fun versionHistoryWaitsForTheLaunchToBeOver() = runTest {
        var read = false
        val vm = BoardViewModel(
            { awaitHistory ->
                flow {
                    emit(board("a"))
                    awaitHistory()
                    read = true
                }
            },
            dispatcher = dispatcher
        )
        backgroundScope.launch(dispatcher) { vm.uiState.collect {} }
        assertEquals(false, read)

        vm.allowHistory()

        assertEquals(true, read)
    }
}
