package com.eskerra.go.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.todayhub.TodayHubDatedLink
import com.eskerra.go.core.todayhub.TodayHubDiscovery
import com.eskerra.go.ui.markdown.VaultMarkdownTokens

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DatedFolderLinks(links: List<TodayHubDatedLink>, current: NoteId?, onOpen: (NoteId) -> Unit) {
    if (links.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        links.forEach { link ->
            val modifier = Modifier.semantics {
                contentDescription =
                    if (link.isIncomplete) "${link.folder}, unfinished" else link.folder
            }
            val dot = VaultMarkdownTokens.InternalNote
            val open = current == link.noteId
            val here = current != null &&
                TodayHubDiscovery.directoryOf(current.value) ==
                TodayHubDiscovery.directoryOf(link.noteId.value)
            Text(
                text = buildAnnotatedString {
                    append(link.folder)
                    if (link.isIncomplete) {
                        withStyle(SpanStyle(color = dot)) { append(" •") }
                    }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (here) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                fontWeight = if (here) FontWeight.Bold else FontWeight.Normal,
                modifier = modifier
                    .then(if (open) Modifier else Modifier.clickable { onOpen(link.noteId) })
                    .heightIn(min = 48.dp)
                    .wrapContentHeight(Alignment.CenterVertically)
            )
        }
    }
}

@Composable
fun DateNavigationBar(
    label: String,
    canGoPrev: Boolean,
    canGoNext: Boolean,
    previousDescription: String,
    nextDescription: String,
    onPrevious: () -> Unit,
    onNext: () -> Unit
) {
    val arrows = IconButtonDefaults.iconButtonColors(
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onPrevious, enabled = canGoPrev, colors = arrows) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = previousDescription
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Center
        )
        IconButton(onClick = onNext, enabled = canGoNext, colors = arrows) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = nextDescription)
        }
    }
}
