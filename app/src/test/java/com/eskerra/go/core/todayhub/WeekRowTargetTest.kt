package com.eskerra.go.core.todayhub

import com.eskerra.go.core.model.NoteId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WeekRowTargetTest {
    private val work = NoteId("Flow/Work/.flow")
    private val root = NoteId(".flow")

    private fun target(path: String) =
        TodayHubDiscovery.weekRowTarget(listOf(work, root), NoteId(path))

    @Test
    fun rowFileBesideAMarkerIsThatWeek() {
        assertEquals(WeekRowTarget(work, "2026-11-23"), target("Flow/Work/2026-11-23.md"))
        assertEquals(WeekRowTarget(root, "2026-11-23"), target("2026-11-23.md"))
    }

    @Test
    fun datedNoteInASubfolderStaysANote() {
        assertNull(target("Flow/Work/Daily/2026-11-23.md"))
    }

    @Test
    fun otherNamesAndFoldersAreNotes() {
        assertNull(target("Flow/Other/2026-11-23.md"))
        assertNull(target("Flow/Work/2026-13-23.md"))
        assertNull(target("Flow/Work/Plan.md"))
    }
}
