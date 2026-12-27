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

/**
 * What Back does in the editor: leave at once when nothing would be lost, otherwise ask. Handles
 * the system Back too and returns the action for the Back button. Back waits while a save runs.
 */
@Composable
internal fun rememberLeaveEditor(
    state: NoteEditorUiState,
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
    BackHandler(enabled = unsaved || saving) {
        if (!saving) asking = true
    }
    if (asking && unsaved && !saving) {
        AlertDialog(
            onDismissRequest = { asking = false },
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
                    TextButton(onClick = { asking = false }) { Text("Cancel") }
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

    return {
        when {
            saving -> Unit
            unsaved -> asking = true
            else -> onLeave()
        }
    }
}
