package com.eskerra.go.feature.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.eskerra.go.app.LocalShellChromeInsets
import com.eskerra.go.app.ShellCornerButton
import com.eskerra.go.feature.todayhub.WorkspaceHeaderSpace
import com.eskerra.go.feature.todayhub.workspaceHeaderTopPadding
import com.eskerra.go.ui.DelayedProgressIndicator
import com.eskerra.go.ui.rememberLongWait

/**
 * Stateless markdown editor. Receives [NoteEditorUiState] and reports user actions
 * through callbacks only.
 */
@Composable
fun NoteEditorScreen(
    state: NoteEditorUiState,
    onBack: () -> Unit,
    onSectionChange: (Int, String) -> Unit,
    onSave: () -> Unit,
    onRetry: () -> Unit,
    onDiscard: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    exit: EditorExit = remember { EditorExit() }
) {
    val leave = rememberLeaveEditor(state, exit, onBack, onSave, onDiscard)
    Box(modifier.fillMaxSize()) {
        NoteEditorBody(state, exit, onSectionChange, onSave, onRetry)
        ShellCornerButton(
            Alignment.TopStart,
            Icons.AutoMirrored.Filled.ArrowBack,
            "Back",
            leave
        )
        // A week may have no file, and then there is nothing to delete.
        if (state is NoteEditorUiState.Content &&
            !(state.note.isWeek && state.note.markdown.isEmpty())
        ) {
            DeleteButton(state, onDelete)
        }
    }
}

@Composable
private fun BoxScope.DeleteButton(state: NoteEditorUiState.Content, onDelete: () -> Unit) {
    var asking by rememberSaveable { mutableStateOf(false) }
    ShellCornerButton(Alignment.TopEnd, Icons.Filled.DeleteOutline, "Delete") {
        asking = !state.isBusy
    }
    if (!asking) return
    DeleteNoteDialog(
        title = state.note.title,
        hasUnsavedText = state.hasUnsavedText,
        onDelete = {
            asking = false
            onDelete()
        },
        onCancel = { asking = false }
    )
}

@Composable
private fun NoteEditorBody(
    state: NoteEditorUiState,
    exit: EditorExit,
    onSectionChange: (Int, String) -> Unit,
    onSave: () -> Unit,
    onRetry: () -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.padding(top = workspaceHeaderTopPadding())) { WorkspaceHeaderSpace() }

        when (state) {
            NoteEditorUiState.Loading -> EditorLoading()
            is NoteEditorUiState.Content -> EditorContent(
                state = state,
                onSectionChange = onSectionChange,
                onSave = {
                    // A tap while busy must not drop where that save leads.
                    if (!state.isBusy) {
                        // Not an answer to a question asked earlier.
                        exit.forget()
                        onSave()
                    }
                },
                modifier = Modifier.weight(1f)
            )
            NoteEditorUiState.NotFound -> EditorMessage(
                title = "Note not found",
                body = "This note is not in the workspace.",
                onRetry = null
            )
            NoteEditorUiState.InvalidNoteId -> EditorMessage(
                title = "Invalid note",
                body = "This note path is not valid.",
                onRetry = null
            )
            is NoteEditorUiState.Error -> EditorMessage(
                title = "Could not open editor",
                body = state.message,
                onRetry = onRetry
            )
        }
    }
}

@Composable
private fun EditorLoading() {
    val chrome = LocalShellChromeInsets.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = chrome.bottom, start = 16.dp, end = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        DelayedProgressIndicator()
    }
}

@Composable
private fun EditorContent(
    state: NoteEditorUiState.Content,
    onSectionChange: (Int, String) -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    // A quick save changes nothing here: the next picture is the note itself.
    val slowSave = rememberLongWait(state.isSaving)
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(start = 16.dp, end = 16.dp)
    ) {
        NoteColumnFields(
            columns = remember(state.note.columnHeaders, state.draftMarkdown) { state.columns() },
            onTextChange = onSectionChange,
            locked = state.isBusy,
            modifier = Modifier.weight(1f).fillMaxWidth()
        )

        EditorSaveBar(
            buttonText = if (slowSave) "Saving…" else "Save",
            enabled = !slowSave && !state.isDeleting && state.isDirty,
            message = state.errorMessage ?: state.saveMessage,
            messageIsError = state.errorMessage != null,
            onSave = onSave
        )
    }
}

@Composable
private fun EditorSaveBar(
    buttonText: String,
    enabled: Boolean,
    message: String?,
    messageIsError: Boolean,
    onSave: () -> Unit
) {
    val bottomPadding = editorBottomActionPadding()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .padding(top = 12.dp, bottom = bottomPadding)
    ) {
        message?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = if (messageIsError) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                },
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            Button(
                onClick = onSave,
                enabled = enabled,
                modifier = Modifier.widthIn(min = 96.dp)
            ) {
                Text(buttonText)
            }
        }
    }
}

@Composable
private fun editorBottomActionPadding() =
    if (WindowInsets.ime.asPaddingValues().calculateBottomPadding() >= 10.dp) {
        0.dp
    } else {
        LocalShellChromeInsets.current.bottom
    }

@Composable
private fun EditorMessage(title: String, body: String, onRetry: (() -> Unit)?) {
    val chrome = LocalShellChromeInsets.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = chrome.bottom, start = 16.dp, end = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (onRetry != null) {
            Button(
                onClick = onRetry,
                modifier = Modifier.padding(top = 16.dp)
            ) {
                Text("Retry")
            }
        }
    }
}
