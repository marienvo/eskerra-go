package com.eskerra.go.core.todayhub

import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class TodayHubLabelsTest {

    private val current = LocalDate(2026, 12, 21)

    @Test
    fun weekTitleCountsFromTheCurrentWeek() {
        val titles = listOf(-2, -1, 0, 1, 2).map { weeks ->
            val start = TodayHubWeeks.addLocalCalendarDays(current, weeks * 7)
            TodayHubLabels.weekTitle(start, current)
        }

        assertEquals(
            listOf("2 weeks ago", "Last week", "This week", "Next week", "In 2 weeks"),
            titles
        )
    }

    @Test
    fun rangeNamesTheMonthOnce() {
        assertEquals("Dec 21 – 27", TodayHubLabels.weekRangeShort(current, current))
    }

    @Test
    fun rangeNamesBothMonths() {
        val start = LocalDate(2026, 11, 30)

        assertEquals("Nov 30 – Dec 6", TodayHubLabels.weekRangeShort(start, current))
    }

    @Test
    fun rangeNamesAnEndYearOtherThanThisOne() {
        val start = LocalDate(2026, 12, 28)

        assertEquals("Dec 28 – Jan 3, 2027", TodayHubLabels.weekRangeShort(start, current))
        assertEquals("Dec 28 – Jan 3", TodayHubLabels.weekRangeShort(start, LocalDate(2027, 1, 1)))
    }

    @Test
    fun weekThatStartsOnAnotherDayIsStillCountedInWeeks() {
        val sunday = LocalDate(2026, 12, 20)

        assertEquals(
            "Last week",
            TodayHubLabels.weekTitle(LocalDate(2026, 12, 13), sunday)
        )
    }
}
