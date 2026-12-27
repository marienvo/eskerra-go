package com.eskerra.go.ui.markdown

import androidx.compose.ui.text.LinkAnnotation
import com.eskerra.go.core.markdown.VaultReadonlyLink
import com.eskerra.go.core.model.NoteRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EskerraInlineRenderingTest {

    private val annotator = VaultMarkdownAnnotator.build(
        registry = NoteRegistry(emptyList()),
        status = VaultReadonlyLink.IndexStatus.READY,
        onLinkTap = {}
    )

    private fun render(markdown: String) = renderParagraphs(markdown, annotator)

    private fun highlighted(markdown: String): List<String> {
        val text = render(markdown)
        return text.spanStyles
            .filter { it.item.background == VaultMarkdownTokens.Highlight }
            .map { text.text.substring(it.start, it.end) }
    }

    @Test
    fun highlight_hidesMarksAndStylesContent() {
        assertEquals("a marked bold text b", render("a ==marked **bold** text== b").text)
        assertEquals(listOf("marked bold text"), highlighted("a ==marked **bold** text== b"))
    }

    @Test
    fun percentMuted_hidesMarks() {
        assertEquals("a note b", render("a %%note%% b").text)
    }

    @Test
    fun unpairedAndLongerRuns_stayLiteral() {
        listOf("a == b", "x = y", "100%", "%% open", "===x===", "a ==b").forEach {
            assertEquals(it, render(it).text)
        }
    }

    @Test
    fun highlight_isNotAppliedInCode() {
        assertTrue(highlighted("`==raw==`").isEmpty())
        assertTrue(render("`==raw==`").text.contains("==raw=="))
    }

    @Test
    fun dollarsAndTildes_areNotDropped() {
        assertEquals("kost \$5 en \$6, ~7", render("kost \$5 en \$6, ~7").text)
        assertEquals("\$total()", render("\$total()").text)
    }

    @Test
    fun strikethrough_stillHidesItsTildes() {
        assertEquals("gone", render("~~gone~~").text)
    }

    @Test
    fun inlineHtml_formatsKnownTagsAndKeepsOthers() {
        assertEquals("H2O x2 u\nnext", render("H<sub>2</sub>O x<sup>2</sup> <u>u</u><br>next").text)
        assertEquals("a <sub> alone <span>s</span>", render("a <sub> alone <span>s</span>").text)
    }

    @Test
    fun linkLabel_keepsInlineFormatting() {
        assertEquals("Bold label", render("[**Bold** label](https://example.com)").text)
    }

    @Test
    fun bareUrlIsShownShortAndOpensTheWholeOne() {
        val url = "https://github.com/someone/a-rather-long-repository/pull/165"

        listOf("see $url", "see <$url>").forEach { markdown ->
            val text = render(markdown)

            assertEquals("see github.com/someone/…", text.text)
            val link = text.getLinkAnnotations(0, text.length).single()
            assertEquals(url, (link.item as LinkAnnotation.Url).url)
        }
    }

    @Test
    fun urlUsedAsALabelOrInCodeStaysWhole() {
        val url = "https://github.com/someone/a-rather-long-repository"

        assertEquals(url, render("[$url](https://example.com)").text)
        assertEquals(url, render("`$url`").text.trim())
    }

    @Test
    fun wikiLinkInCode_staysSource() {
        assertTrue(render("`[[a]]` and [[b]]").text.contains("[[a]]"))
        assertTrue(render("`[[a]]` and [[b]]").text.endsWith("and b"))
    }
}
