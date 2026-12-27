package com.eskerra.go.app

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.todayhub.WeekLineAnchor
import com.eskerra.go.core.todayhub.WeekRowTarget
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NoteOpenerTest {
    private val week = NoteId("Flow/Work/2026-11-23.md")
    private val note = NoteId("Flow/Work/Plan.md")
    private val target = WeekRowTarget(NoteId("Flow/Work/.flow"), "2026-11-23")
    private val events = mutableListOf<String>()
    private var opened: Pair<WeekRowTarget, WeekLineAnchor?>? = null

    private val opener = NoteOpener(
        gate = NoteOpenGate(),
        weekTargetOf = { id -> target.takeIf { id == week } },
        openWeek = { week, anchor -> opened = week to anchor },
        warm = {},
        owningHubOf = { id -> target.hubId.takeIf { id == note } },
        selectHub = { events += "hub:${it.value}" },
        navigate = { events += it },
        showHome = { events += "home" },
        activateNoteflow = { events += "noteflow" }
    )

    @Test
    fun weekRowOpensOnHomeAndNeverAsANote() = runTest {
        opener.open(this, week, WeekLineAnchor.Text("line"))
        advanceUntilIdle()

        assertEquals(listOf("noteflow", "home"), events)
        assertEquals(target to WeekLineAnchor.Text("line"), opened)
    }

    @Test
    fun ordinaryNoteOpensInTheReader() = runTest {
        opener.open(this, note)
        advanceUntilIdle()

        assertEquals(listOf(AppRoute.note(note)), events)
        assertNull(opened)
    }

    @Test
    fun newerTapWins() = runTest {
        opener.open(this, week)
        opener.open(this, note)
        advanceUntilIdle()

        assertEquals(listOf(AppRoute.note(note)), events)
    }

    @Test
    fun reminderOnAWeekCarriesItsLine() = runTest {
        val request = NotificationOpenRequest(listOf(week.value), anchors = listOf("hash"))

        opener.openNotification(request, AppRoute.notificationNote(week))

        assertEquals(listOf("noteflow", "home"), events)
        assertEquals(target to WeekLineAnchor.Token("hash"), opened)
    }

    @Test
    fun notificationForANoteSelectsItsHubAndKeepsItsRoute() = runTest {
        val request = NotificationOpenRequest(listOf(note.value))

        opener.openNotification(request, AppRoute.notificationNote(note))

        assertEquals(
            listOf("noteflow", "hub:Flow/Work/.flow", AppRoute.notificationNote(note)),
            events
        )
    }

    @Test
    fun notificationForANoteWithoutAHubLeavesTheActiveOne() = runTest {
        val loose = NoteId("Loose.md")
        val request = NotificationOpenRequest(listOf(loose.value))

        opener.openNotification(request, AppRoute.notificationNote(loose))

        assertEquals(listOf(AppRoute.notificationNote(loose)), events)
    }

    @Test
    fun noteListedInAGroupedNotificationSelectsItsHub() = runTest {
        opener.openListed(this, note.value, null)
        advanceUntilIdle()

        assertEquals(
            listOf("noteflow", "hub:Flow/Work/.flow", AppRoute.notificationNote(note)),
            events
        )
    }

    @Test
    fun backLeadsToTheScreenTheWeekWasOpenedFrom() {
        assertEquals(AppRoute.SEARCH, returnRouteFor(AppRoute.SEARCH, null))
        assertEquals(
            AppRoute.note(note),
            returnRouteFor(AppRoute.NOTE_PATTERN, "Flow/Work/Plan.md")
        )
        assertNull(returnRouteFor(AppRoute.SYNC, null))
    }
}
