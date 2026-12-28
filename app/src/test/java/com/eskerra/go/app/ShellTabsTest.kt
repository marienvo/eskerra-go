package com.eskerra.go.app

import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.feature.workspace.ActiveWorkspace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellTabsTest {
    private val board = ActiveWorkspace.Board(BoardRef("Ideas"))
    private val noteflow = ActiveWorkspace.Noteflow

    @Test
    fun homeAndMoreKeepTheirPlaces_andABoardHasRecentForInbox() {
        assertEquals(
            listOf(ShellTab.Home, ShellTab.Inbox, ShellTab.More),
            bottom(AppRoute.HOME, noteflow).tabs
        )
        assertEquals(
            listOf(ShellTab.Home, ShellTab.Recent, ShellTab.More),
            bottom(AppRoute.HOME, board).tabs
        )
    }

    @Test
    fun whileTheWorkspaceIsUnknown_theBarIsEmptyAndThereIsNoPill() {
        val bottom = bottom(AppRoute.HOME, ActiveWorkspace.Restoring)

        assertTrue(bottom.hasBar)
        assertEquals(emptyList<ShellTab>(), bottom.tabs)
        assertNull(bottom.selected)
        assertEquals(ShellPillKind.None, bottom.pill)
    }

    @Test
    fun aNoteBelongsToTheTabItWasOpenedFrom() {
        val note = AppRoute.NOTE_PATTERN
        assertEquals(ShellTab.Home, bottom(note, noteflow).selected)
        assertEquals(ShellTab.Inbox, bottom(note, noteflow, AppRoute.INBOX).selected)
        assertEquals(ShellTab.Home, bottom(note, board).selected)
        assertEquals(ShellTab.Recent, bottom(note, board, AppRoute.RECENT).selected)
        assertEquals(ShellTab.Recent, bottom(AppRoute.RECENT, board).selected)
        assertEquals(ShellTab.More, bottom(note, board, AppRoute.SEARCH).selected)
    }

    @Test
    fun searchAndTheSettingsBelongToMore() {
        listOf(
            AppRoute.MORE,
            AppRoute.SEARCH,
            AppRoute.SYNC,
            AppRoute.SYNC_SETTINGS,
            AppRoute.REMINDER_SETTINGS
        ).forEach {
            assertEquals(it, ShellTab.More, bottom(it, noteflow).selected)
            assertEquals(it, ShellTab.More, bottom(it, board).selected)
        }
    }

    @Test
    fun onlyTheEditorHasNoBar() {
        assertFalse(bottom(AppRoute.EDITOR_PATTERN, noteflow).hasBar)
        listOf(AppRoute.HOME, AppRoute.INBOX, AppRoute.SEARCH, AppRoute.NOTE_PATTERN, AppRoute.SYNC)
            .forEach { assertTrue(it, bottom(it, noteflow).hasBar) }
    }

    @Test
    fun aNoteStartsInEveryWorkspace_andSearchStartsOnMore() {
        listOf(AppRoute.HOME, AppRoute.NOTE_PATTERN).forEach {
            assertEquals(ShellPillKind.Field, bottom(it, noteflow).pill)
            assertEquals(ShellPillKind.Field, bottom(it, board).pill)
        }
        assertEquals(ShellPillKind.Field, bottom(AppRoute.INBOX, noteflow).pill)
        assertEquals(ShellPillKind.Field, bottom(AppRoute.RECENT, board).pill)
        listOf(noteflow, board).forEach {
            assertEquals(ShellPillKind.SearchEntry, bottom(AppRoute.MORE, it).pill)
            assertEquals(ShellPillKind.Field, bottom(AppRoute.SEARCH, it).pill)
            assertEquals(ShellPillKind.None, bottom(AppRoute.SYNC, it).pill)
        }
    }

    @Test
    fun badgeShowsOnlyWhatThereIs() {
        assertNull(inboxBadgeText(null))
        assertNull(inboxBadgeText(0))
        assertEquals("1", inboxBadgeText(1))
        assertEquals("99", inboxBadgeText(99))
        assertEquals("99+", inboxBadgeText(100))
    }

    private fun bottom(route: String, active: ActiveWorkspace, vararg below: String) =
        shellBottomOf(route, active) { it == route || it in below }
}
