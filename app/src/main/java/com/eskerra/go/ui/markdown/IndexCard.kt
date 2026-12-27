package com.eskerra.go.ui.markdown

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.eskerra.go.core.markdown.IndexNotes
import com.eskerra.go.core.markdown.PreparedSegment
import com.eskerra.go.core.markdown.VaultReadonlyLink
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.model.ResolvedWikiLink
import com.eskerra.go.core.repository.NoteCardSource

/** Provided by the app layer; without it index notes keep their plain bullets. */
val LocalNoteCardSource = staticCompositionLocalOf<NoteCardSource?> { null }

private val CARD_HEIGHT = 96.dp

/** A linked note as a card. An unresolved link shows [fallback], the line as written. */
@Composable
internal fun IndexCard(
    segment: PreparedSegment.IndexCard,
    registry: NoteRegistry,
    onOpen: (NoteId) -> Unit,
    fallback: @Composable () -> Unit
) {
    val source = LocalNoteCardSource.current
    val link = remember(segment.inner, registry) {
        VaultReadonlyLink.resolveWikiInner(segment.inner, registry) as? ResolvedWikiLink
    }
    if (source == null || link == null) {
        fallback()
        return
    }
    val noteId = link.note.id
    var card by remember(source, noteId) { mutableStateOf(source.cached(noteId)) }
    LaunchedEffect(source, noteId) {
        source.load(noteId)?.let { card = it }
    }
    val imageUri = card?.imageSrc?.takeIf { segment.layout == IndexNotes.Layout.VISUAL }
    val label = segment.inner.substringAfter('|').trim()

    DisableSelection {
        Row(
            modifier = Modifier
                .padding(vertical = 4.dp)
                .fillMaxWidth()
                .height(CARD_HEIGHT)
                .clip(RoundedCornerShape(12.dp))
                .background(VaultMarkdownTokens.CodeBackground)
                .clickable { onOpen(noteId) }
        ) {
            if (imageUri != null) {
                AsyncImage(
                    model = imageUri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.width(CARD_HEIGHT).fillMaxHeight()
                )
            }
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = card?.title ?: label,
                    style = MaterialTheme.typography.titleMedium,
                    color = VaultMarkdownTokens.InternalNote,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = card?.description.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = VaultMarkdownTokens.Muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
