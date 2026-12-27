package com.eskerra.go.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Focus only exists in a running composition, so the search entry is checked on a device. */
@RunWith(AndroidJUnit4::class)
class ShellNewNoteInputTest {
    @get:Rule
    val compose = createComposeRule()

    private var searchMode by mutableStateOf(false)
    private var query by mutableStateOf("")
    private var signal by mutableStateOf<ShellFieldSignal?>(null)
    private var composeEnabled = true

    @Test
    fun searchButtonFocusesTheFieldAndClosingReleasesIt() {
        showPill()

        compose.onNodeWithContentDescription("Search").performClick()

        compose.onNode(hasSetTextAction()).assertIsFocused()
        compose.runOnIdle { assertEquals(null, signal) }

        compose.onNodeWithContentDescription("Close search").performClick()

        compose.onNode(hasSetTextAction()).assertIsNotFocused()
        compose.onNodeWithContentDescription("Save note").assertIsDisplayed()
    }

    @Test
    fun clearEmptiesTheTermAndKeepsFocus() {
        query = "meeting"
        showPill()
        compose.onNodeWithContentDescription("Search").performClick()

        compose.onNodeWithContentDescription("Clear search").performClick()

        compose.onNode(hasSetTextAction()).assertIsFocused()
        compose.runOnIdle { assertEquals("", query) }
        compose.onNodeWithContentDescription("Clear search").assertDoesNotExist()
    }

    @Test
    fun withoutComposingOnlySearchIsOfferedAndItStillWorks() {
        composeEnabled = false
        showPill()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()

        compose.onNodeWithContentDescription("Search").performClick()

        compose.onNode(hasSetTextAction()).assertIsFocused()
        compose.onNodeWithContentDescription("Close search").performClick()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
    }

    private fun showPill() {
        compose.setContent {
            ShellNewNoteInput(
                composeEnabled = composeEnabled,
                searchMode = searchMode,
                onSearchModeChange = { enabled ->
                    searchMode = enabled
                    if (enabled) signal = ShellFieldSignal.FocusAndSelectAll(token = 1L)
                },
                value = if (searchMode) query else "",
                onValueChange = { query = it },
                onSubmit = {},
                submitEnabled = false,
                isSaving = false,
                errorMessage = null,
                fieldSignal = signal,
                onFieldSignalHandled = { signal = null }
            )
        }
    }
}
