package com.eskerra.go.feature.board

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.eskerra.go.core.board.Board
import com.eskerra.go.core.board.BoardNote
import com.eskerra.go.core.board.BoardNotes
import com.eskerra.go.core.model.NoteId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * One Board, for the Board itself and for Recent: sharing the cards lets either tab show them at
 * once. [load] keeps following the note registry; [reload] starts it anew. It reads only while one
 * of the two is shown, so the Boards visited earlier cost nothing. [load] gets the wait that holds
 * version history back until [allowHistory].
 *
 * [recent] is followed also while both are covered: a note opened then is in place before the
 * screen is back.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BoardViewModel(
    private val load: (awaitHistory: suspend () -> Unit) -> Flow<Board?>,
    recent: Flow<List<NoteId>> = flowOf(emptyList()),
    dispatcher: CoroutineDispatcher = Dispatchers.Default
) : ViewModel() {

    private sealed interface Loaded {
        data object Waiting : Loaded
        data class Found(val board: Board) : Loaded
        data object Missing : Loaded
        data object Failed : Loaded
    }

    private val reloads = MutableStateFlow(0)
    private val historyAllowed = MutableStateFlow(false)
    private var lastRefreshSignal: Int? = null

    private val loaded = MutableStateFlow<Loaded>(Loaded.Waiting)
    private val state = MutableStateFlow<BoardUiState>(BoardUiState.Loading)
    val uiState: StateFlow<BoardUiState> = state

    private val recentCards = MutableStateFlow<BoardUiState>(BoardUiState.Loading)
    val recentState: StateFlow<BoardUiState> = recentCards

    init {
        viewModelScope.launch {
            combine(state.subscriptionCount, recentCards.subscriptionCount) { a, b -> a + b > 0 }
                .distinctUntilChanged()
                .flatMapLatest { shown -> if (shown) loads() else emptyFlow() }
                .flowOn(dispatcher)
                .collect { next ->
                    // A failed reload keeps the cards that are on screen.
                    if (next != Loaded.Failed || loaded.value !is Loaded.Found) loaded.value = next
                }
        }
        viewModelScope.launch {
            loaded.map { stateOf(it) { board -> BoardNotes.arrange(board.notes, board.order) } }
                .flowOn(dispatcher)
                .collect { state.value = it }
        }
        viewModelScope.launch {
            combine(loaded, recent) { now, ids ->
                stateOf(now) { board -> BoardNotes.recent(board.notes, ids) }
            }.flowOn(dispatcher).collect { recentCards.value = it }
        }
    }

    private fun loads(): Flow<Loaded> = reloads.flatMapLatest {
        load { historyAllowed.first { it } }
            .map { board -> board?.let { Loaded.Found(it) } ?: Loaded.Missing }
            .catch { emit(Loaded.Failed) }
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

    private fun stateOf(loaded: Loaded, pick: (Board) -> List<BoardNote>) = when (loaded) {
        Loaded.Waiting -> BoardUiState.Loading
        Loaded.Missing -> BoardUiState.Missing
        Loaded.Failed -> BoardUiState.Error
        is Loaded.Found -> BoardUiState.Content(
            notes = pick(loaded.board),
            orderUnreadable = loaded.board.order.isUnreadable
        )
    }

    companion object {
        fun factory(create: () -> BoardViewModel): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
            }
    }
}
