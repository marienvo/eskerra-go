package com.eskerra.go.core.vault

import com.eskerra.go.core.model.MarkdownRenderSettings
import com.eskerra.go.core.model.TagDefinition
import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownRenderSettingsCodecTest {

    @Test
    fun readsTheDesktopAppSettingsBlock() {
        val settings = MarkdownRenderSettingsCodec.parse(
            """
            {"appSettings": {
              "formatting": {"locale": "nl-NL", "priceStickers": false,
                             "priceCurrencies": ["EUR"]},
              "tags": {"definitions": [{"slug": "Todo", "color": "red"}]},
              "editor": {"linkPreviews": {"enabled": false, "blockedDomains": ["a.nl"]}}
            }, "linkSnippetBlockedDomains": ["b.nl"]}
            """
        )

        assertEquals(
            MarkdownRenderSettings(
                locale = "nl-NL",
                priceStickers = false,
                priceCurrencies = listOf("EUR"),
                tags = mapOf("todo" to TagDefinition(color = "red")),
                linkPreviewsEnabled = false,
                linkPreviewBlockedDomains = listOf("a.nl", "b.nl")
            ),
            settings
        )
    }

    @Test
    fun malformedInput_keepsTheDefaults() {
        assertEquals(MarkdownRenderSettings(), MarkdownRenderSettingsCodec.parse("not json"))
    }
}
