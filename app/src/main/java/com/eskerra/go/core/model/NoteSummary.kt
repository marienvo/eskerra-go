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
    /** Of an inbox or dated note: the revision a snooze is written to. */
    val inboxContentSha256: String? = null,
    val tokens: List<NoteToken> = emptyList(),
    /** How [snippet] and [tokens] were derived; an older version is read again. */
    val derivedVersion: Int = 0,
    /** Time of the commit that last changed this content; 0 when not known. */
    val committedAtEpochMillis: Long = 0L
) {
    /**
     * When the note was last changed, as the inbox shows it. Git does not keep file times, so a
     * pulled file is newer on disk than its commit; a note edited here is older on disk.
     */
    val changedAtEpochMillis: Long get() = if (committedAtEpochMillis > 0L) {
        minOf(lastModifiedEpochMillis, committedAtEpochMillis)
    } else {
        lastModifiedEpochMillis
    }

    val fileName: String get() = id.value.substringAfterLast('/')

    fun isSameRevisionAs(other: NoteSummary): Boolean = id == other.id &&
        lastModifiedEpochMillis == other.lastModifiedEpochMillis &&
        sizeBytes == other.sizeBytes
}
