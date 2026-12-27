package com.eskerra.go.feature.board

import com.eskerra.go.core.board.Board
import com.eskerra.go.core.board.BoardNote
import com.eskerra.go.core.board.BoardOrder
import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.core.board.BoardSort
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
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
        BoardViewModel({ load() }, dispatcher).also { vm ->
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
    fun theStoredOrderIsTheDefaultUntilTheUserPicks() = runTest {
        val vm = viewModel()
        assertEquals(BoardUiState.Loading, vm.uiState.value)

        publish(board("a", "b", order = listOf("b", "a")))
        assertEquals(listOf("b", "a"), vm.names())
        assertEquals(BoardSort.CUSTOM, vm.content().sort)

        vm.onSortChange(BoardSort.TITLE)
        assertEquals(listOf("a", "b"), vm.names())
    }

    @Test
    fun withoutAStoredOrderTitleIsTheDefault() = runTest {
        val vm = viewModel()
        publish(board("b", "a"))

        assertEquals(BoardSort.TITLE, vm.content().sort)
        assertEquals(false, vm.content().hasCustomOrder)
        assertEquals(listOf("a", "b"), vm.names())
    }

    @Test
    fun searchSurvivesNewDataAndDatesFollow() = runTest {
        val vm = viewModel()
        publish(board("bean", "pear"))
        vm.onQueryChange("bean")
        publish(board("bean", "pear", at = 7L))

        assertEquals(listOf("bean"), vm.names())
        assertEquals(2, vm.content().noteCount)
        assertEquals(7L, vm.content().notes.single().changedAtEpochMillis)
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
        val vm = BoardViewModel({ nextLoad() }, dispatcher)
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
            dispatcher
        )
        backgroundScope.launch(dispatcher) { vm.uiState.collect {} }
        assertEquals(false, read)

        vm.allowHistory()

        assertEquals(true, read)
    }
}
