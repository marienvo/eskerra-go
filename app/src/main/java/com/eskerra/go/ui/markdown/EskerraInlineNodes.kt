package com.eskerra.go.ui.markdown

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.em
import com.eskerra.go.core.markdown.EskerraElementTypes
import com.eskerra.go.core.markdown.ShortUrl
import com.eskerra.go.ui.selection.SELECTION_URL_TAG
import com.mikepenz.markdown.annotator.AnnotatorSettings
import com.mikepenz.markdown.annotator.DefaultAnnotatorSettings
import com.mikepenz.markdown.annotator.buildMarkdownAnnotatedString
import com.mikepenz.markdown.model.MarkdownAnnotator
import com.mikepenz.markdown.model.markdownAnnotator
import com.mikepenz.markdown.model.markdownAnnotatorConfig
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMTokenTypes

/** An extra inline rule; [nested] renders child nodes through the same annotator. */
internal typealias InlineRule =
    AnnotatedString.Builder.(content: String, node: ASTNode, nested: AnnotatorSettings) -> Boolean

/**
 * The inline nodes the markdown library would otherwise drop from the text: the Eskerra
 * `==highlight==` and `%%muted%%` spans, a lone `~`, and inline HTML.
 */
internal object EskerraInlineNodes {

    private val FORMAT_TAG = Regex("""<(/?)(sub|sup|u)\s*>""", RegexOption.IGNORE_CASE)
    private val BREAK_TAG = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)

    fun annotator(
        preserveLineBreaks: Boolean = false,
        rule: InlineRule = { _, _, _ -> false }
    ): MarkdownAnnotator {
        lateinit var nested: AnnotatorSettings
        val annotator = markdownAnnotator(
            annotate = { content, node ->
                rule(content, node, nested) || appendNode(this, content, node, nested)
            },
            config = markdownAnnotatorConfig(eolAsNewLine = preserveLineBreaks)
        )
        nested = DefaultAnnotatorSettings(
            linkTextSpanStyle = TextLinkStyles(
                style = SpanStyle(color = VaultMarkdownTokens.ExternalSite)
            ),
            codeSpanStyle = VaultMarkdownTokens.NestedCodeStyle,
            annotator = annotator
        )
        return annotator
    }

    private fun appendNode(
        builder: AnnotatedString.Builder,
        content: String,
        node: ASTNode,
        nested: AnnotatorSettings
    ): Boolean {
        val parent = node.parent?.type
        when (node.type) {
            EskerraElementTypes.HIGHLIGHT -> appendStyled(
                builder,
                content,
                node,
                SpanStyle(background = VaultMarkdownTokens.Highlight),
                nested
            )
            EskerraElementTypes.MUTED -> appendStyled(
                builder,
                content,
                node,
                SpanStyle(color = VaultMarkdownTokens.PercentMuted, fontSize = 0.88.em),
                nested
            )
            EskerraElementTypes.HIGHLIGHT_MARK ->
                if (parent != EskerraElementTypes.HIGHLIGHT) builder.append('=')
            EskerraElementTypes.MUTED_MARK ->
                if (parent != EskerraElementTypes.MUTED) builder.append('%')
            GFMTokenTypes.TILDE ->
                if (parent != GFMElementTypes.STRIKETHROUGH) builder.append('~')
            MarkdownTokenTypes.HTML_TAG -> appendHtmlTag(builder, content, node)
            MarkdownElementTypes.AUTOLINK, GFMTokenTypes.GFM_AUTOLINK ->
                return appendBareUrl(builder, content, node, nested)
            else -> return false
        }
        return true
    }

    /** A URL that is its own label is shown short; the link and a copy keep all of it. */
    private fun appendBareUrl(
        builder: AnnotatedString.Builder,
        content: String,
        node: ASTNode,
        nested: AnnotatorSettings
    ): Boolean {
        val asWritten = generateSequence(node.parent) { it.parent }.any {
            it.type == MarkdownElementTypes.LINK_TEXT || it.type == MarkdownElementTypes.CODE_SPAN
        }
        if (asWritten) return false
        val url = content.substring(node.startOffset, node.endOffset).removeSurrounding("<", ">")
        val label = ShortUrl.of(url)
        if (label == url) return false
        builder.pushStringAnnotation(SELECTION_URL_TAG, url)
        builder.withLink(LinkAnnotation.Url(url, nested.linkTextSpanStyle)) { append(label) }
        builder.pop()
        return true
    }

    private fun appendStyled(
        builder: AnnotatedString.Builder,
        content: String,
        node: ASTNode,
        style: SpanStyle,
        nested: AnnotatorSettings
    ) {
        builder.pushStyle(style)
        builder.buildMarkdownAnnotatedString(content, node.children, nested)
        builder.pop()
    }

    /** `<br>`, and paired `<sub>`, `<sup>`, `<u>` within one parent; other tags stay literal. */
    private fun appendHtmlTag(builder: AnnotatedString.Builder, content: String, node: ASTNode) {
        val raw = content.substring(node.startOffset, node.endOffset)
        if (raw.startsWith("<!--")) return
        if (BREAK_TAG.matches(raw)) {
            builder.append('\n')
            return
        }
        val tag = FORMAT_TAG.matchEntire(raw)
        if (tag == null || !hasPartner(content, node, tag)) {
            builder.append(raw)
            return
        }
        if (tag.groupValues[1].isNotEmpty()) {
            builder.pop()
            return
        }
        builder.pushStyle(
            when (tag.groupValues[2].lowercase()) {
                "sub" -> SpanStyle(baselineShift = BaselineShift.Subscript, fontSize = 0.75.em)
                "sup" -> SpanStyle(baselineShift = BaselineShift.Superscript, fontSize = 0.75.em)
                else -> SpanStyle(textDecoration = TextDecoration.Underline)
            }
        )
    }

    /** Whether the tag closes, or is closed by, a tag of the same name among its siblings. */
    private fun hasPartner(content: String, node: ASTNode, tag: MatchResult): Boolean {
        val siblings = node.parent?.children ?: return false
        val closing = tag.groupValues[1].isNotEmpty()
        val name = tag.groupValues[2].lowercase()
        val open = ArrayDeque<ASTNode>()
        for (sibling in siblings) {
            if (sibling.type != MarkdownTokenTypes.HTML_TAG) continue
            val match = FORMAT_TAG.matchEntire(
                content.substring(sibling.startOffset, sibling.endOffset)
            ) ?: continue
            if (match.groupValues[2].lowercase() != name) continue
            if (match.groupValues[1].isEmpty()) {
                open.addLast(sibling)
                continue
            }
            val opener = open.removeLastOrNull() ?: continue
            if (node === if (closing) sibling else opener) return true
        }
        return false
    }
}
