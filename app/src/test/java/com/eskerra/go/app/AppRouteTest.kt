package com.eskerra.go.app

import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.core.model.NoteId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppRouteTest {

    @Test
    fun noteRouteDelegatesToNoteRouteCodec() {
        val noteId = NoteId("Inbox/First.md")
        val expected = "note/${NoteRouteCodec.encode(noteId.value)}"
        assertEquals(expected, AppRoute.note(noteId))
    }

    @Test
    fun notificationNoteRouteCarriesItsSource() {
        val noteId = NoteId("Flow/Work/2026-11-01.md")
        val route = AppRoute.note(noteId, NoteOpenSource.NOTIFICATION)

        assertEquals(
            "note/${NoteRouteCodec.encode(noteId.value)}?source=notification",
            route
        )
        assertTrue(AppRoute.isNotificationNoteSource(NoteOpenSource.NOTIFICATION.routeValue))
        assertFalse(AppRoute.isNotificationNoteSource(NoteOpenSource.IN_APP.routeValue))
        assertFalse(AppRoute.isNotificationNoteSource(null))
    }

    @Test
    fun editorRouteDelegatesToNoteRouteCodec() {
        val noteId = NoteId("Inbox/First.md")
        val expected = "editor/${NoteRouteCodec.encode(noteId.value)}"
        assertEquals(expected, AppRoute.editor(noteId))
    }

    @Test
    fun decodeNoteIdDelegatesToNoteRouteCodec() {
        val raw = NoteRouteCodec.encode("Inbox/First.md")
        assertEquals(NoteId("Inbox/First.md"), AppRoute.decodeNoteId(raw))
    }

    @Test
    fun decodeEditorNoteIdDelegatesToNoteRouteCodec() {
        val raw = NoteRouteCodec.encode("Inbox/First.md")
        assertEquals(NoteId("Inbox/First.md"), AppRoute.decodeEditorNoteId(raw))
    }

    @Test
    fun routeEncodingHandlesNestedPathsAndSpaces() {
        val noteId = NoteId("Projects/My App/Meeting Notes.md")
        val encoded = NoteRouteCodec.encode(noteId.value)
        val noteRoute = AppRoute.note(noteId)
        val editorRoute = AppRoute.editor(noteId)

        assertEquals(
            NoteId("Projects/My App/Meeting Notes.md"),
            AppRoute.decodeNoteId(encoded)
        )
        assertEquals(
            NoteId("Projects/My App/Meeting Notes.md"),
            AppRoute.decodeEditorNoteId(encoded)
        )
        assertEquals("note/$encoded", noteRoute)
        assertEquals("editor/$encoded", editorRoute)
    }

    @Test
    fun isConcreteNoteRoute_matchesNoteReaderRoutesOnly() {
        val noteId = NoteId("Inbox/First.md")

        assertTrue(AppRoute.isConcreteNoteRoute(AppRoute.note(noteId)))
        assertFalse(AppRoute.isConcreteNoteRoute(AppRoute.NOTE_PATTERN))
        assertFalse(AppRoute.isConcreteNoteRoute(AppRoute.EDITOR_PATTERN))
        assertFalse(AppRoute.isConcreteNoteRoute(AppRoute.INBOX))
        assertFalse(AppRoute.isConcreteNoteRoute(null))
    }

    @Test
    fun isNoteReaderRoute_matchesBothThePatternAndConcreteRoutes() {
        val noteId = NoteId("Inbox/First.md")

        // NavDestination.route reports the raw pattern, not the filled-in path.
        assertTrue(AppRoute.isNoteReaderRoute(AppRoute.NOTE_PATTERN))
        assertTrue(AppRoute.isNoteReaderRoute(AppRoute.note(noteId)))
        assertFalse(AppRoute.isNoteReaderRoute(AppRoute.EDITOR_PATTERN))
        assertFalse(AppRoute.isNoteReaderRoute(AppRoute.INBOX))
        assertFalse(AppRoute.isNoteReaderRoute(null))
    }

    @Test
    fun boardRouteIsOneSegmentWhateverTheFolderIsCalled() {
        assertEquals(
            "board/Topics%2FC%2B%2B%20100%25",
            AppRoute.board(BoardRef("Topics/C++ 100%"))
        )
    }

    @Test
    fun backButtonShowsOnTheReaderAndOnABoard() {
        assertTrue(AppRoute.hasBackButton(AppRoute.NOTE_PATTERN))
        assertTrue(AppRoute.hasBackButton(AppRoute.BOARD_PATTERN))
        assertFalse(AppRoute.hasBackButton(AppRoute.INBOX))
        assertFalse(AppRoute.hasBackButton(null))
    }

    @Test
    fun invalidRouteIdsDoNotCrash() {
        val decoded = AppRoute.decodeNoteId("")
        assertEquals(NoteId(""), decoded)
    }
}
