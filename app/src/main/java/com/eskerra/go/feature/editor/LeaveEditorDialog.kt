package com.eskerra.go.feature.editor

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.eskerra.go.app.HoldLeaving

/**
 * What leaving the editor does: go at once when nothing would be lost, otherwise ask. Handles the
 * system Back and the shell's title, whose destination waits in [exit] for the answer, and returns
 * the action for the Back button. While a save runs, leaving does nothing.
 */
@Composable
internal fun rememberLeaveEditor(
    state: NoteEditorUiState,
    exit: EditorExit,
    onLeave: () -> Unit,
    onSave: () -> Unit,
    onDiscard: () -> Unit
): () -> Unit {
    val content = state as? NoteEditorUiState.Content
    val unsaved = content?.hasUnsavedText == true
    val saving = content?.isSaving == true
    var asking by rememberSaveable { mutableStateOf(false) }

    // Saved in the meantime, by leaving the app: the question no longer applies.
    LaunchedEffect(unsaved) {
        if (!unsaved) asking = false
    }
    val stay = {
        asking = false
        exit.forget()
    }
    val back = {
        when {
            saving -> Unit
            unsaved -> {
                exit.forget()
                asking = true
            }
            else -> onLeave()
        }
    }
    BackHandler(enabled = unsaved || saving) { back() }
    HoldLeaving { proceed ->
        when {
            saving -> Unit
            unsaved -> {
                exit.holdFor(proceed)
                asking = true
            }
            else -> proceed()
        }
    }
    if (asking && unsaved && !saving) {
        AlertDialog(
            onDismissRequest = stay,
            title = { Text("Save changes?") },
            text = { Text("You have unsaved changes to this note.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        asking = false
                        onSave()
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = stay) { Text("Cancel") }
                    TextButton(
                        onClick = {
                            asking = false
                            onDiscard()
                        }
                    ) { Text("Discard") }
                }
            }
        )
    }

    return back
}
