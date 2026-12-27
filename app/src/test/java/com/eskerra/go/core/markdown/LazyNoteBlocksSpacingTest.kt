package com.eskerra.go.core.markdown

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class LazyNoteBlocksSpacingTest {

    private suspend fun gaps(markdown: String): List<Boolean> =
        LazyNoteBlocks.splitWithSourceRanges(prepareVaultMarkdown(markdown))
            .map { it.blankLineBefore }

    @Test
    fun paragraphsSeparatedByBlankLine_haveGap() = runTest {
        assertEquals(listOf(false, true), gaps("First.\n\nSecond."))
    }

    @Test
    fun headingDirectlyFollowedByText_hasNoGap() = runTest {
        assertEquals(listOf(false, false, true), gaps("# Title\nText.\n\nMore."))
    }

    @Test
    fun severalBlankLines_countAsOneGap() = runTest {
        assertEquals(listOf(false, true), gaps("First.\n\n\n\nSecond."))
    }

    @Test
    fun leadingBlankLine_givesNoGapAboveFirstBlock() = runTest {
        assertEquals(listOf(false), gaps("\n\nFirst."))
    }

    @Test
    fun continuationChunksOfList_haveNoGap() = runTest {
        val list = (1..25).joinToString("\n") { "- item $it" }

        assertEquals(listOf(false, true, false, false), gaps("Intro.\n\n$list"))
    }

    @Test
    fun calloutKeepsBlankLinesOnBothSides() = runTest {
        assertEquals(
            listOf(false, true, true),
            gaps("Before.\n\n> [!note]\n> Body\n\nAfter.")
        )
    }

    @Test
    fun calloutWithoutBlankLines_hasNoGaps() = runTest {
        assertEquals(
            listOf(false, false, false),
            gaps("Before.\n> [!note]\n> Body\n# After")
        )
    }

    @Test
    fun indexCards_followSourceBlankLines() = runTest {
        val note = "---\nlayout: Visual index\n---\nIntro.\n\n- [[a]]\n- [[b]]\n\nOutro."

        assertEquals(listOf(false, true, false, true), gaps(note))
    }
}
