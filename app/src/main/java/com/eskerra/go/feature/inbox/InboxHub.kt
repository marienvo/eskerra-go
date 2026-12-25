package com.eskerra.go.feature.inbox

import com.eskerra.go.core.inbox.UnreadDatedNote

/** The part of the shown Today Hub that decides what is in the inbox. */
data class InboxHub(val folder: String, val datedNotes: List<UnreadDatedNote>)
