package com.eskerra.go.feature.inbox

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.eskerra.go.core.inbox.InboxEntry
import com.eskerra.go.ui.markdown.VaultMarkdownTokens

/** What Home shows of the inbox: how much there is, and [rows] of it to look at. */
data class InboxPreviewState(
    /** Null while the inbox has not been read. */
    val count: Int?,
    val rows: List<InboxEntry> = emptyList()
)

private val RowsBottomGap = 16.dp

/**
 * The inbox on Home. Rows only open; working through them is the inbox page's job. Each has a key
 * of its own, so a row arriving above the reader does not move what is being read.
 */
fun LazyListScope.inboxPreviewItems(
    state: InboxPreviewState,
    sideMargin: Dp,
    onOpenInbox: () -> Unit,
    onOpenEntry: (InboxEntry) -> Unit
) {
    item(key = "inbox-line") {
        DisableSelection { InboxLine(state.count, sideMargin, onOpenInbox) }
    }
    items(state.rows, key = { it.key }) { entry ->
        DisableSelection { InboxPreviewRow(entry, sideMargin) { onOpenEntry(entry) } }
    }
    // Sets the rows apart from what follows; without rows the inbox line needs no room.
    if (state.rows.isNotEmpty()) {
        item(key = "inbox-gap") { Spacer(Modifier.height(RowsBottomGap)) }
    }
}

/** The inbox in one line. It keeps its height whatever it counts. */
@Composable
private fun InboxLine(count: Int?, sideMargin: Dp, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val strong = MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Open inbox", onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = sideMargin),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Inbox",
            style = MaterialTheme.typography.titleMedium,
            color = if (count == 0) muted else strong
        )
        Spacer(Modifier.weight(1f))
        if (count != null && count > 0) {
            Text(text = "$count", style = MaterialTheme.typography.titleMedium, color = muted)
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = muted,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}

@Composable
private fun InboxPreviewRow(entry: InboxEntry, sideMargin: Dp, onClick: () -> Unit) {
    val text = entry.rowText()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Open", onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = sideMargin, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box { AgeDot(entry) }
        Text(
            text = text.title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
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
