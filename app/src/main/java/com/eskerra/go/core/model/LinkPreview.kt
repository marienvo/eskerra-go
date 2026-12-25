package com.eskerra.go.core.model

data class LinkPreview(
    val title: String? = null,
    val siteName: String? = null,
    val description: String? = null,
    /** Best first; the card falls back to the next one when an image fails to load. */
    val imageUrls: List<String> = emptyList()
)
