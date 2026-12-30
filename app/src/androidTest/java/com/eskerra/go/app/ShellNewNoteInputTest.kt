package com.eskerra.go.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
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
    private var draft by mutableStateOf("")
    private var clearedDraft by mutableStateOf<String?>(null)
    private var signal by mutableStateOf<ShellFieldSignal?>(null)

    @Test
    fun searchEntryFocusesTheFieldAndClosingLeavesIt() {
        showPill()

        compose.onNodeWithText(SEARCH_PLACEHOLDER).performClick()

        compose.onNode(hasSetTextAction()).assertIsFocused()
        compose.runOnIdle { assertEquals(null, signal) }

        compose.onNodeWithContentDescription("Close search").performClick()

        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        compose.onNodeWithText(SEARCH_PLACEHOLDER).assertIsDisplayed()
    }

    @Test
    fun clearEmptiesTheTermAndKeepsFocus() {
        query = "meeting"
        showPill()
        compose.onNodeWithText(SEARCH_PLACEHOLDER).performClick()

        compose.onNodeWithContentDescription("Clear search").performClick()

        compose.onNode(hasSetTextAction()).assertIsFocused()
        compose.runOnIdle { assertEquals("", query) }
        compose.onNodeWithContentDescription("Clear search").assertDoesNotExist()
    }

    @Test
    fun onlyAMultilineDraftCanBeCleared() {
        draft = "One line"
        showComposer()
        compose.onNodeWithContentDescription("Clear note").assertDoesNotExist()

        compose.runOnIdle { draft = "Title\nBody" }

        compose.onNodeWithContentDescription("Clear note").assertIsDisplayed()
    }

    @Test
    fun clearKeepsFocusAndUndoBringsTheDraftBack() {
        draft = "Title\nBody"
        showComposer()

        compose.onNodeWithContentDescription("Clear note").performClick()

        compose.onNode(hasSetTextAction()).assertIsFocused()
        compose.runOnIdle { assertEquals("", draft) }
        compose.onNodeWithContentDescription("Clear note").assertDoesNotExist()

        compose.onNodeWithContentDescription("Undo clear").performClick()

        compose.onNode(hasSetTextAction()).assertIsFocused()
        compose.runOnIdle { assertEquals("Title\nBody", draft) }
        compose.onNodeWithContentDescription("Undo clear").assertDoesNotExist()
        compose.onNodeWithContentDescription("Clear note").assertIsDisplayed()
    }

    private fun showComposer() {
        compose.setContent {
            ShellNewNoteInput(
                searchMode = false,
                onSearchModeChange = {},
                value = draft,
                onValueChange = { draft = it },
                onSubmit = {},
                submitEnabled = true,
                isSaving = false,
                errorMessage = null,
                canUndoClear = clearedDraft != null,
                onClear = {
                    clearedDraft = draft
                    draft = ""
                },
                onUndoClear = {
                    draft = clearedDraft.orEmpty()
                    clearedDraft = null
                }
            )
        }
    }

    /** As the shell does: the entry on More, the field on the search page. */
    private fun showPill() {
        compose.setContent {
            if (!searchMode) {
                ShellSearchEntry(
                    onClick = {
                        searchMode = true
                        signal = ShellFieldSignal.FocusAndSelectAll(token = 1L)
                    }
                )
                return@setContent
            }
            ShellNewNoteInput(
                searchMode = true,
                onSearchModeChange = { searchMode = it },
                value = query,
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
