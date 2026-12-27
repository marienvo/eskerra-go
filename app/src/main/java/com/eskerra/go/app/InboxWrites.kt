package com.eskerra.go.app

import com.eskerra.go.core.usecase.MarkInboxEntriesDone
import com.eskerra.go.core.usecase.MoveInboxNotes
import com.eskerra.go.core.usecase.SnoozeInboxNotes

/** The inbox writes that are passed down the composition together. */
data class InboxWrites(
    val snooze: SnoozeInboxNotes,
    val markDone: MarkInboxEntriesDone,
    val move: MoveInboxNotes
)
