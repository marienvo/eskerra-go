package com.eskerra.go.core.model

/** A live action or reminder token in a note, as indexed for the inbox. */
data class NoteToken(
    val kind: Kind,
    /** Workspace slug of an action; empty for a reminder. */
    val slug: String,
    /** `YYYY-MM-DD_HHMM`, or `YYYY-MM-DD` for a date-only reminder. */
    val stamp: String,
    /** The token exactly as written. */
    val text: String,
    /** Hash of its line with the token masked, to find it again after edits. */
    val anchor: String,
    /** Index among the tokens of this note with the same slug and stamp. */
    val ordinal: Int,
    val position: Int,
    /** Its line without tokens and leading Markdown markers. */
    val display: String
) {
    enum class Kind { ACTION, REMINDER }
}
