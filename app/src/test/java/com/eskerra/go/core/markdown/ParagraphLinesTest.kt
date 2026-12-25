package com.eskerra.go.core.markdown

import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.parser.MarkdownParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ParagraphLinesTest {

    private fun split(markdown: String): List<String>? {
        val root = MarkdownParser(EskerraFlavourDescriptor()).buildMarkdownTreeFromString(markdown)
        val paragraph = root.children.first { it.type == MarkdownElementTypes.PARAGRAPH }
        return ParagraphLines.split(markdown, paragraph) { true }?.map { part ->
            when (part) {
                is ParagraphLines.Part.Link -> "link ${part.url}"
                is ParagraphLines.Part.Text ->
                    "text " + markdown.substring(part.node.startOffset, part.node.endOffset)
            }
        }
    }

    @Test
    fun loneUrlLines_areSeparatedFromTheText() {
        assertEquals(
            listOf("text see:", "link https://a.nl/x", "text then\nmore"),
            split("see:\nhttps://a.nl/x.\nthen\nmore")
        )
    }

    @Test
    fun urlsWithOtherText_stayInline() {
        assertNull(split("go to https://a.nl now"))
        assertNull(split("[label](https://a.nl)"))
        assertNull(split("http://localhost"))
    }
}
