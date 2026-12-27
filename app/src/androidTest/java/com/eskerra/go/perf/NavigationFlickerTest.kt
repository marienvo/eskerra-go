package com.eskerra.go.perf

import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.eskerra.go.MainActivity
import com.eskerra.go.core.model.NoteId
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Going to a screen and back must be one change of picture: title, buttons and content together. */
@RunWith(AndroidJUnit4::class)
class NavigationFlickerTest : NoteflowPerfTest() {

    @Test
    fun everyScreenArrivesInOnePiece() = withApp { activity ->
        val hub = hubViewModel(activity)
        activity.runOnUiThread { hub.selectHub(NoteId(SyntheticNoteflowVault.flowPath(HUB))) }
        Thread.sleep(IDLE_MS)
        val steps = FrameRecorder(activity).use { recorder ->
            (0 until REPEATS).flatMap { index ->
                val inbox = "$HUB inbox 0"
                listOf(
                    recorder.tap(index, "home-to-note") {
                        clickableWithDescription("Daily, unfinished")
                    },
                    recorder.back(activity, index, "note-to-home"),
                    recorder.tap(index, "home-to-inbox") { clickableWithText("Inbox") },
                    recorder.tap(index, "inbox-to-note") { clickableWithText(inbox) },
                    recorder.tap(index, "note-to-editor") { clickableWithText("Edit") },
                    recorder.back(activity, index, "editor-to-note"),
                    recorder.back(activity, index, "note-to-inbox"),
                    recorder.back(activity, index, "inbox-to-home")
                )
            }
        }
        val inPieces = steps.filter { it.second != 1 }
        assertEquals("Screens that arrived in pieces", emptyList<Pair<String, Int>>(), inPieces)
    }

    private fun FrameRecorder.tap(
        index: Int,
        step: String,
        find: () -> AccessibilityNodeInfo
    ): Pair<String, Int> {
        val target = find()
        val recording = record(MAX_MS, onUiThread = false, quietMs = QUIET_MS) {
            check(target.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        }
        return finish(index, step, recording)
    }

    private fun FrameRecorder.back(
        activity: MainActivity,
        index: Int,
        step: String
    ): Pair<String, Int> = finish(
        index,
        step,
        record(MAX_MS, quietMs = QUIET_MS) { activity.onBackPressedDispatcher.onBackPressed() }
    )

    private fun finish(
        index: Int,
        step: String,
        recording: FrameRecorder.Recording
    ): Pair<String, Int> {
        report(index, HUB, step, recording)
        Thread.sleep(IDLE_MS)
        return step to recording.changes.size
    }

    private fun clickableWithText(text: String) = node("clickable '$text'") {
        it.isClickable && !it.isEditable && it.says(text)
    }

    private fun AccessibilityNodeInfo.says(wanted: String): Boolean = text?.toString() == wanted ||
        (0 until childCount).any { getChild(it)?.says(wanted) == true }

    private companion object {
        const val HUB = "Charlie"
        const val REPEATS = 2
        const val IDLE_MS = 1_000L
        const val QUIET_MS = 700L
        const val MAX_MS = 4_000L
    }
}
