package com.eskerra.go.core.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SelectionDraftTest {

    @Test
    fun firstLineBecomesTheTitleWithTheCaretBehindIt() {
        assertEquals(ShareDraft("Buy milk", 8), SelectionDraft.build("  Buy milk \n"))
        assertEquals(
            ShareDraft("Groceries\n\nmilk", 9),
            SelectionDraft.build("Groceries\r\n\r\nmilk")
        )
    }

    @Test
    fun aLineTooLongForATitleLeavesTheTitleEmpty() {
        val long = "a".repeat(ShareTitleText.MAX_TITLE_LENGTH + 1)

        assertEquals(ShareDraft("\n\n$long", 0), SelectionDraft.build(long))
    }

    @Test
    fun aBareUrlIsNeverTheTitle() {
        assertEquals(
            ShareDraft("\n\nhttps://example.com/a", 0),
            SelectionDraft.build("https://example.com/a")
        )
    }

    @Test
    fun blankSelectionGivesNothing() {
        assertNull(SelectionDraft.build(" \n "))
    }

    @Test
    fun aHugeSelectionIsCapped() {
        val draft = SelectionDraft.build("t\n" + "b".repeat(BuildShareDraft.MAX_SHARED_BODY_CHARS))

        assertEquals(BuildShareDraft.MAX_SHARED_BODY_CHARS + 1, draft?.text?.length)
    }
}
