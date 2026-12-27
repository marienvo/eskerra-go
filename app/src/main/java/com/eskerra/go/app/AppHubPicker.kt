package com.eskerra.go.app

import androidx.compose.runtime.Composable
import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.feature.todayhub.TodayHubPickerSheet
import com.eskerra.go.feature.todayhub.TodayHubUiState

/** Whether there is anything to switch to: another noteflow, or a Board. */
internal fun canSwitchWorkspace(state: TodayHubUiState?, boards: List<BoardRef>): Boolean =
    boards.isNotEmpty() || (state as? TodayHubUiState.Content)?.showHubPicker == true

@Composable
internal fun AppHubPicker(
    visible: Boolean,
    state: TodayHubUiState?,
    boards: List<BoardRef>,
    onSelectHub: (NoteId) -> Unit,
    onOpenBoard: (BoardRef) -> Unit,
    onDismiss: () -> Unit
) {
    if (!visible || !canSwitchWorkspace(state, boards)) return
    val content = state as? TodayHubUiState.Content
    TodayHubPickerSheet(
        hubs = content?.hubs.orEmpty(),
        activeHubId = content?.activeHubId,
        boards = boards,
        onPickHub = { picked ->
            onDismiss()
            onSelectHub(picked)
        },
        onPickBoard = { picked ->
            onDismiss()
            onOpenBoard(picked)
        },
        onDismiss = onDismiss
    )
}
