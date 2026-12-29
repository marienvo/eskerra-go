package com.eskerra.go.app

import com.eskerra.go.core.model.NoteId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class NotificationOpenRequestTest {
    private val note = NoteId("Flow/Work/2026-11-24.md")
    private val other = NoteId("Flow/Work/2026-11-25.md")
    private val empty = NotificationOpenRequest(emptyList())

    @Test
    fun notificationWaitsForTheFirstScreen() {
        val request = empty.receive(listOf(note.value))

        assertNull(request.destination(launchSettled = false))
        assertEquals(AppRoute.notificationNote(note), request.destination(launchSettled = true))
    }

    @Test
    fun groupedNotificationOpensTheList() {
        val request = empty.receive(listOf(note.value, other.value))

        assertEquals(AppRoute.NOTIFICATION_LIST, request.destination(launchSettled = true))
    }

    @Test
    fun handledRequestDoesNotOpenAgain() {
        val state = NotificationOpenState(empty.receive(listOf(note.value)))

        state.markHandled(state.request.requestId)

        assertNull(state.request.destination(launchSettled = true))
    }

    @Test
    fun sameNoteGetsANewRequestForEveryNotificationTap() {
        val first = empty.receive(listOf(note.value)).copy(handled = true)
        val second = first.receive(first.noteIds)

        assertNotEquals(first.requestId, second.requestId)
        assertEquals(AppRoute.notificationNote(note), second.destination(launchSettled = true))
    }

    @Test
    fun intentWithoutNotesKeepsThePendingTap() {
        val pending = empty.receive(listOf(note.value))

        assertSame(pending, pending.receive(emptyList()))
    }

    @Test
    fun recreationUsesSavedStateInsteadOfTheLaunchIntent() {
        val saved = empty.receive(listOf(note.value)).copy(handled = true)

        val restored = NotificationOpenRequest.initial(
            recreated = true,
            saved = saved,
            intentNoteIds = listOf(other.value),
            fromHistory = false
        )

        assertEquals(saved, restored)
    }

    @Test
    fun relaunchFromRecentsDoesNotReplayTheLaunchIntent() {
        val request = NotificationOpenRequest.initial(
            recreated = false,
            saved = null,
            intentNoteIds = listOf(note.value),
            fromHistory = true
        )

        assertNull(request.destination(launchSettled = true))
    }

    @Test
    fun anchorsStayWithTheirNotes() {
        val request = empty.receive(listOf(note.value, other.value), listOf("", "hash"))

        assertNull(request.anchorFor(note.value))
        assertEquals("hash", request.anchorFor(other.value))
        assertNull(empty.receive(listOf(note.value)).anchorFor(note.value))
    }

    @Test
    fun aNotificationOfAnotherRepositoryIsNotAboutThisOne() {
        val request = empty.receive(listOf(note.value), repository = "workspace")

        assertEquals(true, request.isAbout("workspace"))
        assertEquals(false, request.isAbout("workspaces/b"))
        assertEquals(true, empty.receive(listOf(note.value)).isAbout("workspaces/b"))
    }
}
