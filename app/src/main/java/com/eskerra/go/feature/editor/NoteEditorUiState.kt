package com.eskerra.go.feature.editor

import com.eskerra.go.core.model.EditableNote
import com.eskerra.go.core.model.GitStatusSummary

sealed interface NoteEditorUiState {
    data object Loading : NoteEditorUiState

    data class Content(
        val note: EditableNote,
        val draftMarkdown: String,
        val isDirty: Boolean,
        val isSaving: Boolean,
        val saveMessage: String?,
        val errorMessage: String?,
        /** `null` until it is known; the note is editable before that. */
        val gitStatus: GitStatusSummary?,
        val isDeleting: Boolean = false
    ) : NoteEditorUiState {
        /** A write runs, or has closed the note: until it fails nothing else may start. */
        val isBusy: Boolean get() = isSaving || isDeleting
    }

    data object NotFound : NoteEditorUiState

    data object InvalidNoteId : NoteEditorUiState

    data class Error(val message: String) : NoteEditorUiState
}

sealed interface CreateInboxUiState {
    data class Content(
        val draft: String,
        val isSaving: Boolean,
        val canSave: Boolean,
        val errorMessage: String?,
        /** What the last clear took away, until other text takes its place. */
        val clearedDraft: String? = null
    ) : CreateInboxUiState
}
