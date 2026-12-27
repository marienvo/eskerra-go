package com.eskerra.go.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PillKeyboardTest {
    private val keyboard = PillKeyboard()

    @Test
    fun aKeyboardOpenedElsewhereIsNotOurs() {
        assertFalse(keyboard.isOurs)
        keyboard.focused = false
        assertFalse(keyboard.isOurs)
    }

    @Test
    fun ourKeyboardStaysOursUntilItIsDown() {
        keyboard.focused = true
        assertTrue(keyboard.isOurs)

        keyboard.focused = false
        assertTrue(keyboard.isOurs)

        keyboard.onClosed()
        assertFalse(keyboard.isOurs)
    }

    @Test
    fun aHiddenKeyboardStaysOursWhileTheFieldHasFocus() {
        keyboard.focused = true

        keyboard.onClosed()

        assertTrue(keyboard.isOurs)
    }
}
