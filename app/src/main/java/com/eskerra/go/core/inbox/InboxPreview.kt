package com.eskerra.go.core.inbox

import com.eskerra.go.core.model.NoteToken

/**
 * The few inbox rows Home shows, picked for looking rather than for working through: what just came
 * due, then what came in last. The inbox page keeps its own order, oldest first.
 */
object InboxPreview {

    const val MAX_ROWS = 3

    /** Old reminders never push out everything that just came in. */
    private const val MAX_REMINDERS = 2

    fun of(entries: List<InboxEntry>): List<InboxEntry> {
        val (reminders, rest) = entries.partition { it.isReminder() }
        // Actions have no date, so they would hold their places for good.
        val (dated, undated) = rest.partition {
            it !is InboxEntry.Token && it.sortMillis != null
        }
        val others = dated.sortedByDescending { it.sortMillis } + undated
        val reserved = others.size.coerceAtMost(MAX_ROWS - MAX_REMINDERS)
        val shown = reminders.sortedByDescending { it.sortMillis }.take(MAX_ROWS - reserved)
        return shown + others.take(MAX_ROWS - shown.size)
    }

    private fun InboxEntry.isReminder() =
        this is InboxEntry.Token && token.kind == NoteToken.Kind.REMINDER
}
