package com.eskerra.go.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellTopScrimTest {
    @Test
    fun topScrimTranslationPx_atZero_translatesFullyAboveTop() {
        assertEquals(-100f, topScrimTranslationPx(revealedPx = 0f, fullPx = 100f))
    }

    @Test
    fun topScrimTranslationPx_halfway_translatesHalfway() {
        assertEquals(-50f, topScrimTranslationPx(revealedPx = 50f, fullPx = 100f))
    }

    @Test
    fun topScrimTranslationPx_atOrBeyondFull_isOnScreen() {
        assertEquals(0f, topScrimTranslationPx(revealedPx = 100f, fullPx = 100f))
        assertEquals(0f, topScrimTranslationPx(revealedPx = 250f, fullPx = 100f))
    }

    @Test
    fun topScrimTranslationPx_negativeRevealedPx_clampsToZero() {
        assertEquals(-100f, topScrimTranslationPx(revealedPx = -20f, fullPx = 100f))
    }

    @Test
    fun scrolledFromTopPx_whileFirstItemIsLaidOut_isItsDistanceFromRest() {
        assertEquals(0f, scrolledFromTopPx(firstItemOffsetPx = 0, isEmpty = false))
        assertEquals(1f, scrolledFromTopPx(firstItemOffsetPx = -1, isEmpty = false))
        assertEquals(70f, scrolledFromTopPx(firstItemOffsetPx = -70, isEmpty = false))
    }

    @Test
    fun scrolledFromTopPx_firstItemGone_isUnbounded() {
        assertEquals(Float.MAX_VALUE, scrolledFromTopPx(firstItemOffsetPx = null, isEmpty = false))
    }

    @Test
    fun scrolledFromTopPx_emptyList_isAtRest() {
        assertEquals(0f, scrolledFromTopPx(firstItemOffsetPx = null, isEmpty = true))
    }

    @Test
    fun topScrim_isFullyInBeforeTheHeaderLeavesTheLayout() {
        // The status bar inset is part of both distances, so it cancels out.
        val headerTopPadding = ShellChromeCenterFromStatusBar - ShellTopChromeHeight / 2
        assertTrue(ShellTopScrimExtra <= headerTopPadding + ShellTopChromeHeight)
    }

    @Test
    fun controller_withNoProviders_isHidden() {
        assertEquals(0f, ShellTopScrimController().revealedPx(fullPx = 100f))
    }

    @Test
    fun controller_withOneProvider_reportsItsValueClamped() {
        val controller = ShellTopScrimController()
        val key = Any()

        controller.register(key) { 30f }
        assertEquals(30f, controller.revealedPx(fullPx = 100f))

        controller.register(key) { 250f }
        assertEquals(100f, controller.revealedPx(fullPx = 100f))
    }

    @Test
    fun controller_latestProviderDecides_untilItIsCleared() {
        val controller = ShellTopScrimController()
        val arriving = Any()

        controller.register(Any()) { 20f }
        controller.register(arriving) { 80f }
        assertEquals(80f, controller.revealedPx(fullPx = 100f))

        controller.clear(arriving)
        assertEquals(20f, controller.revealedPx(fullPx = 100f))
    }

    @Test
    fun controller_afterLastClear_isHidden() {
        val controller = ShellTopScrimController()
        val key = Any()

        controller.register(key) { 60f }
        controller.clear(key)

        assertEquals(0f, controller.revealedPx(fullPx = 100f))
    }
}
