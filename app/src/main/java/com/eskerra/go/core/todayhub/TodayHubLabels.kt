package com.eskerra.go.core.todayhub

import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toJavaLocalDate

/** Today hub week labels (spec §11.4–§11.5). */
object TodayHubLabels {

    private val MONTH_DAY = DateTimeFormatter.ofPattern("MMM d", Locale.US)

    /** Where the week of [weekStart] sits, counted from the week of [currentWeekStart]. */
    fun weekTitle(weekStart: LocalDate, currentWeekStart: LocalDate): String {
        val weeks = currentWeekStart.daysUntil(weekStart) / 7
        return when {
            weeks == 0 -> "This week"
            weeks == -1 -> "Last week"
            weeks == 1 -> "Next week"
            weeks < 0 -> "${-weeks} weeks ago"
            else -> "In $weeks weeks"
        }
    }

    /**
     * Short week range (e.g. `Apr 6 – 12`, `Dec 28 – Jan 3`). The year is named only when the
     * week ends in another year than [today].
     */
    fun weekRangeShort(weekStart: LocalDate, today: LocalDate): String {
        val end = TodayHubWeeks.weekEndInclusive(weekStart)
        val startPart = weekStart.toJavaLocalDate().format(MONTH_DAY)
        val endPart = if (end.month == weekStart.month) {
            end.dayOfMonth.toString()
        } else {
            end.toJavaLocalDate().format(MONTH_DAY)
        }
        val year = if (end.year == today.year) "" else ", ${end.year}"
        return "$startPart – $endPart$year"
    }
}
