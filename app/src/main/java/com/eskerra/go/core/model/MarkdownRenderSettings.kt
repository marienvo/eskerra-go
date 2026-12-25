package com.eskerra.go.core.model

/** The desktop settings from `settings-shared.json` that change how a note is displayed. */
data class MarkdownRenderSettings(
    /** BCP-47 tag; empty follows the device. */
    val locale: String = "",
    val priceStickers: Boolean = true,
    val priceCurrencies: List<String> = emptyList(),
    /** Keyed by canonical tag slug. */
    val tags: Map<String, TagDefinition> = emptyMap(),
    val linkPreviewsEnabled: Boolean = true,
    val linkPreviewBlockedDomains: List<String> = emptyList()
)

data class TagDefinition(val displayName: String? = null, val color: String? = null)
