package com.eskerra.go.perf

import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.eskerra.go.MainActivity
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.data.perf.ColdStartTrace
import com.eskerra.go.data.todayhub.DataStoreActiveTodayHubStore
import com.eskerra.go.feature.workspace.ActiveWorkspaceViewModel
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Switching workspace from the inbox and the editor, in the real app. */
@RunWith(AndroidJUnit4::class)
class WorkspaceSwitchTest : NoteflowPerfTest() {

    @Before
    fun addBoard() {
        val root = File(app.filesDir, SyntheticNoteflowVault.config.relativePath)
        File(root, BOARD).mkdirs()
        File(root, "$BOARD/.board").writeText("")
        File(root, "$BOARD/Idea.md").writeText("# Idea\n\nText")
    }

    @Test
    fun aBoardChosenOnTheInboxLeavesHomeInPlace() = onHome { activity ->
        tap("Inbox")
        switchTo(BOARD)
        assertEquals(BOARD, titleOnScreen(BOARD))

        // Were Home gone as well, nothing would be left to show the noteflow.
        switchTo("$HUB flow")
        assertEquals("Inbox", titleOnScreen("Inbox"))
        assertEquals(false, activity.isFinishing)
    }

    @Test
    fun aNoteflowChosenOnTheInboxStaysOnTheInbox() = onHome {
        tap("Inbox")
        switchTo("Bravo flow")

        assertEquals("Bravo inbox 0", titleOnScreen("Bravo inbox 0"))
        // Home's week is not on screen.
        assertEquals(false, isOnScreen("Tasks"))
    }

    @Test
    fun aCardCanBeEdited() = onHome {
        switchTo(BOARD)
        tap("Idea")
        tap("Edit")
        type("# Idea\n\nChanged")
        tap("Save")

        assertEquals("Changed", titleOnScreen("Changed"))
        val root = File(app.filesDir, SyntheticNoteflowVault.config.relativePath)
        assertEquals("# Idea\n\nChanged", File(root, "$BOARD/Idea.md").readText())
    }

    @Test
    fun theEditorAsksBeforeASwitchAndThenGoesThere() = onHome {
        tap("Inbox")
        tap("$HUB inbox 0")
        tap("Edit")
        type("Changed\n\nText")

        switchTo(BOARD)
        assertEquals("Save changes?", titleOnScreen("Save changes?"))
        tap("Discard")

        assertEquals(BOARD, titleOnScreen(BOARD))
        val note = File(
            app.filesDir,
            "${SyntheticNoteflowVault.config.relativePath}/$HUB/Inbox/$HUB 0.md"
        )
        assertEquals("# $HUB inbox 0\n\nBody", note.readText())
    }

    @Test
    fun aStartOnABoardEndsTheSplash() {
        val store = DataStoreActiveTodayHubStore(app)
        runBlocking { store.saveBoard(BOARD) }
        val ready = ColdStartTrace::class.java.getDeclaredField("inputReadyMs")
        ready.isAccessible = true
        ready.setLong(ColdStartTrace, -1L)
        check(!ColdStartTrace.isInputReady())
        try {
            withApp {
                assertEquals(BOARD, titleOnScreen(BOARD))
                assertEquals(true, ColdStartTrace.isInputReady())
                tap("More")
                assertEquals("Sync settings", titleOnScreen("Sync settings"))
                tap("Home")
                assertEquals("Idea", titleOnScreen("Idea"))
            }
        } finally {
            runBlocking { store.saveBoard(null) }
        }
    }

    /** Written on Recent, it is on the Board, on top of Recent, and not in an inbox. */
    @Test
    fun aNoteWrittenOnABoardStaysThere() = onHome {
        switchTo(BOARD)
        tap("Recent")
        type("Fresh card")
        tap("Save note")

        assertEquals("Fresh card", titleOnScreen("Fresh card"))
        val root = File(app.filesDir, SyntheticNoteflowVault.config.relativePath)
        assertEquals("# Fresh card\n", File(root, "$BOARD/Fresh card.md").readText())

        type("Half a thought")
        switchTo("$HUB flow")
        assertEquals(false, isOnScreen("Half a thought"))
        switchTo(BOARD)
        assertEquals("Half a thought", titleOnScreen("Half a thought"))
        type("")
    }

    private fun type(text: String) {
        val field = node("a text field") { it.isEditable }
        val typed = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        check(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, typed))
        Thread.sleep(IDLE_MS)
    }

    private fun onHome(block: (MainActivity) -> Unit) = withApp { activity ->
        val hub = NoteId(SyntheticNoteflowVault.flowPath(HUB))
        activity.runOnUiThread { hubViewModel(activity).selectHub(hub) }
        Thread.sleep(IDLE_MS)
        try {
            block(activity)
        } finally {
            // The choice is stored: the next run must not start on the Board.
            val workspace =
                ViewModelProvider(activity)["workspace:", ActiveWorkspaceViewModel::class.java]
            activity.runOnUiThread { workspace.showNoteflow() }
            Thread.sleep(IDLE_MS)
        }
    }

    private fun switchTo(name: String) {
        tap("Switch workspace")
        Thread.sleep(IDLE_MS)
        tap(name)
    }

    private fun tap(text: String) {
        val target = node("clickable '$text'") { it.isButtonFor(text) }
        check(target.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        Thread.sleep(IDLE_MS)
    }

    private fun titleOnScreen(text: String) =
        node("'$text'") { it.text?.toString() == text }.text.toString()

    /** The innermost one: what holds a menu can be clickable as well. */
    private fun AccessibilityNodeInfo.isButtonFor(wanted: String): Boolean = isClickable &&
        !isEditable &&
        says(wanted) &&
        (0 until childCount).none { getChild(it)?.holdsButtonFor(wanted) == true }

    private fun AccessibilityNodeInfo.holdsButtonFor(wanted: String): Boolean =
        (isClickable && says(wanted)) ||
            (0 until childCount).any { getChild(it)?.holdsButtonFor(wanted) == true }

    private fun AccessibilityNodeInfo.says(wanted: String): Boolean = text?.toString() == wanted ||
        contentDescription?.toString() == wanted ||
        (0 until childCount).any { getChild(it)?.says(wanted) == true }

    private companion object {
        const val HUB = "Charlie"
        const val BOARD = "Ideas"
        const val IDLE_MS = 800L
    }
}
