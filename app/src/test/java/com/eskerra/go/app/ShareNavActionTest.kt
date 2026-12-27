package com.eskerra.go.app

import org.junit.Assert.assertEquals
import org.junit.Test

class ShareNavActionTest {

    @Test
    fun inboxKeepsTheUserWhereTheyAre() {
        assertEquals(
            ShareNavAction.NoOp,
            shareNavAction(AppRoute.INBOX, noteflowActive = true)
        )
    }

    @Test
    fun noteReaderKeepsTheUserWhereTheyAre() {
        assertEquals(
            ShareNavAction.NoOp,
            shareNavAction(AppRoute.NOTE_PATTERN, noteflowActive = true)
        )
        assertEquals(
            ShareNavAction.NoOp,
            shareNavAction(
                AppRoute.note(com.eskerra.go.core.model.NoteId("Inbox/a.md")),
                noteflowActive = true
            )
        )
    }

    @Test
    fun searchRoutesArePoppedSoTheShareCannotLandInTheQuery() {
        assertEquals(
            ShareNavAction.PopSearch,
            shareNavAction(AppRoute.SEARCH, noteflowActive = true)
        )
        assertEquals(
            ShareNavAction.PopSearch,
            shareNavAction(AppRoute.SEARCH, noteflowActive = true)
        )
    }

    @Test
    fun aBoardHasNoPillSoTheShareGoesToTheNoteflow() {
        listOf(AppRoute.INBOX, AppRoute.SEARCH, AppRoute.NOTE_PATTERN).forEach {
            assertEquals(
                ShareNavAction.ShowNoteflowHome,
                shareNavAction(it, noteflowActive = false)
            )
        }
    }

    @Test
    fun unknownRouteKeepsTheUserWhereTheyAre() {
        assertEquals(ShareNavAction.NoOp, shareNavAction(null, noteflowActive = true))
        assertEquals(ShareNavAction.NoOp, shareNavAction("some-other-route", noteflowActive = true))
    }
}
