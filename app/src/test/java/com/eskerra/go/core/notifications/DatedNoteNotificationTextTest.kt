package com.eskerra.go.core.notifications

import org.junit.Assert.assertEquals
import org.junit.Test

class DatedNoteNotificationTextTest {
    private val noteId = "Flow/Work/2026-11-22.md"

    @Test
    fun usesYamlStringForFirstAndRepeatedNotifications() {
        val markdown = "---\nnotification: \"Stand up: choose a focus\"\n---\n# Work"
        assertEquals(
            "Stand up: choose a focus",
            DatedNoteNotificationText.resolve(noteId, markdown)
        )
    }

    @Test
    fun fallsBackForMissingBlankNonStringAndInvalidValues() {
        val cases = listOf(
            "# Work",
            "---\ntitle: Work\n---\n# Work",
            "---\nnotification: \"  \"\n---\n# Work",
            "---\nnotification: 42\n---\n# Work",
            "---\nnotification: [broken\n---\n# Work"
        )
        cases.forEach { markdown ->
            assertEquals("Work", DatedNoteNotificationText.resolve(noteId, markdown))
        }
    }

    @Test
    fun fallsBackToTheDateWhenTheBodyHasNoPreview() {
        val markdown = "---\nnotification: false\n---\n\n---\n~~~\nExcluded\n~~~\n"
        assertEquals("2026-11-22", DatedNoteNotificationText.resolve(noteId, markdown))
    }

    @Test
    fun keepsUpToFourContentLinesAndBoundsLongText() {
        val markdown = "---\ntitle: Hidden\n---\n# One\n\n- Two\n> Three\nFour\nFive"
        assertEquals("One\nTwo\nThree\nFour", DatedNoteNotificationText.resolve(noteId, markdown))
        val longLine = "📓".repeat(501)
        assertEquals(
            "📓".repeat(499) + "…",
            DatedNoteNotificationText.resolve(noteId, longLine)
        )
    }
}
