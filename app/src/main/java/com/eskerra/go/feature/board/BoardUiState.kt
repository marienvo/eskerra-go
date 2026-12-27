package com.eskerra.go.feature.board

import com.eskerra.go.core.board.BoardNote
import com.eskerra.go.core.board.BoardSort

sealed interface BoardUiState {
    data object Loading : BoardUiState

    /** The folder has no Board marker any more. */
    data object Missing : BoardUiState

    data object Error : BoardUiState

    data class Content(
        val noteCount: Int,
        /** What matches the search, in the order of [sort]. */
        val notes: List<BoardNote>,
        val sort: BoardSort,
        val hasCustomOrder: Boolean,
        val orderUnreadable: Boolean
    ) : BoardUiState
}
