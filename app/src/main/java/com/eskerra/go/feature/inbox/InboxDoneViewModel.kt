package com.eskerra.go.feature.inbox

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.eskerra.go.core.inbox.InboxEntry
import com.eskerra.go.core.usecase.MarkDoneResult
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class InboxDoneState(
    /** [InboxEntry.key] of each selected row that can be marked done. */
    val selected: Set<String> = emptySet(),
    val isMarking: Boolean = false,
    val error: String? = null
)

/** Owns the selection of rows that are marked done rather than deleted. */
class InboxDoneViewModel(
    private val markEntriesDone: suspend (List<InboxEntry>) -> MarkDoneResult
) : ViewModel() {

    private val _state = MutableStateFlow(InboxDoneState())
    val state: StateFlow<InboxDoneState> = _state.asStateFlow()

    private val changedChannel = Channel<List<String>>(Channel.UNLIMITED)

    /** Paths of changed notes, for sync and search. */
    val mutations: Flow<List<String>> = changedChannel.receiveAsFlow()

    fun toggle(key: String) {
        if (_state.value.isMarking) return
        _state.update {
            val selected = if (key in it.selected) it.selected - key else it.selected + key
            it.copy(selected = selected, error = null)
        }
    }

    fun clear() {
        _state.update { it.copy(selected = emptySet(), error = null) }
    }

    /** [shown] is the list on screen; a selected row that left it is ignored. */
    fun markDone(shown: List<InboxEntry>) {
        if (_state.value.isMarking) return
        val entries = shown.filter { it.key in _state.value.selected }
        if (entries.isEmpty()) return
        _state.update { it.copy(isMarking = true, error = null) }
        viewModelScope.launch {
            val result = withContext(NonCancellable) {
                markEntriesDone(entries).also { outcome ->
                    if (outcome.changedNotes.isNotEmpty()) {
                        changedChannel.trySend(outcome.changedNotes.map { it.value })
                    }
                }
            }
            _state.value = InboxDoneState(
                selected = result.failed,
                error = "Could not mark all selected rows done."
                    .takeIf { result.failed.isNotEmpty() }
            )
        }
    }

    companion object {
        fun factory(
            markEntriesDone: suspend (List<InboxEntry>) -> MarkDoneResult
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                InboxDoneViewModel(markEntriesDone) as T
        }
    }
}
