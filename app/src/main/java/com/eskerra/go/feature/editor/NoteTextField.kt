package com.eskerra.go.feature.editor

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.BasicTextField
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

/**
 * A text without a box, as high as its text. What it is in scrolls, so the cursor can be brought
 * back into view when the keyboard takes away from [viewportHeight]; a text field that scrolls
 * itself does not do that.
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
    locked: Boolean,
    viewportHeight: Int,
    description: String,
    modifier: Modifier = Modifier
) {
    var fieldValue by remember { mutableStateOf(TextFieldValue(text)) }
    val value = fieldValue.copy(text = text)
    // What was last reported: [text] lags when two edits land in the same frame.
    var lastText by remember(text) { mutableStateOf(text) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var focused by remember { mutableStateOf(false) }
    var previousHeight by remember { mutableIntStateOf(0) }
    val cursor = remember { BringIntoViewRequester() }

    suspend fun showCursor() {
        val textLayout = layout?.takeIf { focused } ?: return
        val offset = value.selection.end.coerceAtMost(textLayout.layoutInput.text.length)
        cursor.bringIntoView(textLayout.getCursorRect(offset))
    }
    // Typing and moving the cursor.
    LaunchedEffect(value.selection, layout) { showCursor() }
    LaunchedEffect(viewportHeight) {
        // Only when space is lost: growing must not undo the user's own scrolling.
        val shrunk = viewportHeight < previousHeight
        previousHeight = viewportHeight
        if (shrunk) showCursor()
    }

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
        modifier = modifier
            .bringIntoViewRequester(cursor)
            .onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = description },
        readOnly = readOnly,
        textStyle = MaterialTheme.typography.bodyLarge.copy(
            color = MaterialTheme.colorScheme.onSurface
        ),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        onTextLayout = { layout = it }
    )
}
