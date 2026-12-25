package com.eskerra.go.feature.inbox

import com.eskerra.go.core.inbox.InboxEntry
import com.eskerra.go.core.inbox.InboxScope
import com.eskerra.go.core.model.NoteSummary

internal val InboxUiState.Content.notes: List<NoteSummary>
    get() = entries.filterIsInstance<InboxEntry.Note>().map { it.note }

internal fun InboxViewModel.shownNotes(): List<NoteSummary> =
    (uiState.value as InboxUiState.Content).notes

internal fun InboxViewModel.showHub(folder: String) = setScope(InboxScope(folder))
