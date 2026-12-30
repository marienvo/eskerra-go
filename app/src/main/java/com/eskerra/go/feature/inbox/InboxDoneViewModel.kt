package com.eskerra.go.feature.inbox

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.eskerra.go.core.inbox.InboxEntry
import com.eskerra.go.core.inbox.InboxSnooze
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.usecase.MarkDoneResult
import com.eskerra.go.core.usecase.SnoozeInboxNotes
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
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

/** Owns the selection of rows that are marked done rather than deleted; dated notes also snooze. */
class InboxDoneViewModel(
    private val markEntriesDone: suspend (List<InboxEntry>) -> MarkDoneResult,
    private val snoozeNotes: suspend (List<NoteSummary>, Instant) -> SnoozeInboxNotes.Outcome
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
        change(shown.filter { it.key in _state.value.selected }) { entries ->
            val result = markEntriesDone(entries)
            announce(result.changedNotes)
            InboxDoneState(
                selected = result.failed,
                error = "Could not mark all selected rows done."
                    .takeIf { result.failed.isNotEmpty() }
            )
        }
    }

    /** Hides the selected dated notes until 09:00 on [date]; a selection with other rows stays. */
    fun snooze(shown: List<InboxEntry>, date: LocalDate) {
        val selected = shown.filter { it.key in _state.value.selected }
        val dated = selected.filterIsInstance<InboxEntry.DatedNote>()
        if (dated.size != selected.size) return
        if (date <= LocalDate.now()) {
            _state.update { it.copy(error = "Choose a date from tomorrow onward.") }
            return
        }
        change(dated) { entries ->
            val outcome = snoozeNotes(
                entries.map { it.note },
                InboxSnooze.until(date, ZoneId.systemDefault())
            )
            announce(outcome.succeeded)
            InboxDoneState(
                selected = entries.filter { it.noteId in outcome.failed }
                    .mapTo(mutableSetOf()) { it.key },
                error = "Could not snooze all selected notes."
                    .takeIf { outcome.failed.isNotEmpty() || outcome.refreshFailed }
            )
        }
    }

    /** One change at a time, which leaving the screen does not cut short. */
    private fun <T : InboxEntry> change(
        entries: List<T>,
        write: suspend (List<T>) -> InboxDoneState
    ) {
        if (_state.value.isMarking || entries.isEmpty()) return
        _state.update { it.copy(isMarking = true, error = null) }
        viewModelScope.launch {
            _state.value = withContext(NonCancellable) { write(entries) }
        }
    }

    private fun announce(changed: List<NoteId>) {
        if (changed.isNotEmpty()) changedChannel.trySend(changed.map { it.value })
    }

    companion object {
        fun factory(
            markEntriesDone: suspend (List<InboxEntry>) -> MarkDoneResult,
            snoozeNotes: suspend (List<NoteSummary>, Instant) -> SnoozeInboxNotes.Outcome
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                InboxDoneViewModel(markEntriesDone, snoozeNotes) as T
        }
    }
}
