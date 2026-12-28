package com.eskerra.go.ui.selection

import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.LocalView

/** Starts a note from selected text; without it the menu has no such item. */
val LocalNewInboxNoteFromSelection = staticCompositionLocalOf<((String) -> Unit)?> { null }

/** Says where that note goes. */
val LocalNewNoteLabel = staticCompositionLocalOf { NEW_INBOX_NOTE_LABEL }

/** Opens the compose pill for the title of a link to a note that does not exist yet. */
val LocalNewInboxNoteFromLink = staticCompositionLocalOf<(String) -> Unit> { {} }

/**
 * Makes the text in [content] selectable. Wrap a whole lazy list so a selection can run across its
 * items, and put `DisableSelection` around what is a control rather than text.
 */
@Composable
fun NoteSelectionContainer(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val view = LocalView.current
    val systemClipboard = LocalClipboardManager.current
    val newNote by rememberUpdatedState(LocalNewInboxNoteFromSelection.current)
    val label by rememberUpdatedState(LocalNewNoteLabel.current)
    val clipboard = remember { SelectionClipboard(systemClipboard) }
    clipboard.delegate = systemClipboard
    val toolbar = remember(view) { SelectionToolbar(view, clipboard, { label }) { newNote } }
    DisposableEffect(toolbar) { onDispose { toolbar.hide() } }

    CompositionLocalProvider(
        LocalClipboardManager provides clipboard,
        LocalTextToolbar provides toolbar
    ) {
        SelectionContainer(modifier = modifier, content = content)
    }
}
