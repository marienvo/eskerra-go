package com.eskerra.go.feature.board

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eskerra.go.core.board.BoardNote
import com.eskerra.go.core.datetime.RelativeCalendarLabel
import com.eskerra.go.ui.theme.BoardNoteColors

@Composable
internal fun BoardCard(note: BoardNote, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = BoardNoteColors.card(note.color)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.background)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = note.summary.title,
            style = MaterialTheme.typography.titleSmall,
            color = colors.title,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis
        )
        if (note.summary.snippet.isNotEmpty()) {
            Text(
                text = note.summary.snippet,
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondary,
                maxLines = 6,
                overflow = TextOverflow.Ellipsis
            )
        }
        // The line is there from the start, so a date that follows does not move the cards.
        Text(
            text = note.changedAtEpochMillis?.let { RelativeCalendarLabel.format(it) }.orEmpty(),
            style = MaterialTheme.typography.labelSmall,
            color = colors.secondary,
            maxLines = 1
        )
    }
}
