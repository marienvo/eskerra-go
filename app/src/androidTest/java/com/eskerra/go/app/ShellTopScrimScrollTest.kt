package com.eskerra.go.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Scrolls a real list pixel by pixel: only `LazyColumn` itself knows which offsets it reports. */
@RunWith(AndroidJUnit4::class)
class ShellTopScrimScrollTest {
    @get:Rule
    val compose = createComposeRule()

    private val controller = ShellTopScrimController()
    private val listState = LazyListState()

    // At density 1 a dp is a px, so the scrim's height is exact.
    private val statusBarTop = 24.dp
    private val fullPx = (statusBarTop + ShellTopScrimExtra).value

    @Test
    fun scrimFollowsTheScrollPixelByPixelInBothDirections() {
        showList(rows = 100)
        val distances = 0..(fullPx.toInt() + 20)

        distances.forEach { scrolled ->
            assertEquals("down at $scrolled", expected(scrolled), revealedPx())
            scrollBy(1f)
        }
        distances.reversed().forEach { scrolled ->
            scrollBy(-1f)
            assertEquals("up at $scrolled", expected(scrolled), revealedPx())
        }
    }

    @Test
    fun scrimStaysHiddenWhenThePageFits() {
        showList(rows = 1)

        scrollBy(200f)

        assertEquals(0f, revealedPx())
    }

    private fun expected(scrolled: Int) = scrolled.toFloat().coerceAtMost(fullPx)

    private fun revealedPx() = compose.runOnIdle { controller.revealedPx(fullPx) }

    private fun scrollBy(px: Float) {
        compose.runOnIdle { listState.dispatchRawDelta(px) }
    }

    /** The layout Home and the reader share: a header item under the list's own top padding. */
    private fun showList(rows: Int) = compose.setContent {
        CompositionLocalProvider(
            LocalDensity provides Density(1f),
            LocalShellTopScrim provides controller
        ) {
            ShellTopScrimReveal { listState.scrolledFromTopPx() }
            LazyColumn(
                state = listState,
                modifier = Modifier.height(400.dp),
                contentPadding = PaddingValues(
                    top = statusBarTop + ShellChromeCenterFromStatusBar - ShellTopChromeHeight / 2
                )
            ) {
                item { Box(Modifier.fillMaxWidth().height(ShellTopChromeHeight)) }
                items(rows) { Box(Modifier.fillMaxWidth().height(40.dp)) }
            }
        }
    }
}
