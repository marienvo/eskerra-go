package com.eskerra.go.perf

import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.eskerra.go.MainActivity
import com.eskerra.go.core.model.NoteId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Saving goes from the editor to the note in one change of picture, also with the keyboard up. */
@RunWith(AndroidJUnit4::class)
class EditorSaveFlickerTest : NoteflowPerfTest() {

    @Test
    fun savingArrivesAtTheNoteInOnePiece() = withApp { activity ->
        val hub = hubViewModel(activity)
        activity.runOnUiThread { hub.selectHub(NoteId(SyntheticNoteflowVault.flowPath(HUB))) }
        Thread.sleep(IDLE_MS)
        click(clickableWithText("Inbox"))
        click(clickableWithText("$HUB inbox 0"))
        val changes = FrameRecorder(activity).use { recorder ->
            (0 until REPEATS).map { index ->
                click(clickableWithText("Edit"))
                val field = node("the text field") { it.isEditable }
                click(field)
                type(field, "# $HUB inbox 0\n\nBody $index\n" + "\nA line of text.".repeat(8))
                Thread.sleep(IDLE_MS)
                assertTrue("The keyboard is up", keyboardIsUp(activity))
                val save = clickableWithText("Save")
                val recording = recorder.record(MAX_MS, onUiThread = false, quietMs = QUIET_MS) {
                    check(save.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                }
                report(index, HUB, "editor-save", recording)
                Thread.sleep(IDLE_MS)
                recording.changes.count { it.changedPercent > CURSOR_PERCENT }
            }
        }
        assertEquals("Pictures per save", List(REPEATS) { 1 }, changes)
    }

    @Test
    fun thePillStillRidesOnItsOwnKeyboard() = withApp { activity ->
        val atRest = pillTop()

        click(node("the pill") { it.isEditable })
        assertTrue("The keyboard is up", keyboardIsUp(activity))
        val lifted = pillTop()
        val keyboard = activity.keyboardPx()
        assertTrue(
            "The pill goes from $atRest to $lifted for a keyboard of $keyboard",
            lifted < atRest - keyboard / 2
        )

        activity.runOnUiThread {
            WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                .hide(WindowInsetsCompat.Type.ime())
        }
        Thread.sleep(IDLE_MS)
        assertEquals("The pill is back", atRest, pillTop())
    }

    private fun pillTop(): Int =
        Rect().also { node("the pill") { it.isEditable }.getBoundsInScreen(it) }.top

    private fun MainActivity.keyboardPx(): Int = ViewCompat.getRootWindowInsets(window.decorView)!!
        .getInsets(WindowInsetsCompat.Type.ime()).bottom

    private fun click(target: AccessibilityNodeInfo) {
        check(target.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        Thread.sleep(IDLE_MS)
    }

    private fun type(field: AccessibilityNodeInfo, text: String) {
        val arguments = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        check(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments))
    }

    private fun keyboardIsUp(activity: MainActivity): Boolean =
        ViewCompat.getRootWindowInsets(activity.window.decorView)
            ?.isVisible(WindowInsetsCompat.Type.ime()) == true

    private companion object {
        const val HUB = "Charlie"
        const val REPEATS = 3
        const val IDLE_MS = 1_000L
        const val QUIET_MS = 1_000L
        const val MAX_MS = 4_000L

        /** The blinking cursor's own change. */
        const val CURSOR_PERCENT = 0.1
    }
}
