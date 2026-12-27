package com.eskerra.go.ui.markdown

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import com.eskerra.go.core.markdown.VaultMarkdownPreprocess
import com.eskerra.go.core.markdown.VaultReadonlyLink
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteRegistry
import com.mikepenz.markdown.annotator.AnnotatorSettings
import com.mikepenz.markdown.annotator.buildMarkdownAnnotatedString
import com.mikepenz.markdown.model.MarkdownAnnotator
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode

/**
 * Builds a [MarkdownAnnotator] that adds the Eskerra link rule on top of the standard
 * markdown rendering (spec §8.3 link tones; pills are applied by [TokenDecorator]). It degrades gracefully: if a
 * node is not intercepted, the library renders it with its defaults.
 */
object VaultMarkdownAnnotator {

    private val ESCAPED_LABEL_CHAR = Regex("""\\([\\\[\]])""")

    fun build(
        registry: NoteRegistry,
        status: VaultReadonlyLink.IndexStatus,
        onLinkTap: (String) -> Unit,
        sourceNoteId: NoteId? = null,
        preserveLineBreaks: Boolean = false
    ): MarkdownAnnotator = EskerraInlineNodes.annotator(preserveLineBreaks) {
            content,
            node,
            nested
        ->
        when (node.type) {
            MarkdownElementTypes.INLINE_LINK -> appendLink(
                this,
                content,
                node,
                registry,
                status,
                sourceNoteId,
                onLinkTap,
                nested
            )
            else -> false
        }
    }

    private fun textOf(content: String, node: ASTNode): String =
        content.substring(node.startOffset, node.endOffset)

    private fun childOfType(node: ASTNode, type: org.intellij.markdown.IElementType): ASTNode? =
        node.children.firstOrNull { it.type == type }

    private fun appendLink(
        builder: AnnotatedString.Builder,
        content: String,
        node: ASTNode,
        registry: NoteRegistry,
        status: VaultReadonlyLink.IndexStatus,
        sourceNoteId: NoteId?,
        onLinkTap: (String) -> Unit,
        nested: AnnotatorSettings
    ): Boolean {
        val labelNode = childOfType(node, MarkdownElementTypes.LINK_TEXT) ?: return false
        val destNode = childOfType(node, MarkdownElementTypes.LINK_DESTINATION) ?: return false
        val label = textOf(content, labelNode).removeSurrounding("[", "]")
        val href = textOf(content, destNode).trim().removeSurrounding("<", ">")

        val tone = VaultReadonlyLink.toneFor(href, registry, status, sourceNoteId)
        // Underlined, or a note that is still to be made reads as plain text.
        val target = VaultReadonlyLink.targetFor(href, registry, sourceNoteId)
        val style = TextLinkStyles(
            style = SpanStyle(
                color = VaultMarkdownTokens.linkColor(tone),
                textDecoration = TextDecoration.Underline
                    .takeIf { target is VaultReadonlyLink.LinkTarget.Missing }
            )
        )
        builder.withLink(
            LinkAnnotation.Clickable(
                tag = href,
                styles = style,
                linkInteractionListener = { onLinkTap(href) }
            )
        ) {
            if (href.startsWith(VaultMarkdownPreprocess.VAULT_READONLY_WIKI_LINK_SCHEME)) {
                append(label.replace(ESCAPED_LABEL_CHAR, "$1"))
            } else {
                // Children between the label's brackets, so `[**bold**](…)` renders bold.
                buildMarkdownAnnotatedString(
                    content,
                    labelNode.children.drop(1).dropLast(1),
                    nested
                )
            }
        }
        return true
    }
}
