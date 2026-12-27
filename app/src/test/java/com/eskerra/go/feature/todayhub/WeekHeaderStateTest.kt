package com.eskerra.go.feature.todayhub

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.todayhub.TodayHubData
import com.eskerra.go.core.todayhub.TodayHubFrontmatter
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeekHeaderStateTest {

    private val wednesday = LocalDate(2026, 4, 8)

    private fun content(stem: String, today: LocalDate = wednesday) = LoadedHub(
        data = TodayHubData(
            hubs = emptyList(),
            activeHubId = NoteId("Daily/Today.md"),
            settings = TodayHubFrontmatter.Settings(columns = listOf("Tasks")),
            availableWeekStems = listOf(stem),
            registry = NoteRegistry.fromNotes(emptyList())
        ),
        navigableStems = listOf(stem),
        selectedStem = stem
    ).toContent(today, rowLoading = false, prepared = null)!!

    @Test
    fun currentWeekSaysSo() {
        val state = content("2026-04-06")

        assertEquals("This week", state.weekTitle)
        assertTrue(state.isCurrentWeek)
        assertEquals(listOf(null, "Tasks"), state.columnHeaders)
    }

    @Test
    fun anotherWeekIsNotCurrent() {
        val state = content("2026-03-30")

        assertEquals("Last week", state.weekTitle)
        assertFalse(state.isCurrentWeek)
    }

    @Test
    fun weekStopsBeingCurrentWhenTheNextOneStarts() {
        val state = content("2026-04-06", today = LocalDate(2026, 4, 13))

        assertEquals("Last week", state.weekTitle)
        assertFalse(state.isCurrentWeek)
    }
}
