package com.eskerra.go.core.markdown

import org.intellij.markdown.IElementType
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode

/** Separates the lone-URL lines of a paragraph from the text around them. */
object ParagraphLines {

    sealed interface Part {
        data class Text(val node: ASTNode) : Part

        data class Link(val url: String) : Part
    }

    /** `null` when no line of [paragraph] is a lone URL that [accept] allows. */
    fun split(content: String, paragraph: ASTNode, accept: (String) -> Boolean): List<Part>? {
        val lines = mutableListOf(mutableListOf<ASTNode>())
        paragraph.children.forEach { child ->
            if (child.type == MarkdownTokenTypes.EOL) {
                lines += mutableListOf<ASTNode>()
            } else {
                lines.last() += child
            }
        }
        val urls = lines.map { line ->
            if (line.isEmpty()) return@map null
            val text = content.substring(line.first().startOffset, line.last().endOffset)
            LoneLink.urlOf(text)?.takeIf(accept)
        }
        if (urls.all { it == null }) return null

        val parts = mutableListOf<Part>()
        val run = mutableListOf<ASTNode>()
        fun flush() {
            if (run.isNotEmpty()) parts += Part.Text(Lines(run.toList()))
            run.clear()
        }
        lines.zip(urls).forEach { (line, url) ->
            if (url != null) {
                flush()
                parts += Part.Link(url)
            } else {
                if (run.isNotEmpty()) run += eolBetween(paragraph, run.last(), line)
                run += line
            }
        }
        flush()
        return parts
    }

    private fun eolBetween(paragraph: ASTNode, last: ASTNode, next: List<ASTNode>): List<ASTNode> =
        paragraph.children.filter {
            it.type == MarkdownTokenTypes.EOL &&
                it.startOffset >= last.endOffset &&
                it.startOffset < (next.firstOrNull()?.startOffset ?: 0)
        }

    private class Lines(override val children: List<ASTNode>) : ASTNode {
        override val type: IElementType = MarkdownElementTypes.PARAGRAPH
        override val startOffset: Int = children.first().startOffset
        override val endOffset: Int = children.last().endOffset
        override val parent: ASTNode? = null
    }
}
