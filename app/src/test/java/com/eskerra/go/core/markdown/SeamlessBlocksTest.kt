package com.eskerra.go.core.markdown

import com.mikepenz.markdown.model.State
import kotlinx.coroutines.test.runTest
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeamlessBlocksTest {

    private suspend fun split(markdown: String) =
        SeamlessBlocks.split(prepareVaultMarkdown(markdown))

    private fun SeamlessBlock.nodes(): List<ASTNode> =
        ((segment as PreparedSegment.Markdown).state as State.Success).node.children

    private fun place(node: ASTNode) = Triple(node.type, node.startOffset, node.endOffset)

    private fun SeamlessBlock.items() =
        nodes().last().children.filter { it.type == MarkdownElementTypes.LIST_ITEM }

    @Test
    fun blankLinesStayWithTheNextBlock_becauseTheRendererGivesThemSpace() = runTest {
        val markdown = "# Heading\n\n\nFirst\n\nSecond\n\n"
        val whole = (prepareVaultMarkdown(markdown).segments.single() as PreparedSegment.Markdown)
            .state as State.Success

        val blocks = split(markdown)

        assertEquals(whole.node.children.map(::place), blocks.flatMap { it.nodes() }.map(::place))
        assertTrue(blocks.none { it.continuesList || it.listContinues })
    }

    @Test
    fun longList_isCutAndMarksOnlyItsCutEnds() = runTest {
        val blocks = split((1..12).joinToString("\n") { "- item $it" })

        assertEquals(listOf(5, 5, 2), blocks.map { it.items().size })
        assertEquals(listOf(false, true, true), blocks.map { it.continuesList })
        assertEquals(listOf(true, true, false), blocks.map { it.listContinues })
    }

    @Test
    fun nestedItemsCountAsLines() = runTest {
        val markdown = (1..4).joinToString("\n") { "- parent $it\n  - a\n  - b\n  - c\n  - d" }

        assertEquals(listOf(1, 1, 1, 1), split(markdown).map { it.items().size })
    }

    @Test
    fun orderedListCountingUp_isCutOnItsOwnNumbers() = runTest {
        val markdown = (3..14).joinToString("\n") { "$it. step" }

        val firstNumbers = split(markdown).map { block ->
            val item = block.items().first()
            markdown.substring(item.startOffset).takeWhile(Char::isDigit)
        }

        assertEquals(listOf("3", "8", "13"), firstNumbers)
    }

    @Test
    fun orderedListWithRepeatedNumbers_staysWhole() = runTest {
        val block = split((1..12).joinToString("\n") { "1. step" }).single()

        assertEquals(12, block.items().size)
    }

    @Test
    fun calloutsStayWhole() = runTest {
        val blocks = split("Before\n\n> [!note] Title\n> body\n\nAfter")

        assertEquals(1, blocks.count { it.segment is PreparedSegment.Callout })
        assertTrue(blocks.size >= 3)
    }
}
