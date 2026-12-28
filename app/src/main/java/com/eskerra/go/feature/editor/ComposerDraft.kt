package com.eskerra.go.feature.editor

import com.eskerra.go.core.model.InboxNoteDraft
import com.eskerra.go.core.repository.Draft
import com.eskerra.go.core.repository.DraftStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private const val DRAFT_WRITE_DELAY_MS = 300L

/** Keeps the half-typed new note across process death. */
internal class ComposerDraft(
    private val store: DraftStore,
    private val uiState: MutableStateFlow<CreateInboxUiState>,
    private val key: String
) {
    /** Restores the stored text, then follows what is typed until cancelled. */
    suspend fun keep() {
        restore()
        uiState.map { currentText() }
            .distinctUntilChanged()
            .collectLatest { text ->
                // Clearing is immediate, so a saved note does not come back as a draft.
                if (text.isNotEmpty()) delay(DRAFT_WRITE_DELAY_MS)
                persist(text)
            }
    }

    suspend fun persistNow() = persist(currentText())

    private fun currentText(): String =
        (uiState.value as? CreateInboxUiState.Content)?.draft.orEmpty()

    private suspend fun persist(text: String) {
        if (text.isEmpty()) store.clear(key) else store.write(key, Draft("", text))
    }

    private suspend fun restore() {
        val stored = store.read(key)?.text ?: return
        val current = uiState.value as? CreateInboxUiState.Content ?: return
        // A share may have filled the field first; keep both.
        val text = if (current.draft.isBlank()) stored else "$stored\n\n${current.draft}"
        uiState.value = current.copy(
            draft = text,
            canSave = InboxNoteDraft.hasNonBlankTitle(text)
        )
    }

    companion object {
        const val INBOX_KEY = "composer"

        fun boardKey(directory: String) = "$INBOX_KEY:board:$directory"
    }
}
