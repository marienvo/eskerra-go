package com.eskerra.go.core.inbox

import org.junit.Assert.assertEquals
import org.junit.Test

class TokenStrikeTest {

    private fun strike(
        listed: String,
        current: String = listed,
        pick: Int = 0,
        unchanged: Boolean = false
    ) = TokenStrike.apply(current, listOf(NoteTokens.scan(listed)[pick]), unchanged)

    @Test
    fun strikesActionsAndReminders() {
        assertEquals(
            "a @~~[w]2026-09-07_1300~~ b\r\n",
            strike("a @[w]2026-09-07_1300 b\r\n").markdown
        )
        assertEquals("@~~2026-09-07_1300-1400~~", strike("@2026-09-07_1300-1400").markdown)
    }

    @Test
    fun followsItsLineWhenLinesAreAdded() {
        val listed = "a @[w]2026-09-07_1300\nb @[w]2026-09-07_1300"

        val result = strike(listed, current = "new @[w]2026-09-07_1300\n$listed", pick = 1)

        assertEquals(
            "new @[w]2026-09-07_1300\na @[w]2026-09-07_1300\nb @~~[w]2026-09-07_1300~~",
            result.markdown
        )
    }

    @Test
    fun writesNothingWhenIdenticalLinesCannotBeToldApart() {
        val listed = "x @[w]2026-09-07_1300\nx @[w]2026-09-07_1300"

        val result = strike(listed, pick = 1)

        assertEquals(listed, result.markdown)
        assertEquals(1, result.unresolved.size)
    }

    @Test
    fun usesTheOrdinalForIdenticalRemindersOnlyInAnUnchangedFile() {
        val listed = "x @2026-09-07\nx @2026-09-07"

        assertEquals(1, strike(listed, pick = 1).unresolved.size)
        assertEquals(
            "x @2026-09-07\nx @~~2026-09-07~~",
            strike(listed, pick = 1, unchanged = true).markdown
        )
    }

    @Test
    fun treatsAnAlreadyStruckReminderAsDone() {
        val result = strike("@2026-09-07", current = "@~~2026-09-07~~")

        assertEquals("@~~2026-09-07~~", result.markdown)
        assertEquals(0, result.unresolved.size)
    }
}
