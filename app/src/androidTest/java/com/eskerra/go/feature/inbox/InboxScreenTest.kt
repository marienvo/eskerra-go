package com.eskerra.go.feature.inbox

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.eskerra.go.core.inbox.InboxEntry
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.ui.theme.EskerraGoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Selection replaces the chrome, which only a real composition can show. */
@RunWith(AndroidJUnit4::class)
class InboxScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val rows = listOf("First", "Second").map { title ->
        InboxEntry.Note(
            NoteSummary(NoteId("Inbox/$title.md"), title, "Body of $title", isInbox = true)
        )
    }
    private var selected by mutableStateOf(emptySet<NoteId>())
    private var deletes = 0

    @Test
    fun countStaysOnOneLineAndActionsShow_onANarrowScreenWithLargeText() {
        show(fontScale = 1.3f)

        select("First")

        val count = compose.onNodeWithText("1 selected").getUnclippedBoundsInRoot()
        assertTrue("The count wrapped: ${count.height}", count.height < 40.dp)
        listOf("Snooze", "Delete").forEach { compose.onNodeWithText(it).assertIsDisplayed() }
    }

    @Test
    fun selectingDoesNotMoveTheRows() {
        show()
        val before = compose.onNodeWithText("Second").getUnclippedBoundsInRoot().top

        select("First")

        assertEquals(before, compose.onNodeWithText("Second").getUnclippedBoundsInRoot().top)
    }

    @Test
    fun backEndsTheSelection() {
        show()
        select("First")

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

        compose.runOnIdle { assertEquals(emptySet<NoteId>(), selected) }
    }

    @Test
    fun deleteWaitsForAConfirmation() {
        show()
        select("First")

        compose.onNodeWithText("Delete").performClick()

        compose.onNodeWithText("Delete 1 note?").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, deletes) }
    }

    @Test
    fun emptyInboxSaysSo_butOnlyOnceItIsRead() {
        var state by mutableStateOf<InboxUiState>(
            InboxUiState.Content(emptyList(), isRefreshing = true)
        )
        show(state = { state })
        compose.onNodeWithText("All clear").assertDoesNotExist()

        state = InboxUiState.Empty

        compose.onNodeWithText("All clear").assertIsDisplayed()
        compose.onNodeWithText("Inbox").assertIsDisplayed()
    }

    private fun select(title: String) {
        compose.onNodeWithText(title).performTouchInput { longClick() }
        compose.waitForIdle()
    }

    private fun show(
        fontScale: Float = 1f,
        state: () -> InboxUiState = { InboxUiState.Content(rows) }
    ) {
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                EskerraGoTheme {
                    InboxScreen(
                        state = state(),
                        selectedNoteIds = selected,
                        isDeleting = false,
                        deleteError = null,
                        onRetry = {},
                        onEntryClick = {},
                        onAvatarClick = { selected = selected + it },
                        onClearSelection = { selected = emptySet() },
                        onDeleteSelected = { deletes++ },
                        modifier = Modifier.width(360.dp)
                    )
                }
            }
        }
    }
}
