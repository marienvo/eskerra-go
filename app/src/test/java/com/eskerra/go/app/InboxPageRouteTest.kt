package com.eskerra.go.app

import com.eskerra.go.core.inbox.InboxEntry
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.feature.inbox.InboxUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InboxPageRouteTest {

    @Test
    fun inboxPage_isATabWithComposeInput() {
        assertTrue(shouldShowNewNoteInput(AppRoute.INBOX))
        assertFalse(AppRoute.hasBackButton(AppRoute.INBOX))
    }

    @Test
    fun inboxPage_reportsItsOwnReadiness() {
        assertFalse(isReadyOnComposition(AppRoute.INBOX))
    }

    @Test
    fun weekOpenedFromInbox_returnsToInbox() {
        assertEquals(AppRoute.INBOX, returnRouteFor(AppRoute.INBOX, null))
    }

    @Test
    fun shareOnInboxPage_staysThere() {
        assertEquals(ShareNavAction.NoOp, shareNavAction(AppRoute.INBOX, noteflowActive = true))
    }

    @Test
    fun inboxCount_isUnknownUntilRead() {
        assertNull(inboxCountOf(InboxUiState.Loading))
        assertNull(inboxCountOf(InboxUiState.Error("nope")))
        assertNull(inboxCountOf(InboxUiState.Content(emptyList(), isRefreshing = true)))
        assertEquals(0, inboxCountOf(InboxUiState.Empty))
    }

    @Test
    fun inboxCount_countsRows() {
        val note = NoteSummary(id = NoteId("Inbox/a.md"), title = "a", snippet = "", isInbox = true)
        assertEquals(1, inboxCountOf(InboxUiState.Content(listOf(InboxEntry.Note(note)))))
    }
}
