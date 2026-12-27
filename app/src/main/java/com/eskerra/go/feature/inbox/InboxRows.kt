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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eskerra.go.core.datetime.RelativeCalendarLabel
import com.eskerra.go.core.inbox.DatedInboxTitle
import com.eskerra.go.core.inbox.InboxEntry
import com.eskerra.go.core.inbox.InboxTileColor
import com.eskerra.go.core.model.NoteToken
import com.eskerra.go.ui.markdown.VaultMarkdownTokens
import com.eskerra.go.ui.theme.EskerraChromeTokens
import java.time.LocalDate

private const val SELECTED_ALPHA = 0.14f
private const val UNSELECTABLE_ALPHA = 0.38f

/** What a row shows, whatever kind of entry it is. */
private data class RowText(val title: String, val snippet: String, val date: String)

private fun InboxEntry.rowText(): RowText {
    val label = RelativeCalendarLabel.format(sortMillis)
    return when (this) {
        is InboxEntry.Note -> RowText(note.title, note.snippet, "$label \uD83D\uDDD2\uFE0F")
        is InboxEntry.DatedNote -> RowText(
            title = DatedInboxTitle.of(
                folder,
                note.fileName.removeSuffix(".md"),
                label,
                LocalDate.now()
            ),
            snippet = note.snippet,
            date = "$label \uD83D\uDCEC"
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
    val icon = if (action) "\u203C\uFE0F" else "\uD83D\uDD14"
    return RowText(token.display.ifBlank { fallback }, "", "$label $icon")
}

/**
 * The tile or a long press starts a selection. While one is active the whole row toggles, and a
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
    val tileColor = parseHexColor(InboxTileColor.backgroundColor(entry.sortMillis))
    val tile = Modifier
        .size(40.dp)
        .background(tileColor, RoundedCornerShape(8.dp))

    val usable = enabled && selectable
    val highlight = if (isSelected) {
        MaterialTheme.colorScheme.primary.copy(alpha = SELECTED_ALPHA)
    } else {
        Color.Transparent
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(highlight)
            .alpha(if (selectable) 1f else UNSELECTABLE_ALPHA)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    enabled = usable,
                    onClick = if (selecting) onToggle else onClick,
                    onLongClick = onToggle
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = tile.clickable(enabled = usable, onClick = onToggle),
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = "Selected",
                        tint = Color.Black,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = text.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = text.date,
                        style = MaterialTheme.typography.bodySmall,
                        color = VaultMarkdownTokens.Muted,
                        maxLines = 1
                    )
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
        HorizontalDivider(color = EskerraChromeTokens.ListDivider)
    }
}

private fun parseHexColor(hex: String): Color {
    val value = hex.removePrefix("#").toLong(16)
    return Color(
        red = ((value shr 16) and 0xFF) / 255f,
        green = ((value shr 8) and 0xFF) / 255f,
        blue = (value and 0xFF) / 255f
    )
}
