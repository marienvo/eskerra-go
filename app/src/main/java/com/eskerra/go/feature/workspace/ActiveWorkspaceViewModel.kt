package com.eskerra.go.feature.workspace

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.core.repository.ActiveBoardStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What Home shows. Which Noteflow is active stays with `TodayHubViewModel`. */
sealed interface ActiveWorkspace {
    /** The stored choice is not read yet. */
    data object Restoring : ActiveWorkspace

    data object Noteflow : ActiveWorkspace

    /** [restored] is true for a Board taken over from the previous run. */
    data class Board(val ref: BoardRef, val restored: Boolean = false) : ActiveWorkspace
}

/** Owns the choice between Noteflow and Board. Without a [store] it lasts for this run only. */
class ActiveWorkspaceViewModel(private val store: ActiveBoardStore?) : ViewModel() {

    private val _active = MutableStateFlow<ActiveWorkspace>(
        if (store == null) ActiveWorkspace.Noteflow else ActiveWorkspace.Restoring
    )
    val active: StateFlow<ActiveWorkspace> = _active.asStateFlow()

    init {
        if (store != null) {
            viewModelScope.launch {
                val directory = runCatching { store.readBoard() }.getOrNull()
                val restored = directory
                    ?.let { ActiveWorkspace.Board(BoardRef(it), restored = true) }
                    ?: ActiveWorkspace.Noteflow
                // A choice made while reading wins.
                _active.compareAndSet(ActiveWorkspace.Restoring, restored)
            }
        }
    }

    fun showBoard(ref: BoardRef) {
        _active.value = ActiveWorkspace.Board(ref)
        persist(ref.directory)
    }

    fun showNoteflow() {
        if (_active.value == ActiveWorkspace.Noteflow) return
        _active.value = ActiveWorkspace.Noteflow
        persist(null)
    }

    /** A Board from the previous run that is gone gives way to the last Noteflow. */
    fun onBoardMissing(ref: BoardRef) {
        val current = _active.value
        if (current is ActiveWorkspace.Board && current.ref == ref && current.restored) {
            showNoteflow()
        }
    }

    private fun persist(directory: String?) {
        val target = store ?: return
        viewModelScope.launch { runCatching { target.saveBoard(directory) } }
    }

    companion object {
        fun factory(store: ActiveBoardStore?): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    ActiveWorkspaceViewModel(store) as T
            }
    }
}
