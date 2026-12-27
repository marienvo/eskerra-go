package com.eskerra.go.app

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.workspace.WorkspaceEntry
import com.eskerra.go.core.workspace.WorkspaceRef
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Tap, menu and swipe share one small area, which only a real composition can tell apart. */
@RunWith(AndroidJUnit4::class)
class ShellWorkspaceTitleTest {
    @get:Rule
    val compose = createComposeRule()

    private val daily = WorkspaceEntry(WorkspaceRef.Noteflow(NoteId("Daily/.flow")), "Daily")
    private val work = WorkspaceEntry(WorkspaceRef.Noteflow(NoteId("Work/.flow")), "Work")
    private val ideas = WorkspaceEntry(WorkspaceRef.Board(BoardRef("Ideas")), "Ideas")

    private var taps = 0
    private val picked = mutableListOf<WorkspaceRef>()

    @Test
    fun tappingTheNameGoesHomeWithoutSwitching() {
        show()

        compose.onNodeWithText("Work").performClick()

        compose.runOnIdle {
            assertEquals(1, taps)
            assertEquals(emptyList<WorkspaceRef>(), picked)
        }
    }

    @Test
    fun swipingGoesToTheNeighbour() {
        show()

        compose.onNodeWithText("Work").performTouchInput { swipeLeft(startX = right, endX = -400f) }
        compose.onNodeWithText("Work").performTouchInput { swipeRight(startX = left, endX = 400f) }

        compose.runOnIdle {
            assertEquals(listOf(ideas.ref, daily.ref), picked)
            assertEquals(0, taps)
        }
    }

    @Test
    fun theMenuListsEveryWorkspace() {
        show()

        compose.onNodeWithContentDescription("Switch workspace").performClick()
        compose.onNodeWithText("Ideas").performClick()

        compose.runOnIdle { assertEquals(listOf(ideas.ref), picked) }
    }

    @Test
    fun aPassiveTitleOffersNothing() {
        show(passive = true)

        compose.onNodeWithContentDescription("Switch workspace").assertDoesNotExist()
        val node = compose.onNodeWithText("Work").fetchSemanticsNode()
        assertEquals(false, node.config.contains(SemanticsActions.OnClick))
    }

    private fun show(passive: Boolean = false) {
        compose.setContent {
            ShellWorkspaceTitle(
                ShellTitle(
                    label = "Work",
                    active = work.ref,
                    entries = listOf(daily, work, ideas),
                    onTap = if (passive) null else ({ taps++ }),
                    onSelect = { picked += it }
                )
            )
        }
    }
}
