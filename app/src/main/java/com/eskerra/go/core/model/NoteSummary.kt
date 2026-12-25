package com.eskerra.go.core.model

/**
 * Lightweight view of a note for list rendering. Holds just enough to show an
 * inbox row and open the full note.
 */
data class NoteSummary(
    val id: NoteId,
    val title: String,
    val snippet: String,
    val isInbox: Boolean,
    val lastModifiedEpochMillis: Long = 0L,
    val sizeBytes: Long = 0L,
    val snoozedUntilEpochMillis: Long = 0L,
    val inboxContentSha256: String? = null,
    /** How [snippet] was derived; an older one is read again. */
    val previewVersion: Int = 0
) {
    val fileName: String get() = id.value.substringAfterLast('/')
}
