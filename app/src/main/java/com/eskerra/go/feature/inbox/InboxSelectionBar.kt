package com.eskerra.go.feature.inbox

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eskerra.go.app.ShellBarItem
import com.eskerra.go.app.ShellBottomBar
import com.eskerra.go.app.ShellChromeCenterFromStatusBar
import com.eskerra.go.app.ShellTopChromeHeight
import com.eskerra.go.core.inbox.InboxEntry
import com.eskerra.go.ui.theme.EskerraHeadingH4
import java.time.LocalDate

/** What the screen can do with rows that are marked done. */
data class InboxDoneActions(
    val onToggle: (String) -> Unit = {},
    val onClear: () -> Unit = {},
    val onMarkDone: (List<InboxEntry>) -> Unit = {},
    val onSnooze: (List<InboxEntry>, LocalDate) -> Unit = { _, _ -> }
)

/** Takes the title's place while rows are selected: close, and how many. */
@Composable
internal fun InboxSelectionTopBar(
    selectedCount: Int,
    enabled: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .padding(top = ShellChromeCenterFromStatusBar - ShellTopChromeHeight / 2)
            .height(ShellTopChromeHeight)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onClose, enabled = enabled) {
            Icon(Icons.Filled.Close, contentDescription = "Clear selection")
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = "$selectedCount selected",
            style = EskerraHeadingH4,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** The labelled actions for a selection, in the very place of the tab bar. */
@Composable
internal fun InboxSelectionActionBar(
    selectedCount: Int,
    holdsNotes: Boolean,
    canSnooze: Boolean,
    isBusy: Boolean,
    error: String?,
    onDelete: () -> Unit,
    onSnooze: (LocalDate) -> Unit,
    moveTargets: List<InboxMoveTarget>,
    onMove: (String) -> Unit,
    onMarkDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    ShellBottomBar(
        modifier = modifier,
        above = {
            if (isBusy) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
            if (error != null) {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }
    ) {
        if (holdsNotes) {
            InboxMoveButton(moveTargets, enabled = !isBusy, onTargetSelected = onMove)
            InboxSnoozeButton(enabled = !isBusy, onDateSelected = onSnooze)
            InboxDeleteButton(selectedCount, enabled = !isBusy, onConfirm = onDelete)
        } else {
            ShellBarItem(Icons.Filled.DoneAll, "Mark done", onMarkDone, enabled = !isBusy)
            if (canSnooze) InboxSnoozeButton(enabled = !isBusy, onDateSelected = onSnooze)
        }
    }
}

/** Deleting cannot be undone here, so it asks first. */
@Composable
private fun RowScope.InboxDeleteButton(count: Int, enabled: Boolean, onConfirm: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    ShellBarItem(Icons.Filled.DeleteOutline, "Delete", { asking = true }, enabled)
    if (!asking) return
    AlertDialog(
        onDismissRequest = { asking = false },
        title = { Text(if (count == 1) "Delete 1 note?" else "Delete $count notes?") },
        confirmButton = {
            TextButton(onClick = {
                asking = false
                onConfirm()
            }) { Text("Delete") }
        },
        dismissButton = { TextButton(onClick = { asking = false }) { Text("Cancel") } }
    )
}
