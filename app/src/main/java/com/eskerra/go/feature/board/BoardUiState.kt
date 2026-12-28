package com.eskerra.go.feature.board

import com.eskerra.go.core.board.BoardNote

sealed interface BoardUiState {
    data object Loading : BoardUiState

    /** The folder has no Board marker any more. */
    data object Missing : BoardUiState

    data object Error : BoardUiState

    data class Content(
        /** In the order they are shown. */
        val notes: List<BoardNote>,
        val orderUnreadable: Boolean
    ) : BoardUiState
}
