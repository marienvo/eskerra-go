package com.eskerra.go.core.inbox

import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** Title of a dated-note row. Mirrors `datedNoteTitle` in Studio's `NoteflowInboxRow.tsx`. */
object DatedInboxTitle {

    private val units = listOf(365L to "year", 30L to "month", 7L to "week", 1L to "day")
    private val absoluteLabel = Regex("""\d{4}-\d{2}-\d{2}|\u2014""")

    /** A relative [dateLabel] already says how old the row is; otherwise the filename date does. */
    fun of(folder: String, stem: String, dateLabel: String, today: LocalDate): String {
        if (!absoluteLabel.matches(dateLabel)) return folder
        val date = try {
            LocalDate.parse(stem)
        } catch (_: DateTimeParseException) {
            return folder
        }
        return "$folder (${age(ChronoUnit.DAYS.between(today, date))})"
    }

    private fun age(days: Long): String {
        val (size, unit) = units.firstOrNull { abs(days) >= it.first } ?: units.last()
        val value = days / size
        return when {
            value == 0L -> "today"
            value == 1L && unit == "day" -> "tomorrow"
            value == -1L && unit == "day" -> "yesterday"
            value == 1L -> "next $unit"
            value == -1L -> "last $unit"
            value > 0L -> "in $value ${unit}s"
            else -> "${-value} ${unit}s ago"
        }
    }
}
