package com.eskerra.go.feature.editor

import com.eskerra.go.core.repository.Draft
import com.eskerra.go.core.repository.DraftStore

internal class MemoryDraftStore : DraftStore {
    val stored = mutableMapOf<String, Draft>()
    override suspend fun read(key: String): Draft? = stored[key]
    override suspend fun write(key: String, draft: Draft) {
        stored[key] = draft
    }
    override suspend fun clear(key: String) {
        stored.remove(key)
    }
}
