package com.eskerra.go.core.todayhub

import com.eskerra.go.core.inbox.NoteTokens
import com.eskerra.go.core.markdown.SeamlessBlocks
import com.eskerra.go.core.markdown.prepareVaultMarkdown
import com.eskerra.go.core.todayhub.WeekLineLocator.Location
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WeekLineLocatorTest {

    private suspend fun column(source: String) =
        WeekLineLocator.Column(source, SeamlessBlocks.split(prepareVaultMarkdown(source)))

    private suspend fun locate(anchor: WeekLineAnchor, vararg sources: String) =
        WeekLineLocator.locate(sources.map { column(it) }, anchor)

    private fun text(line: String) = WeekLineAnchor.Text(line)

    @Test
    fun findsTheBlockInTheRightColumn() = runTest {
        val found = locate(text("Third"), "First", "Second\n\nThird")

        assertEquals(Location(column = 1, block = 1), found)
    }

    @Test
    fun cutListPointsAtThePartHoldingTheItem() = runTest {
        val list = (1..12).joinToString("\n") { "- item $it" }

        assertEquals(Location(0, 2), locate(text("- item 11"), list))
    }

    @Test
    fun wikiLinkLineIsFoundInItsRewrittenForm() = runTest {
        val source = "Intro\n\nCall [[Some Note]] today"

        assertEquals(Location(0, 1), locate(text("Call [[Some Note]] today"), source))
    }

    @Test
    fun lineInsideACalloutPointsAtTheCallout() = runTest {
        val source = "Before\n\n> [!tip] Heads up\n> Bring the keys"

        assertEquals(Location(0, 2), locate(text("> Bring the keys"), source))
        assertEquals(Location(0, 2), locate(text("> [!tip] Heads up"), source))
    }

    @Test
    fun tokenAnchorTellsEqualDatesApartByTheirLine() = runTest {
        val source = "Alpha @2026-11-24\n\nBeta @2026-11-24"
        val beta = NoteTokens.scan(source)[1]

        assertEquals(Location(0, 1), locate(WeekLineAnchor.Token(beta.anchor), source))
    }

    @Test
    fun changedLineIsNotFound() = runTest {
        assertNull(locate(text("Gone"), "Still here"))
        assertNull(locate(WeekLineAnchor.Token("nothing"), "Alpha @2026-11-24"))
    }
}
