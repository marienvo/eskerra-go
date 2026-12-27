package com.eskerra.go.feature.inbox

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.MarkunreadMailbox
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PriorityHigh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eskerra.go.core.datetime.RelativeCalendarLabel
import com.eskerra.go.core.inbox.DatedInboxTitle
import com.eskerra.go.core.inbox.InboxEntry
import com.eskerra.go.core.inbox.InboxTileColor
import com.eskerra.go.core.model.NoteToken
import com.eskerra.go.ui.markdown.VaultMarkdownTokens
import java.time.LocalDate

private const val SELECTED_ALPHA = 0.14f
private const val UNSELECTABLE_ALPHA = 0.38f

/** What a row shows, whatever kind of entry it is. */
internal data class RowText(
    val title: String,
    val snippet: String,
    val date: String,
    val kindIcon: ImageVector,
    val kindName: String
)

internal fun InboxEntry.rowText(): RowText {
    val label = RelativeCalendarLabel.format(sortMillis)
    return when (this) {
        is InboxEntry.Note -> RowText(
            title = note.title,
            snippet = note.snippet,
            date = label,
            kindIcon = Icons.Outlined.Description,
            kindName = "Note"
        )
        is InboxEntry.DatedNote -> RowText(
            title = DatedInboxTitle.of(
                folder,
                note.fileName.removeSuffix(".md"),
                label,
                LocalDate.now()
            ),
            snippet = note.snippet,
            date = label,
            kindIcon = Icons.Outlined.MarkunreadMailbox,
            kindName = "Dated note"
        )
        is InboxEntry.Token -> tokenText(label)
    }
}

private fun InboxEntry.Token.tokenText(label: String): RowText {
    val action = token.kind == NoteToken.Kind.ACTION
    val fallback = if (action) {
        "Untitled action"
    } else {
        noteId.value.substringAfterLast('/').removeSuffix(".md")
    }
    return RowText(
        title = token.display.ifBlank { fallback },
        snippet = "",
        date = label,
        kindIcon = if (action) Icons.Outlined.PriorityHigh else Icons.Outlined.Notifications,
        kindName = if (action) "Action" else "Reminder"
    )
}

/**
 * The age dot or a long press starts a selection. While one is active the whole row toggles, and a
 * row of the other kind cannot be picked.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun InboxRow(
    entry: InboxEntry,
    isSelected: Boolean,
    enabled: Boolean,
    selecting: Boolean,
    selectable: Boolean,
    onToggle: () -> Unit,
    onClick: () -> Unit
) {
    val text = entry.rowText()
    val usable = enabled && selectable
    val highlight = if (isSelected) {
        MaterialTheme.colorScheme.primary.copy(alpha = SELECTED_ALPHA)
    } else {
        Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(highlight)
            .alpha(if (selectable) 1f else UNSELECTABLE_ALPHA)
            .combinedClickable(
                enabled = usable,
                onClick = if (selecting) onToggle else onClick,
                onLongClick = onToggle
            )
            .padding(start = 8.dp, end = 24.dp, top = 12.dp, bottom = 12.dp)
    ) {
        InboxAgeDot(entry, isSelected, enabled = usable, onClick = onToggle)
        Column(modifier = Modifier.weight(1f).padding(start = 4.dp, top = 12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = text.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = text.date,
                        style = MaterialTheme.typography.bodySmall,
                        color = VaultMarkdownTokens.Muted,
                        maxLines = 1
                    )
                    Icon(
                        imageVector = text.kindIcon,
                        contentDescription = text.kindName,
                        tint = VaultMarkdownTokens.Muted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            if (text.snippet.isNotEmpty()) {
                Text(
                    text = text.snippet,
                    style = MaterialTheme.typography.bodySmall,
                    color = VaultMarkdownTokens.Muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

/** How old the row is, as a small colored dot; a check once selected. */
@Composable
private fun InboxAgeDot(
    entry: InboxEntry,
    isSelected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val color = entry.ageColor()
    Box(
        modifier = Modifier
            .size(48.dp)
            .clickable(enabled = enabled, onClickLabel = "Select", onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (isSelected) {
            Box(
                modifier = Modifier.size(24.dp).background(color, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = "Selected",
                    tint = Color.Black,
                    modifier = Modifier.size(18.dp)
                )
            }
        } else {
            AgeDot(entry)
        }
    }
}

/** How old the row is, as a small colored dot. */
@Composable
internal fun AgeDot(entry: InboxEntry) {
    Box(Modifier.size(12.dp).background(entry.ageColor(), CircleShape))
}

private fun InboxEntry.ageColor(): Color = parseHexColor(InboxTileColor.backgroundColor(sortMillis))

private fun parseHexColor(hex: String): Color {
    val value = hex.removePrefix("#").toLong(16)
    return Color(
        red = ((value shr 16) and 0xFF) / 255f,
        green = ((value shr 8) and 0xFF) / 255f,
        blue = (value and 0xFF) / 255f
    )
}
