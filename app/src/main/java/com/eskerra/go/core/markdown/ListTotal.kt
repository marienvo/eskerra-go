package com.eskerra.go.core.markdown

import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode

/** The prices a `$total()` token sums: those above it in its nearest list, nested ones included. */
object ListTotal {

    const val TOKEN = "\$total()"

    private val CODE_SPAN = Regex("""(`+).*?\1""")

    /** [tokenOffset] is the token's position in [content]; [node] is the block that holds it. */
    fun pricesAbove(
        content: String,
        node: ASTNode,
        tokenOffset: Int,
        scanner: PriceScanner
    ): List<PriceScanner.Price> {
        val list = generateSequence(node) { it.parent }.firstOrNull { it.isList() }
            ?: return emptyList()
        val prices = mutableListOf<PriceScanner.Price>()
        fun walk(current: ASTNode) {
            if (current.startOffset >= tokenOffset) return
            if (current.type != MarkdownElementTypes.PARAGRAPH) {
                current.children.forEach(::walk)
                return
            }
            val end = minOf(current.endOffset, tokenOffset)
            val text = content.substring(current.startOffset, end)
                .replace(CODE_SPAN) { " ".repeat(it.value.length) }
            prices += scanner.scan(text)
        }
        walk(list)
        return prices
    }

    private fun ASTNode.isList(): Boolean = type == MarkdownElementTypes.UNORDERED_LIST ||
        type == MarkdownElementTypes.ORDERED_LIST
}
