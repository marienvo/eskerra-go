package com.eskerra.go.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.eskerra.go.core.board.BoardNoteColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardNoteColorsTest {

    @Test
    fun everyCardIsDarkWithReadableLightText() {
        (BoardNoteColor.entries + null).forEach { color ->
            val card = BoardNoteColors.card(color)
            assertTrue("$color", card.background.luminance() < 0.1f)
            assertTrue("$color", contrast(card.title, card.background) >= 7f)
            assertTrue("$color", contrast(card.secondary, card.background) >= 4.5f)
        }
    }

    @Test
    fun everyColorIsItsOwn() {
        val fills = (BoardNoteColor.entries + null).map { BoardNoteColors.card(it).background }

        assertEquals(fills.size, fills.toSet().size)
    }

    private fun contrast(light: Color, dark: Color) =
        (light.luminance() + 0.05f) / (dark.luminance() + 0.05f)
}
