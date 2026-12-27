package com.eskerra.go.core.workspace

import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.todayhub.TodayHubRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorkspaceOrderTest {
    private val daily = TodayHubRef(NoteId("Daily/.flow"), "Daily")
    private val work = TodayHubRef(NoteId("Work/.flow"), "Work")
    private val ideas = BoardRef("Topics/Ideas")

    private fun labels(entries: List<WorkspaceEntry>) = entries.map { it.label }

    @Test
    fun noteflowsComeBeforeBoards() {
        val entries = WorkspaceOrder.entries(listOf(daily, work), listOf(ideas), null)

        assertEquals(listOf("Daily", "Work", "Ideas"), labels(entries))
    }

    @Test
    fun neighboursStopAtBothEnds() {
        val entries = WorkspaceOrder.entries(listOf(daily, work), listOf(ideas), null)
        val first = WorkspaceRef.Noteflow(daily.noteId)
        val last = WorkspaceRef.Board(ideas)

        assertNull(WorkspaceOrder.neighbour(entries, first, -1))
        assertEquals("Work", WorkspaceOrder.neighbour(entries, first, 1)?.label)
        assertEquals("Work", WorkspaceOrder.neighbour(entries, last, -1)?.label)
        assertNull(WorkspaceOrder.neighbour(entries, last, 1))
        assertNull(WorkspaceOrder.neighbour(entries, WorkspaceRef.Noteflow(null), 1))
    }

    @Test
    fun anActiveBoardNotDiscoveredYetIsListed() {
        val active = WorkspaceEntry(WorkspaceRef.Board(ideas), "Ideas")

        val entries = WorkspaceOrder.entries(listOf(daily), emptyList(), active)

        assertEquals(listOf("Daily", "Ideas"), labels(entries))
    }

    @Test
    fun aVaultWithoutNoteflowsKeepsAWayHomeFromItsBoards() {
        val home = WorkspaceEntry(WorkspaceRef.Noteflow(null), "Vault")

        val entries = WorkspaceOrder.entries(emptyList(), listOf(ideas), home)

        assertEquals(listOf("Vault", "Ideas"), labels(entries))
    }
}
