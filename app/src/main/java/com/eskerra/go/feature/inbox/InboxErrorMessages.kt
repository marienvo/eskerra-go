package com.eskerra.go.feature.inbox

import com.eskerra.go.core.model.DeleteInboxNoteError
import com.eskerra.go.core.model.DeleteInboxNoteException
import com.eskerra.go.core.model.NoteIndexError
import com.eskerra.go.core.model.NoteIndexException
import com.eskerra.go.core.usecase.DeleteInboxNotes

internal fun mapScanFailure(error: Throwable): String {
    val indexError = (error as? NoteIndexException)?.error
    return when (indexError) {
        is NoteIndexError.InvalidWorkspacePath -> InboxViewModel.WORKSPACE_UNAVAILABLE_MESSAGE
        is NoteIndexError.WorkspaceMissing -> InboxViewModel.WORKSPACE_MISSING_MESSAGE
        is NoteIndexError.ScanFailed, null -> InboxViewModel.SCAN_ERROR_MESSAGE
    }
}

internal fun mapDeleteFailure(error: Throwable): String {
    val deleteError = (error as? DeleteInboxNoteException)?.error
    return when (deleteError) {
        DeleteInboxNoteError.NotInInbox -> DeleteInboxNotes.NOT_IN_INBOX_MESSAGE
        DeleteInboxNoteError.StaleEntry -> DeleteInboxNotes.STALE_ENTRY_MESSAGE
        DeleteInboxNoteError.InvalidWorkspacePath ->
            InboxViewModel.WORKSPACE_UNAVAILABLE_MESSAGE
        DeleteInboxNoteError.WorkspaceMissing -> InboxViewModel.WORKSPACE_MISSING_MESSAGE
        is DeleteInboxNoteError.DeleteFailed,
        is DeleteInboxNoteError.RegistryRefreshFailed,
        null -> InboxViewModel.DELETE_ERROR_MESSAGE
    }
}
