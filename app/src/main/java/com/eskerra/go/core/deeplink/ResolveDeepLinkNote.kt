package com.eskerra.go.core.deeplink

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NotePath
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.model.NoteSummary

sealed interface DeepLinkNoteMatch {
    data class Found(val summary: NoteSummary) : DeepLinkNoteMatch
    data object NotFound : DeepLinkNoteMatch
}

/**
 * Resolves a deep link strictly by exact vault-relative note path.
 * Never falls back to filename matching: a stale link must fail rather than open a different note.
 */
class ResolveDeepLinkNote {

    operator fun invoke(registry: NoteRegistry, notePath: NotePath): DeepLinkNoteMatch {
        val exactId = NoteId(notePath.value)
        val match = registry.notes.firstOrNull { it.id == exactId }
        return if (match != null) {
            DeepLinkNoteMatch.Found(match)
        } else {
            DeepLinkNoteMatch.NotFound
        }
    }
}
