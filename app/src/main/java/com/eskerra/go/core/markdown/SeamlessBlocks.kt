package com.eskerra.go.core.markdown

import com.mikepenz.markdown.model.State
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode

/**
 * A lazily rendered part of a Markdown text. When a list is cut in two, [continuesList] and
 * [listContinues] mark the cut ends, so the renderer can leave out the spacing a whole list has
 * around it.
 */
data class SeamlessBlock(
    val segment: PreparedSegment,
    val continuesList: Boolean = false,
    val listContinues: Boolean = false
)

/**
 * Splits a [PreparedMarkdown] like [LazyNoteBlocks], but so that the blocks below each other look
 * exactly like the whole: Home shows several texts of any length in one list and must not change
 * its look for that. Two differences follow:
 *
 * - The renderer puts a little space before every node, blank lines included. [LazyNoteBlocks] drops
 *   those nodes; here they stay with the block that follows them.
 * - Lists are cut by the number of lines they show, nested items included. Ordered lists are cut
 *   too, but only when their source numbers count up by one: the renderer restarts from the
 *   number written on the first item of a part.
 */
object SeamlessBlocks {

    /** Small, because everything in a block is composed as soon as one line of it is visible. */
    const val LIST_LINES_PER_BLOCK = 5

    fun split(prepared: PreparedMarkdown): List<SeamlessBlock> =
        prepared.segments.flatMap { segment ->
            val success = (segment as? PreparedSegment.Markdown)?.state as? State.Success
            if (success == null) listOf(SeamlessBlock(segment)) else splitRun(success)
        }

    private fun splitRun(success: State.Success): List<SeamlessBlock> {
        val blocks = mutableListOf<SeamlessBlock>()
        var before = emptyList<ASTNode>()
        for (node in success.node.children) {
            if (!LazyNoteBlocks.isRenderableTopLevel(node.type)) {
                before = before + node
                continue
            }
            val parts = listParts(node, success.content)
            parts.forEachIndexed { index, part ->
                blocks += SeamlessBlock(
                    segment = markdown(success, if (index == 0) before + part else listOf(part)),
                    continuesList = index > 0,
                    listContinues = index < parts.lastIndex
                )
            }
            before = emptyList()
        }
        if (before.isNotEmpty()) blocks += SeamlessBlock(markdown(success, before))
        return blocks
    }

    private fun markdown(success: State.Success, nodes: List<ASTNode>) =
        PreparedSegment.Markdown(LazyNoteBlocks.regroup(success, nodes))

    private fun listParts(node: ASTNode, content: String): List<ASTNode> {
        val items = node.children.filter { it.type == MarkdownElementTypes.LIST_ITEM }
        val splittable = when (node.type) {
            MarkdownElementTypes.UNORDERED_LIST -> true
            MarkdownElementTypes.ORDERED_LIST -> countsUp(items, content)
            else -> false
        }
        val parts = if (splittable) groupByLines(items) else emptyList()
        if (parts.size < 2) return listOf(node)
        return parts.map { LazyNoteBlocks.GroupedNode(node.type, it) }
    }

    private fun groupByLines(items: List<ASTNode>): List<List<ASTNode>> {
        val groups = mutableListOf<MutableList<ASTNode>>()
        var lines = LIST_LINES_PER_BLOCK
        for (item in items) {
            if (lines >= LIST_LINES_PER_BLOCK) {
                groups += mutableListOf<ASTNode>()
                lines = 0
            }
            groups.last() += item
            lines += itemCount(item)
        }
        return groups
    }

    private fun itemCount(node: ASTNode): Int =
        (if (node.type == MarkdownElementTypes.LIST_ITEM) 1 else 0) +
            node.children.sumOf(::itemCount)

    private fun countsUp(items: List<ASTNode>, content: String): Boolean {
        val numbers = items.map { item ->
            content.substring(item.startOffset, item.endOffset).trimStart()
                .takeWhile(Char::isDigit).toIntOrNull()
        }
        return numbers.zipWithNext().all { (a, b) -> a != null && b == a + 1 }
    }
}
