package com.eskerra.go.feature.todayhub

import com.eskerra.go.core.model.NoteContentError
import com.eskerra.go.core.model.NoteContentException

internal fun messageFor(error: Throwable): String = when ((error as? NoteContentException)?.error) {
    NoteContentError.InvalidWorkspacePath ->
        TodayHubViewModel.WORKSPACE_UNAVAILABLE_MESSAGE
    NoteContentError.WorkspaceMissing -> TodayHubViewModel.WORKSPACE_MISSING_MESSAGE
    NoteContentError.NotFound,
    NoteContentError.InvalidNoteId,
    is NoteContentError.ReadFailed,
    null -> TodayHubViewModel.READ_ERROR_MESSAGE
}
