package com.eskerra.go.ui.markdown

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import com.eskerra.go.core.markdown.PreparedSegment
import com.eskerra.go.core.markdown.prepareVaultMarkdown
import com.mikepenz.markdown.annotator.DefaultAnnotatorSettings
import com.mikepenz.markdown.annotator.buildMarkdownAnnotatedString
import com.mikepenz.markdown.model.MarkdownAnnotator
import com.mikepenz.markdown.model.State
import kotlinx.coroutines.runBlocking
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode

/** What a reader sees: every paragraph of [markdown] built with [annotator], on the JVM. */
internal fun renderParagraphs(markdown: String, annotator: MarkdownAnnotator): AnnotatedString {
    val prepared = runBlocking { prepareVaultMarkdown(markdown) }
    val settings = DefaultAnnotatorSettings(TextLinkStyles(), SpanStyle(), annotator)
    val out = AnnotatedString.Builder()
    fun walk(content: String, node: ASTNode) {
        if (node.type == MarkdownElementTypes.PARAGRAPH) {
            if (out.length > 0) out.append('\n')
            out.append(content.buildMarkdownAnnotatedString(node, TextStyle(), settings))
        } else {
            node.children.forEach { walk(content, it) }
        }
    }
    prepared.segments.filterIsInstance<PreparedSegment.Markdown>().forEach {
        val state = it.state as State.Success
        walk(state.content, state.node)
    }
    return out.toAnnotatedString()
}
