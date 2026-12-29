package com.eskerra.go.feature.editor

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable

/** Deleting reaches every device through the sync, so it says so and asks first. */
@Composable
internal fun DeleteNoteDialog(
    title: String,
    hasUnsavedText: Boolean,
    onDelete: () -> Unit,
    onCancel: () -> Unit
) {
    val consequence = "\"$title\" will be deleted from this repository on all your devices. " +
        "You can't undo this in the app."
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Delete this note?") },
        text = {
            Text(if (hasUnsavedText) "$consequence\n\n$UNSAVED_TEXT_LOST" else consequence)
        },
        confirmButton = {
            TextButton(
                onClick = onDelete,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error
                )
            ) { Text("Delete") }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } }
    )
}

private const val UNSAVED_TEXT_LOST = "Your unsaved changes will be lost too."
