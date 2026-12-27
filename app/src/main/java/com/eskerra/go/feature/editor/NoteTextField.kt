package com.eskerra.go.feature.editor

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The note's text without a box, filling the space it gets. The surrounding column scrolls, so the
 * cursor can be brought back into view when the keyboard takes away height; a text field that
 * scrolls itself does not do that.
 *
 * [text] stays the single source of the draft; only the cursor and selection live here. While
 * [locked] it takes no input, but unlike [readOnly] that leaves the keyboard, and so the layout, alone.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun NoteTextField(
    text: String,
    onTextChange: (String) -> Unit,
    readOnly: Boolean,
    modifier: Modifier = Modifier,
    locked: Boolean = false,
    bottomPadding: Dp = 0.dp
) {
    var fieldValue by remember { mutableStateOf(TextFieldValue(text)) }
    val value = fieldValue.copy(text = text)
    // What was last reported: [text] lags when two edits land in the same frame.
    var lastText by remember(text) { mutableStateOf(text) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var focused by remember { mutableStateOf(false) }
    var previousHeight by remember { mutableIntStateOf(0) }
    val cursor = remember { BringIntoViewRequester() }

    BoxWithConstraints(modifier) {
        val viewportHeight = maxHeight
        val height = constraints.maxHeight
        suspend fun showCursor() {
            val textLayout = layout?.takeIf { focused } ?: return
            val offset = value.selection.end.coerceAtMost(textLayout.layoutInput.text.length)
            cursor.bringIntoView(textLayout.getCursorRect(offset))
        }
        // Typing and moving the cursor.
        LaunchedEffect(value.selection, layout) { showCursor() }
        LaunchedEffect(height) {
            // Only when space is lost: growing must not undo the user's own scrolling.
            val shrunk = height < previousHeight
            previousHeight = height
            if (shrunk) showCursor()
        }

        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = bottomPadding)) {
            BasicTextField(
                value = value,
                onValueChange = {
                    if (locked) return@BasicTextField
                    fieldValue = it
                    if (it.text != lastText) {
                        lastText = it.text
                        onTextChange(it.text)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = viewportHeight)
                    .bringIntoViewRequester(cursor)
                    .onFocusChanged { focused = it.isFocused }
                    .semantics { contentDescription = "Note content" },
                readOnly = readOnly,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                onTextLayout = { layout = it }
            )
        }
    }
}
