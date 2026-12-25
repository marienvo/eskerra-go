package com.eskerra.go.core.markdown

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IndexNotesTest {

    @Test
    fun layout_isReadFromFrontmatter() {
        assertEquals(IndexNotes.Layout.VISUAL, layout("layout: Visual index"))
        assertEquals(IndexNotes.Layout.DESCRIPTIVE, layout("layout: \"Descriptive index\""))
        assertNull(layout("layout: Note"))
        assertNull(IndexNotes.layoutOf(null))
    }

    @Test
    fun onlyTopLevelLoneLinkBulletsBecomeCards() {
        val body = "intro\n- [[A]]\n* [[B|bee]]\n  - [[nested]]\n- [[C]] text\n```\n- [[D]]\n```"

        val cards = IndexNotes.split(body).filterIsInstance<IndexNotes.Part.Card>()

        // B has an indented child, so it stays a list.
        assertEquals(listOf("A"), cards.map { it.inner })
    }

    @Test
    fun preparedBody_hasCardsOnlyForIndexNotes() = runBlocking {
        val note = "---\nlayout: Visual index\n---\n- [[A]]\n"

        val card = prepareVaultMarkdown(note).segments.single() as PreparedSegment.IndexCard
        val plain = prepareVaultMarkdown("- [[A]]\n").segments.single()

        assertEquals("A", card.inner)
        assertEquals(PreparedSegment.Markdown::class, plain::class)
    }

    @Test
    fun card_takesTitleFirstParagraphAndFirstImage() {
        val card = NoteCard.derive(
            "---\ntags: x\n---\n# Trip ##\n\n![[map.png]]\n\n" +
                "Going **north** to [the lake](l.md).\nSecond line.\n\nMore."
        )

        assertEquals("Trip", card.title)
        assertEquals("Going north to the lake. Second line.", card.description)
        assertEquals("eskerra-embed:map.png", card.imageSrc)
    }

    @Test
    fun card_ignoresFencedContent() {
        val card = NoteCard.derive("```\n# not a title\n![x](x.png)\n```\nText")

        assertEquals(NoteCard(null, "Text", null), card)
    }

    private fun layout(line: String) = IndexNotes.layoutOf("---\n$line\n---")
}
