package com.eskerra.go.core.inbox

import com.eskerra.go.core.model.NoteToken

/**
 * Strikes tokens as `@~~…~~` and changes nothing else. A token is found again in the current text
 * the way Studio does it (`persistActionTokenDone.ts`, the reminder daemon's `resolve.rs`); when
 * that is not certain it is left alone.
 */
object TokenStrike {

    data class Result(val markdown: String, val unresolved: List<NoteToken>)

    /** [unchanged] says the file is still the revision the tokens were read from. */
    fun apply(markdown: String, tokens: List<NoteToken>, unchanged: Boolean): Result {
        val live = NoteTokens.scan(markdown)
        val spans = mutableMapOf<Int, NoteToken>()
        val unresolved = mutableListOf<NoteToken>()
        for (token in tokens) {
            val found = when (token.kind) {
                NoteToken.Kind.ACTION -> findAction(token, live)
                NoteToken.Kind.REMINDER -> findReminder(token, live, unchanged)
            }
            when (found) {
                is Found.At -> spans[found.token.position] = found.token
                // Studio counts a reminder that is no longer live as done, an action as unknown.
                Found.Gone -> if (token.kind == NoteToken.Kind.ACTION) unresolved += token
                Found.Unsure -> unresolved += token
            }
        }
        val struck = StringBuilder(markdown)
        for ((position, token) in spans.entries.sortedByDescending { it.key }) {
            struck.replace(position, position + token.text.length, "@~~${token.text.drop(1)}~~")
        }
        return Result(struck.toString(), unresolved)
    }

    private sealed interface Found {
        data class At(val token: NoteToken) : Found
        data object Gone : Found
        data object Unsure : Found
    }

    private fun findAction(token: NoteToken, live: List<NoteToken>): Found {
        val candidates = live.filter { it.kind == token.kind && it.text == token.text }
        if (candidates.isEmpty()) return Found.Gone
        val anchored = candidates.filter { it.anchor == token.anchor }
        val match = if (anchored.isEmpty()) {
            candidates.singleOrNull { it.ordinal == token.ordinal }
        } else {
            anchored.singleOrNull()
        }
        return match?.let(Found::At) ?: Found.Unsure
    }

    private fun findReminder(token: NoteToken, live: List<NoteToken>, unchanged: Boolean): Found {
        val reminders = live.filter { it.kind == token.kind }
        val exact = reminders.filter { it.text == token.text }
        val match = exact.singleOrNull { it.anchor == token.anchor }
            ?: exact.takeIf { unchanged }?.singleOrNull { it.ordinal == token.ordinal }
        if (match != null) return Found.At(match)
        // Only the end time may have been edited.
        val sameStart = reminders.filter { it.stamp == token.stamp }
        if (sameStart.isEmpty()) return Found.Gone
        return sameStart.singleOrNull { it.anchor == token.anchor }?.let(Found::At)
            ?: Found.Unsure
    }
}
