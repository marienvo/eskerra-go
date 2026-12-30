package com.eskerra.go.core.model

/**
 * In-memory collection of indexed note summaries. Sorted deterministically by
 * relative path for stable list ordering.
 */
data class NoteRegistry(val notes: List<NoteSummary>) {

    val inboxSummaries: List<NoteSummary> get() =
        notes.filter { it.isInbox }
            .sortedWith(
                compareByDescending<NoteSummary> { it.lastModifiedEpochMillis }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.fileName }
            )

    /** Every note that can put a row in an inbox, or keeps its own row out of it. */
    val inboxSourceNotes: List<NoteSummary> get() = inboxSummaries +
        notes.filter { !it.isInbox && (it.tokens.isNotEmpty() || it.snoozedUntilEpochMillis > 0L) }

    companion object {
        fun fromNotes(unsorted: List<NoteSummary>): NoteRegistry =
            NoteRegistry(unsorted.sortedBy { it.id.value })
    }
}
