package com.eskerra.go.feature.board

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.eskerra.go.core.board.Board
import com.eskerra.go.core.board.BoardNotes
import com.eskerra.go.core.board.BoardSort
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.runningReduce
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/**
 * One Board. [load] keeps following the note registry; [reload] starts it anew. It reads only
 * while the Board is shown, so the Boards visited earlier cost nothing. [load] gets the wait that
 * holds version history back until [allowHistory].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BoardViewModel(
    private val load: (awaitHistory: suspend () -> Unit) -> Flow<Board?>,
    dispatcher: CoroutineDispatcher = Dispatchers.Default
) : ViewModel() {

    private sealed interface Loaded {
        data class Found(val board: Board) : Loaded
        data object Missing : Loaded
        data object Failed : Loaded
    }

    private val reloads = MutableStateFlow(0)
    private val historyAllowed = MutableStateFlow(false)
    private var lastRefreshSignal: Int? = null

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    /** Null until the user picks one: then the stored order decides. */
    private val pickedSort = MutableStateFlow<BoardSort?>(null)

    private val loaded: Flow<Loaded> = reloads
        .flatMapLatest {
            load { historyAllowed.first { it } }.map { board ->
                board?.let { Loaded.Found(it) }
                    ?: Loaded.Missing
            }
                .catch { emit(Loaded.Failed) }
        }
        // A failed reload keeps the cards that are on screen.
        .runningReduce { shown, next ->
            if (next == Loaded.Failed && shown is Loaded.Found) shown else next
        }

    val uiState: StateFlow<BoardUiState> =
        combine(loaded, _query, pickedSort) { loaded, query, picked ->
            when (loaded) {
                Loaded.Missing -> BoardUiState.Missing
                Loaded.Failed -> BoardUiState.Error
                is Loaded.Found -> contentOf(loaded.board, query, picked)
            }
        }.flowOn(
            dispatcher
        ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(), BoardUiState.Loading)

    fun onQueryChange(value: String) {
        _query.value = value
    }

    fun onSortChange(sort: BoardSort) {
        pickedSort.value = sort
    }

    fun reload() = reloads.update { it + 1 }

    /** Version history is Git work, so it starts only once the launch is over. */
    fun allowHistory() {
        historyAllowed.value = true
    }

    /**
     * Reloads when the app's refresh counter moved, also while a note covered the Board. A new
     * card order alone does not change the registry, so [load] cannot see it.
     */
    fun onRefreshSignal(signal: Int) {
        val previous = lastRefreshSignal
        lastRefreshSignal = signal
        if (previous != null && previous != signal) reload()
    }

    private fun contentOf(board: Board, query: String, picked: BoardSort?): BoardUiState.Content {
        val hasCustomOrder = board.order.stems.isNotEmpty()
        val sort = when {
            hasCustomOrder -> picked ?: BoardSort.CUSTOM
            picked == BoardSort.MODIFIED -> picked
            else -> BoardSort.TITLE
        }
        return BoardUiState.Content(
            noteCount = board.notes.size,
            notes = BoardNotes.sort(BoardNotes.filter(board.notes, query), sort, board.order),
            sort = sort,
            hasCustomOrder = hasCustomOrder,
            orderUnreadable = board.order.isUnreadable
        )
    }

    companion object {
        fun factory(
            load: (awaitHistory: suspend () -> Unit) -> Flow<Board?>
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = BoardViewModel(load) as T
        }
    }
}
