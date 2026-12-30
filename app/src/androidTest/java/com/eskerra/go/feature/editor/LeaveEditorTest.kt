package com.eskerra.go.feature.editor

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.eskerra.go.app.LeaveGuard
import com.eskerra.go.app.LocalLeaveGuard
import com.eskerra.go.core.model.EditableNote
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NotePath
import com.eskerra.go.ui.theme.EskerraGoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The ways out of the editor: a workspace switch asks what Back asks, and Delete asks first. */
@RunWith(AndroidJUnit4::class)
class LeaveEditorTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val guard = LeaveGuard()
    private val exit = EditorExit()
    private var state by mutableStateOf(content(unsaved = true))
    private val calls = mutableListOf<String>()

    @Test
    fun withoutChangesASwitchGoesAtOnce() {
        state = content(unsaved = false)
        show()

        switch()

        assertCalls("switch")
    }

    @Test
    fun saveGoesToTheChosenWorkspaceOnceItIsSaved() {
        show()

        switch()
        assertCalls()
        compose.onNodeWithText(QUESTION).assertIsDisplayed()
        answer("Save")
        assertCalls("save")

        compose.runOnIdle { assertEquals(true, exit.proceed()) }
        assertCalls("save", "switch")
    }

    @Test
    fun discardGoesToTheChosenWorkspace() {
        show()

        switch()
        answer("Discard")

        compose.runOnIdle { assertEquals(true, exit.proceed()) }
        assertCalls("discard", "switch")
    }

    @Test
    fun cancelForgetsTheSwitch() {
        show()

        switch()
        answer("Cancel")

        compose.onNodeWithText(QUESTION).assertDoesNotExist()
        compose.runOnIdle { assertEquals(false, exit.proceed()) }
        assertCalls()
    }

    @Test
    fun afterAFailedSaveTheSaveButtonNoLongerSwitches() {
        show()

        switch()
        answer("Save")
        compose.runOnIdle { state = state.copy(errorMessage = "Could not save") }
        compose.onNodeWithText("Save").performClick()

        compose.runOnIdle { assertEquals(false, exit.proceed()) }
        assertCalls("save", "save")
    }

    @Test
    fun backAfterAFailedSaveNoLongerSwitches() {
        show()

        switch()
        answer("Save")
        compose.onNodeWithContentDescription("Back").performClick()
        answer("Discard")

        compose.runOnIdle { assertEquals(false, exit.proceed()) }
        assertCalls("save", "discard")
    }

    @Test
    fun whileSavingASwitchDoesNothing() {
        state = content(unsaved = true).copy(isSaving = true)
        show()

        switch()

        compose.onNodeWithText(QUESTION).assertDoesNotExist()
        assertCalls()
    }

    @Test
    fun deleteAsksFirst_andCancelKeepsTheNote() {
        state = content(unsaved = false)
        show()

        compose.onNodeWithContentDescription("Delete").performClick()
        compose.onNodeWithText("Delete this note?").assertIsDisplayed()
        compose.onNodeWithText(LOST, substring = true).assertDoesNotExist()
        answer("Cancel")

        compose.onNodeWithText("Delete this note?").assertDoesNotExist()
        assertCalls()
    }

    @Test
    fun deleteWarnsAboutUnsavedText_andDeletesOnce() {
        show()

        compose.onNodeWithContentDescription("Delete").performClick()
        compose.onNodeWithText(LOST, substring = true).assertIsDisplayed()
        answer("Delete")

        compose.onNodeWithText("Delete this note?").assertDoesNotExist()
        assertCalls("delete")
    }

    @Test
    fun whileDeletingNothingElseStarts() {
        state = content(unsaved = true).copy(isDeleting = true)
        show()

        switch()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithContentDescription("Delete").performClick()

        compose.onNodeWithText(QUESTION).assertDoesNotExist()
        compose.onNodeWithText("Delete this note?").assertDoesNotExist()
        assertCalls()
    }

    private fun switch() = compose.runOnIdle { guard.leave { calls += "switch" } }

    /** The dialog's button; "Save" is also the name of the editor's own. */
    private fun answer(text: String) {
        val inDialog = hasText(text) and
            hasAnyAncestor(isDialog())
        compose.onNode(inDialog).performClick()
    }

    private fun assertCalls(vararg expected: String) =
        compose.runOnIdle { assertEquals(expected.toList(), calls) }

    private fun show() = compose.setContent {
        EskerraGoTheme {
            CompositionLocalProvider(LocalLeaveGuard provides guard) {
                NoteEditorScreen(
                    state = state,
                    onBack = { calls += "back" },
                    onSectionChange = { _, _ -> },
                    onSave = { calls += "save" },
                    onRetry = {},
                    onDiscard = { calls += "discard" },
                    onDelete = { calls += "delete" },
                    exit = exit
                )
            }
        }
    }

    private fun content(unsaved: Boolean) = NoteEditorUiState.Content(
        note = EditableNote(
            id = NoteId("Work/a.md"),
            path = NotePath("Work/a.md"),
            title = "A",
            markdown = "# A",
            isInbox = false
        ),
        draftMarkdown = if (unsaved) "# A changed" else "# A",
        isDirty = unsaved,
        isSaving = false,
        saveMessage = null,
        errorMessage = null,
        gitStatus = null
    )

    private companion object {
        const val QUESTION = "Save changes?"
        const val LOST = "Your unsaved changes will be lost too."
    }
}
