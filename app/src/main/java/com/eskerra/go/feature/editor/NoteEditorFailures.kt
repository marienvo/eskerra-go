package com.eskerra.go.feature.editor

import com.eskerra.go.core.model.CreateNoteError
import com.eskerra.go.core.model.CreateNoteException
import com.eskerra.go.core.model.NoteContentError
import com.eskerra.go.core.model.NoteContentException
import com.eskerra.go.core.model.NoteWriteError
import com.eskerra.go.core.model.NoteWriteException
import com.eskerra.go.core.model.SaveNoteError
import com.eskerra.go.core.model.SaveNoteException

internal fun mapLoadFailure(error: Throwable): NoteEditorUiState {
    val contentError = (error as? NoteContentException)?.error
    return when (contentError) {
        NoteContentError.InvalidNoteId -> NoteEditorUiState.InvalidNoteId
        NoteContentError.NotFound -> NoteEditorUiState.NotFound
        NoteContentError.InvalidWorkspacePath ->
            NoteEditorUiState.Error(NoteEditorViewModel.WORKSPACE_UNAVAILABLE_MESSAGE)
        NoteContentError.WorkspaceMissing ->
            NoteEditorUiState.Error(NoteEditorViewModel.WORKSPACE_MISSING_MESSAGE)
        is NoteContentError.ReadFailed,
        null -> NoteEditorUiState.Error(NoteEditorViewModel.LOAD_ERROR_MESSAGE)
    }
}

internal val Throwable.isChangedOnDisk: Boolean
    get() = (this as? SaveNoteException)?.error == SaveNoteError.ChangedOnDisk

internal fun mapSaveFailure(error: Throwable): String {
    val saveError = (error as? SaveNoteException)?.error
    return when (saveError) {
        SaveNoteError.ReadOnlyNote -> NoteEditorViewModel.SAVE_ERROR_MESSAGE
        SaveNoteError.NotUtf8 -> NoteEditorViewModel.NOT_UTF8_MESSAGE
        SaveNoteError.ChangedOnDisk -> NoteEditorViewModel.CHANGED_ON_DISK_MESSAGE
        SaveNoteError.NotFound -> "This note is no longer in the workspace."
        SaveNoteError.InvalidNoteId -> "This note path is not valid."
        SaveNoteError.InvalidWorkspacePath -> NoteEditorViewModel.WORKSPACE_UNAVAILABLE_MESSAGE
        SaveNoteError.WorkspaceMissing -> NoteEditorViewModel.WORKSPACE_MISSING_MESSAGE
        is SaveNoteError.RegistryRefreshFailed -> NoteEditorViewModel.REGISTRY_REFRESH_ERROR_MESSAGE
        is SaveNoteError.WriteFailed, null -> NoteEditorViewModel.SAVE_ERROR_MESSAGE
    }
}

internal fun mapDeleteFailure(error: Throwable): String =
    when ((error as? NoteWriteException)?.error) {
        NoteWriteError.InvalidWorkspacePath -> NoteEditorViewModel.WORKSPACE_UNAVAILABLE_MESSAGE
        NoteWriteError.WorkspaceMissing -> NoteEditorViewModel.WORKSPACE_MISSING_MESSAGE
        else -> NoteEditorViewModel.DELETE_ERROR_MESSAGE
    }

internal fun mapCreateFailure(error: Throwable): String {
    val createError = (error as? CreateNoteException)?.error
    return when (createError) {
        CreateNoteError.InvalidWorkspacePath,
        CreateNoteError.WorkspaceMissing,
        is CreateNoteError.WriteFailed,
        null -> CreateInboxNoteViewModel.CREATE_ERROR_MESSAGE
    }
}
