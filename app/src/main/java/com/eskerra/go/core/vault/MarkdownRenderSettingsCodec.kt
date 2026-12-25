package com.eskerra.go.core.vault

import com.eskerra.go.core.markdown.InlineTokens
import com.eskerra.go.core.model.MarkdownRenderSettings
import com.eskerra.go.core.model.TagDefinition
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** Lenient, read-only parse: anything missing or malformed keeps its desktop default. */
object MarkdownRenderSettingsCodec {

    fun parse(raw: String): MarkdownRenderSettings {
        val root = runCatching { Json.parseToJsonElement(raw) }.getOrNull()
        val app = root.child("appSettings")
        val formatting = app.child("formatting")
        val previews = app.child("editor").child("linkPreviews")
        val defaults = MarkdownRenderSettings()
        return MarkdownRenderSettings(
            locale = formatting.child("locale").string().orEmpty(),
            priceStickers = formatting.child("priceStickers").boolean() ?: defaults.priceStickers,
            priceCurrencies = formatting.child("priceCurrencies").strings(),
            tags = tags(app.child("tags").child("definitions")),
            linkPreviewsEnabled = previews.child("enabled").boolean()
                ?: defaults.linkPreviewsEnabled,
            linkPreviewBlockedDomains = previews.child("blockedDomains").strings() +
                root.child("linkSnippetBlockedDomains").strings()
        )
    }

    private fun tags(element: JsonElement?): Map<String, TagDefinition> =
        (element as? JsonArray).orEmpty().mapNotNull { entry ->
            val slug = entry.child("slug").string()?.trim() ?: return@mapNotNull null
            InlineTokens.identity(slug) to TagDefinition(
                displayName = entry.child("displayName").string()?.trim()?.ifEmpty { null },
                color = entry.child("color").string()
            )
        }.reversed().toMap()

    private fun JsonElement?.child(key: String): JsonElement? = (this as? JsonObject)?.get(key)

    private fun JsonElement?.string(): String? =
        (this as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonElement?.boolean(): Boolean? = (this as? JsonPrimitive)?.booleanOrNull

    private fun JsonElement?.strings(): List<String> =
        (this as? JsonArray).orEmpty().mapNotNull { it.string() }
}
