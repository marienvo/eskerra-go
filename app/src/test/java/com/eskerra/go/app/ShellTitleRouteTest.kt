package com.eskerra.go.app

import com.eskerra.go.core.model.NoteId
import org.junit.Assert.assertEquals
import org.junit.Test

class ShellTitleRouteTest {
    @Test
    fun theTitleStaysOnMoreAndItsPages() {
        val titled = listOf(
            AppRoute.HOME,
            AppRoute.INBOX,
            AppRoute.EDITOR_PATTERN,
            AppRoute.NOTE_PATTERN,
            AppRoute.note(NoteId("Inbox/a.md")),
            AppRoute.MORE,
            AppRoute.SYNC,
            AppRoute.SYNC_SETTINGS,
            AppRoute.REMINDER_SETTINGS
        )
        val untitled = listOf(null, AppRoute.SEARCH)

        assertEquals(titled, (titled + untitled).filter(::hasWorkspaceTitle))
    }

    @Test
    fun leavingWaitsForTheScreenThatHoldsIt() {
        val guard = LeaveGuard()
        val left = mutableListOf<String>()
        var held: (() -> Unit)? = null

        guard.leave { left += "free" }
        guard.hold("editor") { held = it }
        guard.leave { left += "held" }
        assertEquals(listOf("free"), left)

        held?.invoke()
        guard.release("editor")
        guard.leave { left += "released" }
        assertEquals(listOf("free", "held", "released"), left)
    }

    @Test
    fun aScreenThatLeavesLateDoesNotReleaseTheNextOne() {
        val guard = LeaveGuard()
        var left = false
        guard.hold("first") {}
        guard.hold("second") {}
        guard.release("first")

        guard.leave { left = true }

        assertEquals(false, left)
    }
}
