package com.eskerra.go.feature.editor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.eskerra.go.core.todayhub.TodayHubRowColumns

/** One field of the editor, and the name shown above it. */
internal data class NoteColumn(val header: String?, val text: String)

/** A week has a field per section, any other note just one. */
internal fun NoteEditorUiState.Content.columns(): List<NoteColumn> {
    if (!note.isWeek) return listOf(NoteColumn(null, draftMarkdown))
    val texts = TodayHubRowColumns.split(draftMarkdown, note.columnHeaders.size)
    return note.columnHeaders.zip(texts, ::NoteColumn)
}

/**
 * The texts of [columns] below each other, reading as one page: no boxes, one scroll, and every
 * field as high as its text. The last one takes the room that is left, so a tap there types on.
 */
@Composable
internal fun NoteColumnFields(
    columns: List<NoteColumn>,
    onTextChange: (Int, String) -> Unit,
    readOnly: Boolean,
    modifier: Modifier = Modifier,
    locked: Boolean = false,
    bottomPadding: Dp = 0.dp
) {
    BoxWithConstraints(modifier) {
        val viewportHeight = constraints.maxHeight
        FillingColumn(
            minHeight = viewportHeight,
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(bottom = bottomPadding)
        ) {
            columns.forEachIndexed { index, column ->
                key(index) {
                    val focus = remember { FocusRequester() }
                    if (column.header != null) {
                        ColumnHeader(column.header, onClick = { focus.requestFocus() })
                    } else if (index > 0) {
                        Spacer(Modifier.height(28.dp))
                    }
                    NoteTextField(
                        text = column.text,
                        onTextChange = { onTextChange(index, it) },
                        readOnly = readOnly,
                        locked = locked,
                        viewportHeight = viewportHeight,
                        description = column.header ?: "Note content",
                        modifier = Modifier.fillMaxWidth().focusRequester(focus)
                    )
                }
            }
        }
    }
}

/** Named as on Home. The field below may be empty and one line high, so the name leads there too. */
@Composable
private fun ColumnHeader(header: String, onClick: () -> Unit) {
    Text(
        text = header,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .semantics { heading() }
            .padding(top = 28.dp, bottom = 8.dp)
    )
}

/** A column whose last child is stretched until the whole is [minHeight] high. */
@Composable
private fun FillingColumn(minHeight: Int, modifier: Modifier, content: @Composable () -> Unit) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val loose = constraints.copy(minHeight = 0)
        var used = 0
        val placeables = measurables.mapIndexed { index, measurable ->
            val left = if (index == measurables.lastIndex) maxOf(0, minHeight - used) else 0
            measurable.measure(loose.copy(minHeight = left)).also { used += it.height }
        }
        layout(constraints.maxWidth, used) {
            var y = 0
            placeables.forEach {
                it.placeRelative(0, y)
                y += it.height
            }
        }
    }
}
