package com.eskerra.go.core.inbox

import com.eskerra.go.core.model.NoteToken
import com.eskerra.go.core.notifications.ReminderCandidates
import java.text.Normalizer
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import java.util.Locale

/**
 * The tokens that put a note line in the inbox. Actions mirror Studio's `vault_action_index.rs`,
 * which skips fenced code; reminders mirror its reminder daemon, which does not.
 */
object NoteTokens {

    private val action = Regex(
        """(?:^|[\s\p{Z}])(@\[([\p{L}\p{Nd}](?:[\p{L}\p{Nd}-]*[\p{L}\p{Nd}])?)]""" +
            """(\d{4}-\d{2}-\d{2}_\d{4}))"""
    )
    private val dateToken = Regex("""(?:^|\s)(@\d{4}-\d{2}-\d{2}(?:_\d{4})?)""")
    private val listMarker = Regex("""^(?:>\s*|#+\s+|(?:[-*+]|\d+[.)])\s+|\[[ xX]]\s+)+""")
    private val whitespace = Regex("""[\s\p{Z}]+""")
    private val nonSlug = Regex("""[^\p{L}\p{Nd}]+""")
    private val stampFormat = DateTimeFormatter.ofPattern("uuuu-MM-dd_HHmm")
        .withResolverStyle(ResolverStyle.STRICT)

    fun scan(markdown: String): List<NoteToken> =
        if ('@' in markdown) actions(markdown) + reminders(markdown) else emptyList()

    /** Studio's `deriveWorkspaceSlug`; null for a folder name without letters or digits. */
    fun workspaceSlug(folderName: String): String? =
        Normalizer.normalize(folderName, Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT)
            .replace(nonSlug, "-")
            .trim('-')
            .ifEmpty { null }

    /** When [token] is due; null for an action with an impossible date or time. */
    fun dueMillis(token: NoteToken, zone: ZoneId): Long? {
        val stamp = if ('_' in token.stamp) token.stamp else "${token.stamp}_0900"
        return try {
            LocalDateTime.parse(stamp, stampFormat).atZone(zone).toInstant().toEpochMilli()
        } catch (_: DateTimeParseException) {
            null
        }
    }

    private fun actions(markdown: String): List<NoteToken> {
        val tokens = mutableListOf<NoteToken>()
        val ordinals = mutableMapOf<Pair<String, String>, Int>()
        var fenced = false
        var lineStart = 0
        for (raw in markdown.split('\n')) {
            val line = raw.trimEnd('\r')
            val trimmed = line.trimStart(' ')
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                fenced = !fenced
            } else if (!fenced) {
                for (match in action.findAll(line)) {
                    val (text, slug, stamp) = match.destructured
                    val range = match.groups[1]!!.range
                    if ("--" in slug || !endsToken(line, range.last + 1)) continue
                    val ordinal = ordinals.getOrDefault(slug to stamp, 0)
                    ordinals[slug to stamp] = ordinal + 1
                    val masked = line.substring(0, range.first) + "\u0000TOKEN\u0000" +
                        line.substring(range.last + 1)
                    tokens += NoteToken(
                        kind = NoteToken.Kind.ACTION,
                        slug = slug,
                        stamp = stamp,
                        text = text,
                        anchor = ReminderCandidates.sha256(masked),
                        ordinal = ordinal,
                        position = lineStart + range.first,
                        display = actionDisplay(line)
                    )
                }
            }
            lineStart += raw.length + 1
        }
        return tokens
    }

    private fun endsToken(line: String, end: Int): Boolean {
        val rest = line.substring(end)
        if (rest.startsWith("~~")) return false
        val next = rest.firstOrNull() ?: return true
        return !next.isLetterOrDigit() && next != '-'
    }

    private fun actionDisplay(line: String): String = line
        .replace(action, " ")
        .replace(dateToken, " ")
        .trimStart()
        .replace(listMarker, "")
        .replace(whitespace, " ")
        .trim()

    private fun reminders(markdown: String): List<NoteToken> {
        val candidates = ReminderCandidates.candidates(markdown)
        val byLine = candidates.groupBy { it.line }
        val ordinals = mutableMapOf<String, Int>()
        return candidates.map { candidate ->
            val ordinal = ordinals.getOrDefault(candidate.start, 0)
            ordinals[candidate.start] = ordinal + 1
            NoteToken(
                kind = NoteToken.Kind.REMINDER,
                slug = "",
                stamp = candidate.start.removePrefix("@"),
                text = candidate.text,
                anchor = candidate.anchor,
                ordinal = ordinal,
                position = candidate.tokenRange.first,
                display = ReminderCandidates.display(
                    markdown,
                    candidate.line,
                    byLine.getValue(candidate.line)
                )
            )
        }
    }
}
