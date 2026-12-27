package com.eskerra.go.app

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellTopScrimTest {
    @Test
    fun topScrimBottomPx_growsWithTheScrollUpToTheFeather() {
        fun bottom(scrolled: Float) = topScrimBottomPx(scrolled, restPx = 56f, featherPx = 24f)

        assertEquals(56f, bottom(-20f))
        assertEquals(56f, bottom(0f))
        assertEquals(58f, bottom(1f))
        assertEquals(80f, bottom(12f))
        assertEquals(80f, bottom(Float.MAX_VALUE))
    }

    @Test
    fun topScrim_atRest_endsBeforeTheContentStarts() {
        val headerTopPadding = ShellChromeCenterFromStatusBar - ShellTopChromeHeight / 2
        assertTrue(ShellTopScrimExtra <= headerTopPadding + ShellTopChromeHeight)
        assertTrue(ShellTopScrimSolid < ShellTopScrimExtra)
    }

    @Test
    fun topScrim_isDarkBehindTheTitleWhenFullyGrown_withoutBeingSolid() {
        val bottom = ShellTopScrimExtra + ShellTopScrimFeather
        val stops = topEdgeScrimStops(Color.Black, solidStop = ShellTopScrimSolid / bottom)
        val titleCenter = ShellChromeCenterFromStatusBar / bottom

        val alpha = stops.last { it.first <= titleCenter }.second.alpha
        assertTrue("alpha $alpha", alpha in 0.9f..0.99f)
    }

    @Test
    fun topEdgeScrimStops_areSolidAtTheTopAndThenOnlyFade() {
        val stops = topEdgeScrimStops(Color.Black, solidStop = 0.6f)

        assertEquals(0f to 1f, stops[0].first to stops[0].second.alpha)
        assertEquals(0.6f to 1f, stops[1].first to stops[1].second.alpha)
        assertEquals(1f to 0f, stops.last().first to stops.last().second.alpha)
        stops.toList().zipWithNext { upper, lower ->
            assertTrue(upper.first < lower.first)
            assertTrue(upper.second.alpha >= lower.second.alpha)
        }
    }

    @Test
    fun topScrimAlpha_isSolidUnlessTheScreenHasItsOwnBarThere() {
        assertEquals(1f, topScrimAlpha(0f, titleCovered = false, fadePx = 56f))
        assertEquals(0f, topScrimAlpha(0f, titleCovered = true, fadePx = 56f))
        assertEquals(0.5f, topScrimAlpha(28f, titleCovered = true, fadePx = 56f))
        assertEquals(1f, topScrimAlpha(Float.MAX_VALUE, titleCovered = true, fadePx = 56f))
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
        val measurable = headerTopPadding + ShellTopChromeHeight
        assertTrue(ShellTopScrimFeather / TOP_SCRIM_GROWTH <= measurable)
        assertTrue(ShellTopChromeHeight <= measurable)
    }

    @Test
    fun controller_withNoProviders_hasNoScroll() {
        assertNull(ShellTopScrimController().scrolledPx())
    }

    @Test
    fun controller_latestProviderDecides_untilItIsCleared() {
        val controller = ShellTopScrimController()
        val first = Any()
        val arriving = Any()

        controller.register(first) { 20f }
        controller.register(arriving) { 80f }
        assertEquals(80f, controller.scrolledPx())

        controller.clear(arriving)
        assertEquals(20f, controller.scrolledPx())

        controller.clear(first)
        assertNull(controller.scrolledPx())
    }

    @Test
    fun controller_registeringAgain_replacesTheProvider() {
        val controller = ShellTopScrimController()
        val key = Any()

        controller.register(key) { 30f }
        controller.register(key) { 40f }
        assertEquals(40f, controller.scrolledPx())

        controller.clear(key)
        assertNull(controller.scrolledPx())
    }
}
