package com.eskerra.go.core.repository

import com.eskerra.go.core.model.LinkPreview

interface LinkPreviewRepository {
    /** A preview already in memory, for painting without a placeholder frame. */
    fun cached(url: String): LinkPreview?

    /** `null` when the page cannot be read. */
    suspend fun load(url: String): LinkPreview?
}
