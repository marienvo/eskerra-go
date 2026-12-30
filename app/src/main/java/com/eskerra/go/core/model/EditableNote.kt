package com.eskerra.go.core.model

/** Note content and editability metadata for the editor screen. */
data class EditableNote(
    val id: NoteId,
    val path: NotePath,
    val title: String,
    val markdown: String,
    val isInbox: Boolean,
    val canEdit: Boolean,
    /** For a week of a noteflow: the name of each section, null for one without; else empty. */
    val columnHeaders: List<String?> = emptyList()
) {
    val isWeek: Boolean get() = columnHeaders.isNotEmpty()
}
