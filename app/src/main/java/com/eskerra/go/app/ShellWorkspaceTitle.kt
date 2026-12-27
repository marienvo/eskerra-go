package com.eskerra.go.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.eskerra.go.core.workspace.WorkspaceEntry
import com.eskerra.go.core.workspace.WorkspaceOrder
import com.eskerra.go.core.workspace.WorkspaceRef
import com.eskerra.go.ui.theme.EskerraHeadingH1
import kotlin.math.roundToInt

/**
 * The workspace named between the floating buttons. A null [onTap] makes it passive, as in the
 * editor where leaving would drop unsaved work. It offers to switch when there are two [entries].
 */
data class ShellTitle(
    val label: String,
    val active: WorkspaceRef?,
    val entries: List<WorkspaceEntry>,
    val onTap: (() -> Unit)?,
    val onSelect: (WorkspaceRef) -> Unit
)

/** How far a drag over the title must go to switch. */
private val SwipeThreshold = 48.dp

/** Past the first or last workspace the name barely follows the finger. */
private const val EDGE_RESISTANCE = 0.2f

/** Lets a screen take the title's place, as the inbox selection bar does. */
internal class ShellTitleController {
    private var covers by mutableIntStateOf(0)
    val covered: Boolean get() = covers > 0

    fun cover() {
        covers++
    }

    fun uncover() {
        covers--
    }
}

internal val LocalShellTitleController = compositionLocalOf { ShellTitleController() }

/** Hides the shell title while this is composed. */
@Composable
fun HideShellTitle() {
    val controller = LocalShellTitleController.current
    DisposableEffect(controller) {
        controller.cover()
        onDispose { controller.uncover() }
    }
}

@Composable
fun ShellWorkspaceTitle(title: ShellTitle, modifier: Modifier = Modifier) {
    val switchable = title.onTap != null && title.entries.size > 1
    val previous = WorkspaceOrder.neighbour(title.entries, title.active, -1)
    val next = WorkspaceOrder.neighbour(title.entries, title.active, 1)
    var dragPx by remember { mutableFloatStateOf(0f) }
    val current by rememberUpdatedState(title)
    val canPrevious by rememberUpdatedState(previous)
    val canNext by rememberUpdatedState(next)

    val swipe = if (switchable) {
        Modifier.pointerInput(Unit) {
            var total = 0f
            detectHorizontalDragGestures(
                onDragStart = { total = 0f },
                onDragCancel = { dragPx = 0f },
                onDragEnd = {
                    val target = when {
                        total <= -SwipeThreshold.toPx() -> canNext
                        total >= SwipeThreshold.toPx() -> canPrevious
                        else -> null
                    }
                    dragPx = 0f
                    target?.let { current.onSelect(it.ref) }
                }
            ) { change, amount ->
                change.consume()
                total += amount
                val open = if (total < 0f) canNext != null else canPrevious != null
                dragPx = if (open) total else total * EDGE_RESISTANCE
            }
        }
    } else {
        Modifier
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(ShellTopChromeHeight)
            // Clear of the floating buttons on both sides.
            .padding(horizontal = 64.dp)
            .then(swipe),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        val actions = listOfNotNull(
            previous?.let { entry ->
                CustomAccessibilityAction("Previous workspace") {
                    title.onSelect(entry.ref)
                    true
                }
            },
            next?.let { entry ->
                CustomAccessibilityAction("Next workspace") {
                    title.onSelect(entry.ref)
                    true
                }
            }
        )
        Text(
            text = title.label,
            style = EskerraHeadingH1,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f, fill = false)
                .offset { IntOffset(dragPx.roundToInt(), 0) }
                .then(title.onTap?.let { Modifier.clickable(onClick = it) } ?: Modifier)
                .semantics { if (switchable) customActions = actions }
                .padding(top = 2.dp)
        )
        if (switchable) {
            WorkspaceMenu(title)
        }
    }
}

@Composable
private fun WorkspaceMenu(title: ShellTitle) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.size(48.dp)) {
            Icon(
                Icons.Filled.ArrowDropDown,
                contentDescription = "Switch workspace",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            title.entries.forEachIndexed { index, entry ->
                val firstBoard = entry.ref is WorkspaceRef.Board &&
                    title.entries.getOrNull(index - 1)?.ref is WorkspaceRef.Noteflow
                if (firstBoard) HorizontalDivider()
                DropdownMenuItem(
                    text = {
                        Text(entry.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    trailingIcon = if (entry.ref == title.active) {
                        { Icon(Icons.Filled.Check, contentDescription = "Active") }
                    } else {
                        null
                    },
                    onClick = {
                        open = false
                        title.onSelect(entry.ref)
                    }
                )
            }
        }
    }
}
