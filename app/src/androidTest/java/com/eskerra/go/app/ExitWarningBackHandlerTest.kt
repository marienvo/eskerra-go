package com.eskerra.go.app

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExitWarningBackHandlerTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val dispatcher get() = compose.activity.onBackPressedDispatcher

    private fun back() {
        compose.runOnUiThread { dispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test
    fun firstBackIsHeldAndSecondIsLetThrough() {
        compose.setContent { ExitWarningBackHandler() }
        assertTrue(dispatcher.hasEnabledCallbacks())

        back()

        assertFalse(compose.activity.isFinishing)
        assertFalse(dispatcher.hasEnabledCallbacks())
    }

    @Test
    fun warningExpires() {
        compose.mainClock.autoAdvance = false
        compose.setContent { ExitWarningBackHandler() }
        compose.runOnUiThread { dispatcher.onBackPressed() }
        compose.mainClock.advanceTimeByFrame()

        compose.mainClock.advanceTimeBy(EXIT_CONFIRM_WINDOW_MS + 100)

        compose.runOnUiThread { assertTrue(dispatcher.hasEnabledCallbacks()) }
    }

    @Test
    fun laterBackHandlerWins() {
        var handled = 0
        compose.setContent {
            ExitWarningBackHandler()
            BackHandler { handled++ }
        }

        back()
        back()

        assertEquals(2, handled)
    }
}
