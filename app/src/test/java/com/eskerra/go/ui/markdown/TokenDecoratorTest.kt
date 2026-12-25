package com.eskerra.go.ui.markdown

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDecoration
import com.eskerra.go.core.markdown.EskerraFlavourDescriptor
import com.eskerra.go.core.model.MarkdownRenderSettings
import com.eskerra.go.core.model.TagDefinition
import java.time.LocalDateTime
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.parser.MarkdownParser
import org.junit.Assert.assertEquals
import org.junit.Test

class TokenDecoratorTest {

    private val settings = MarkdownRenderSettings(
        locale = "nl-NL",
        tags = mapOf("needs-review" to TagDefinition(displayName = "NEEDS Review"))
    )
    private val decorator = TokenDecorator(settings, LocalDateTime.of(2026, 7, 5, 12, 0))

    /** Decorates the paragraph of [markdown] that contains [rendered], the text built for it. */
    private fun decorate(rendered: AnnotatedString, markdown: String = rendered.text): String {
        val root = MarkdownParser(EskerraFlavourDescriptor()).buildMarkdownTreeFromString(markdown)
        val node = paragraphs(root).last()
        return decorator.decorate(rendered, markdown, node, setOf(CODE)).text
    }

    private fun decorate(text: String) = decorate(AnnotatedString(text))

    private fun paragraphs(node: ASTNode): List<ASTNode> =
        if (node.type == MarkdownElementTypes.PARAGRAPH) {
            listOf(node)
        } else {
            node.children.flatMap(::paragraphs)
        }

    @Test
    fun tags_useTheConfiguredNameOrTheSlug() {
        assertEquals("a  NEEDS Review  and  Follow up ", decorate("a #needs-review and #follow-up"))
        listOf("foo#bar", "#123", "#fff", "#x-", "https://a.nl/#frag").forEach {
            assertEquals(it, decorate(it))
        }
    }

    @Test
    fun actionTokens_becomePills() {
        assertEquals(" 📌 work · Yesterday ", decorate("@[work]2026-07-04_0900"))
    }

    @Test
    fun struckTokens_areCompleted() {
        val struck = AnnotatedString.Builder().apply {
            append("@")
            pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
            append("[work]2026-07-04_0900")
            pop()
        }.toAnnotatedString()

        assertEquals(" ✔️ work · Yesterday ", decorate(struck))
    }

    @Test
    fun codeSpans_areLeftAlone() {
        val code = AnnotatedString("#tag", listOf(AnnotatedString.Range(CODE, 0, 4)))

        assertEquals("#tag", decorate(code))
    }

    @Test
    fun total_sumsThePricesAboveItInTheList() {
        val markdown = "- a €1,50\n- b €2,25 x 2\n- \$total()\n- c €100"

        val root = MarkdownParser(EskerraFlavourDescriptor()).buildMarkdownTreeFromString(markdown)
        val total = paragraphs(root)[2]
        val out = decorator.decorate(AnnotatedString("\$total()"), markdown, total, emptySet())

        assertEquals(" € 6,00 ", out.text.replace('\u00a0', ' '))
    }

    private companion object {
        val CODE = SpanStyle(fontFamily = FontFamily.Monospace)
    }
}
