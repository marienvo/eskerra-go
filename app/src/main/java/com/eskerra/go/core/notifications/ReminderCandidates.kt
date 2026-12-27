package com.eskerra.go.core.notifications

import com.eskerra.go.core.markdown.DateToken
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Read-only port of the desktop daemon's live reminder token grammar. */
object ReminderCandidates {
    private val token = Regex(
        """(?:^|[\s\uFEFF\p{Z}])(@[0-9]{4}-[0-9]{2}-[0-9]{2}""" +
            """(?:_[0-9]{4}(?:-[0-9]{4})?)?)"""
    )

    internal data class Candidate(
        val text: String,
        val start: String,
        val anchor: String,
        val date: LocalDate,
        val time: LocalTime,
        val line: IntRange,
        val tokenRange: IntRange
    )

    /** Every live token in document order, with a valid date and time. */
    internal fun candidates(markdown: String): List<Candidate> =
        token.findAll(markdown).mapNotNull { match ->
            val group = match.groups[1] ?: return@mapNotNull null
            val text = group.value
            val start = text.substringBeforeLast('-', text).takeIf { text.length == 21 } ?: text
            val parsed = DateToken.parseDateToken(start) ?: return@mapNotNull null
            if (text.length == 21) {
                val end = text.takeLast(4)
                if (end.substring(0, 2).toInt() > 23 || end.substring(2, 4).toInt() > 59) {
                    return@mapNotNull null
                }
            }
            val lineStart = markdown.lastIndexOf('\n', group.range.first - 1) + 1
            val nextLine = markdown.indexOf('\n', group.range.last + 1)
            val lineEnd = if (nextLine < 0) markdown.length else nextLine
            val masked = markdown.substring(lineStart, group.range.first) + "\u0000TOKEN\u0000" +
                markdown.substring(group.range.last + 1, lineEnd).removeSuffix("\r")
            Candidate(
                text = text,
                start = start,
                anchor = sha256(masked),
                date = LocalDate.of(parsed.year, parsed.month, parsed.day),
                time = LocalTime.of(parsed.hour ?: 9, parsed.minute ?: 0),
                line = lineStart until lineEnd,
                tokenRange = group.range
            )
        }.toList()

    /** [line] of [markdown] without the tokens [onLine] and its leading markers. */
    internal fun display(markdown: String, line: IntRange, onLine: List<Candidate>): String {
        val display = StringBuilder(markdown.substring(line.first, line.last + 1))
        for (candidate in onLine.asReversed()) {
            val range = candidate.tokenRange
            display.delete(range.first - line.first, range.last + 1 - line.first)
        }
        return stripNotificationLineMarkers(display.toString()).replace(whitespace, " ").trim()
    }

    fun scan(noteId: String, markdown: String, zone: ZoneId): List<NotificationEvent> {
        val candidates = candidates(markdown)
        val counts = candidates.groupingBy { it.start }.eachCount()
        val anchors = candidates.groupingBy { it.start to it.anchor }.eachCount()
        val noteHash = sha256(markdown)
        val messages = candidates.groupBy { it.line }.mapValues { (line, onLine) ->
            display(markdown, line, onLine)
        }
        val ordinals = mutableMapOf<Pair<String, String>, Int>()
        return candidates.map { candidate ->
            val group = candidate.start to candidate.anchor
            val ordinal = ordinals[group] ?: 0
            ordinals[group] = ordinal + 1
            val groupId = sha256("$noteId\u0000${candidate.start}")
            val duplicateCount = counts.getValue(candidate.start)
            val suffix = if (anchors.getValue(group) > 1) noteHash else "stable"
            val key = "reminder:$groupId:${candidate.anchor}:$duplicateCount:$ordinal:$suffix"
            NotificationEvent(
                key,
                noteId,
                NotificationEventType.REMINDER,
                candidate.date.atTime(candidate.time).atZone(zone).toInstant().toEpochMilli(),
                messages.getValue(candidate.line)
            )
        }
    }

    /** The line anchor inside the key of a [NotificationEventType.REMINDER] event. */
    fun anchorOf(event: NotificationEvent): String? = event
        .takeIf { it.type == NotificationEventType.REMINDER }
        ?.key?.split(':')?.getOrNull(2)

    internal fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    private val whitespace = Regex("""[\s\p{Z}]+""")
}
