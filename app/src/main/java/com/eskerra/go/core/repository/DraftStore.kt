package com.eskerra.go.core.repository

/** Unsaved text, and the note content it was typed over (empty for a new note). */
data class Draft(val base: String, val text: String)

/** Keeps unsaved text across process death. Outside the vault, so it is never synced. */
interface DraftStore {
    suspend fun read(key: String): Draft?
    suspend fun write(key: String, draft: Draft)
    suspend fun clear(key: String)
}
