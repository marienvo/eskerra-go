package com.eskerra.go.feature.editor

import com.eskerra.go.core.model.EditableNote
import com.eskerra.go.core.model.InboxNoteDraft
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.repository.Draft
import com.eskerra.go.core.repository.DraftStore
import com.eskerra.go.core.todayhub.TodayHubRowColumns

/** No note holds this, so a reopened draft stays marked as outdated. */
private const val OUTDATED_BASE = "\u0000"

internal fun persistedMarkdownToDraft(markdown: String, isInbox: Boolean): String =
    if (isInbox) InboxNoteDraft.fromMarkdownToComposeInput(markdown) else markdown

/** What saving [draft] puts in the file of this note. */
internal fun EditableNote.persisted(draft: String): String = when {
    isInbox -> InboxNoteDraft.toMarkdown(draft)
    isWeek -> TodayHubRowColumns.normalizeForDisk(draft, columnHeaders.size)
    else -> draft
}

/** This note with a field for every section of [draft], which may be typed over other columns. */
internal fun EditableNote.withSectionsOf(draft: String): EditableNote {
    if (!isWeek) return this
    val sections = TodayHubRowColumns.sectionCount(draft, columnHeaders.size)
    return copy(columnHeaders = List(sections) { columnHeaders.getOrNull(it) })
}

/** The editor showing [note] as it is on disk. */
internal fun unchangedContent(note: EditableNote) = NoteEditorUiState.Content(
    note = note,
    draftMarkdown = persistedMarkdownToDraft(note.markdown, note.isInbox),
    isDirty = false,
    isSaving = false,
    saveMessage = null,
    errorMessage = null,
    gitStatus = null
)

/** Whether leaving now would lose something. Text typed and undone does not count. */
internal val NoteEditorUiState.Content.hasUnsavedText: Boolean
    get() = note.canEdit &&
        isDirty &&
        draftMarkdown != persistedMarkdownToDraft(note.markdown, note.isInbox)

/** The unsaved text of one note in the editor. */
internal class EditorDrafts(private val store: DraftStore?, noteId: NoteId) {

    private val key = "editor:${noteId.value}"

    /** Set while the shown draft was typed over an older version of the note. */
    private var outdated = false

    suspend fun clear() {
        outdated = false
        store?.clear(key)
    }

    /**
     * Stores what would be lost. Returns whether it may be saved over the note: it has changes,
     * and they were typed over the version that is open.
     */
    suspend fun keep(content: NoteEditorUiState.Content): Boolean {
        // Text typed and undone is no change: saving it would only reformat the note.
        if (!content.hasUnsavedText) {
            clear()
            return false
        }
        val base = if (outdated) OUTDATED_BASE else content.note.markdown
        store?.write(key, Draft(base, content.draftMarkdown))
        return !outdated
    }

    /** Stores the text after another version turned up: only the user may replace that one. */
    suspend fun keepOutdated(content: NoteEditorUiState.Content) {
        outdated = true
        store?.write(key, Draft(OUTDATED_BASE, content.draftMarkdown))
    }

    /** Puts back text that was never saved. */
    suspend fun restore(opened: EditableNote): NoteEditorUiState.Content? {
        outdated = false
        val draft = store?.read(key) ?: return null
        val note = opened.withSectionsOf(draft.text)
        if (!note.canEdit || note.persisted(draft.text) == note.markdown) {
            clear()
            return null
        }
        outdated = draft.base != note.markdown
        return NoteEditorUiState.Content(
            note = note,
            draftMarkdown = draft.text,
            isDirty = true,
            isSaving = false,
            saveMessage = null,
            errorMessage = if (outdated) {
                NoteEditorViewModel.OUTDATED_DRAFT_MESSAGE
            } else {
                NoteEditorViewModel.RESTORED_DRAFT_MESSAGE
            },
            gitStatus = null
        )
    }
}
