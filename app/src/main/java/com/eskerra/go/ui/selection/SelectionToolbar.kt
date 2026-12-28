package com.eskerra.go.ui.selection

import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.text.AnnotatedString

const val NEW_INBOX_NOTE_LABEL = "New inbox note"
const val NEW_BOARD_NOTE_LABEL = "New board note"

/**
 * Compose hands a selection to its toolbar only as "copy it". This clipboard lets one such copy be
 * taken by [take] instead, so the system clipboard stays as it was.
 */
internal class SelectionClipboard(var delegate: ClipboardManager) : ClipboardManager {

    private var taker: ((String) -> Unit)? = null

    fun take(into: (String) -> Unit, copy: () -> Unit) {
        taker = into
        try {
            copy()
        } finally {
            taker = null
        }
    }

    override fun setText(annotatedString: AnnotatedString) {
        val text = selectedPlainText(annotatedString)
        taker?.invoke(text) ?: delegate.setText(AnnotatedString(text))
    }

    override fun getText(): AnnotatedString? = delegate.getText()
}

/** The floating selection menu of the platform, with [newNoteLabel] in front. */
internal class SelectionToolbar(
    private val view: View,
    private val clipboard: SelectionClipboard,
    private val newNoteLabel: () -> String = { NEW_INBOX_NOTE_LABEL },
    private val newNote: () -> ((String) -> Unit)?
) : TextToolbar {

    private var actionMode: ActionMode? = null
    private var rect = Rect.Zero
    private var onCopy: (() -> Unit)? = null
    private var onSelectAll: (() -> Unit)? = null

    override val status: TextToolbarStatus
        get() = if (actionMode == null) TextToolbarStatus.Hidden else TextToolbarStatus.Shown

    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?
    ) {
        this.rect = rect
        onCopy = onCopyRequested
        onSelectAll = onSelectAllRequested
        val current = actionMode
        if (current == null) {
            actionMode = view.startActionMode(Callback(), ActionMode.TYPE_FLOATING)
        } else {
            current.invalidate()
            current.invalidateContentRect()
        }
    }

    override fun hide() {
        val current = actionMode
        actionMode = null
        current?.finish()
    }

    private inner class Callback : ActionMode.Callback2() {
        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
            fill(menu)
            return true
        }

        override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
            fill(menu)
            return true
        }

        override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
            val copy = onCopy
            when (item.itemId) {
                ITEM_NEW_NOTE -> {
                    val into = newNote()
                    if (into != null && copy != null) clipboard.take(into, copy)
                }
                ITEM_COPY -> copy?.invoke()
                ITEM_SELECT_ALL -> {
                    // The menu stays: it now belongs to the larger selection.
                    onSelectAll?.invoke()
                    return true
                }
                else -> return false
            }
            mode.finish()
            return true
        }

        override fun onDestroyActionMode(mode: ActionMode) {
            if (actionMode === mode) actionMode = null
        }

        override fun onGetContentRect(
            mode: ActionMode,
            view: View,
            outRect: android.graphics.Rect
        ) {
            outRect.set(
                rect.left.toInt(),
                rect.top.toInt(),
                rect.right.toInt(),
                rect.bottom.toInt()
            )
        }

        private fun fill(menu: Menu) {
            menu.clear()
            if (onCopy != null) {
                if (newNote() != null) add(menu, ITEM_NEW_NOTE, newNoteLabel())
                add(menu, ITEM_COPY, view.context.getString(android.R.string.copy))
            }
            if (onSelectAll != null) {
                add(menu, ITEM_SELECT_ALL, view.context.getString(android.R.string.selectAll))
            }
        }

        private fun add(menu: Menu, id: Int, title: String) {
            menu.add(Menu.NONE, id, id, title).setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
        }
    }

    private companion object {
        const val ITEM_NEW_NOTE = 1
        const val ITEM_COPY = 2
        const val ITEM_SELECT_ALL = 3
    }
}
