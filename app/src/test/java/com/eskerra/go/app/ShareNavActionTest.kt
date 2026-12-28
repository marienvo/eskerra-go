package com.eskerra.go.app

import org.junit.Assert.assertEquals
import org.junit.Test

class ShareNavActionTest {

    @Test
    fun inboxKeepsTheUserWhereTheyAre() {
        assertEquals(
            ShareNavAction.NoOp,
            shareNavAction(AppRoute.HOME, noteflowActive = true)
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
    fun moreAndSearchGiveWayToHome_soTheShareCannotLandInTheQuery() {
        listOf(AppRoute.MORE, AppRoute.SEARCH).forEach {
            assertEquals(ShareNavAction.ShowHome, shareNavAction(it, noteflowActive = true))
        }
    }

    @Test
    fun aBoardHasNoPillSoTheShareGoesToTheNoteflow() {
        listOf(AppRoute.HOME, AppRoute.SEARCH, AppRoute.NOTE_PATTERN).forEach {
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
