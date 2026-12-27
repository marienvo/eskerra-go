package com.eskerra.go.feature.inbox

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.eskerra.go.app.ShellChromeButtonSize
import com.eskerra.go.core.inbox.InboxEntry
import com.eskerra.go.ui.theme.EskerraHeadingH1
import java.time.LocalDate

/** What the screen can do with rows that are marked done. */
data class InboxDoneActions(
    val onToggle: (String) -> Unit = {},
    val onClear: () -> Unit = {},
    val onMarkDone: (List<InboxEntry>) -> Unit = {}
)

/**
 * Keeps the selection row's trailing content clear of the floating hamburger, which shares its
 * vertical center line.
 */
private val InboxTopRowEndPadding = 32.dp + ShellChromeButtonSize

/**
 * Delete and snooze apply to inbox notes, mark done to every other row. A selection of both
 * allows neither.
 */
@Composable
internal fun InboxSelectionBar(
    selectedCount: Int,
    isBusy: Boolean,
    canRemove: Boolean,
    canMarkDone: Boolean,
    onClearSelection: () -> Unit,
    onDeleteSelected: () -> Unit,
    onSnoozeSelected: (LocalDate) -> Unit,
    onMarkDone: () -> Unit,
    moveTargets: List<InboxMoveTarget> = emptyList(),
    onMoveSelected: (String) -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(InboxTopBarHeight)
            .padding(start = 24.dp, end = InboxTopRowEndPadding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onClearSelection, enabled = !isBusy) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Clear selection",
                tint = Color.White
            )
        }
        Text(
            text = if (canRemove || canMarkDone) "$selectedCount selected" else "Mixed types",
            style = EskerraHeadingH1,
            color = Color.White,
            modifier = Modifier.weight(1f)
        )
        if (isBusy) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
        }
        if (canRemove) {
            InboxMoveButton(moveTargets, enabled = !isBusy, onTargetSelected = onMoveSelected)
            InboxSnoozeButton(enabled = !isBusy, onDateSelected = onSnoozeSelected)
            IconButton(onClick = onDeleteSelected, enabled = !isBusy) {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = "Delete selected",
                    tint = Color.White
                )
            }
        }
        if (canMarkDone) {
            IconButton(onClick = onMarkDone, enabled = !isBusy) {
                Icon(
                    imageVector = Icons.Filled.DoneAll,
                    contentDescription = "Mark done",
                    tint = Color.White
                )
            }
        }
    }
}
