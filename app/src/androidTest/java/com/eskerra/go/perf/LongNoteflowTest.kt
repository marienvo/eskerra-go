package com.eskerra.go.perf

import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.eskerra.go.core.model.NoteId
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Home must take as long as what is on screen, however long the noteflow below it goes on. */
@RunWith(AndroidJUnit4::class)
class LongNoteflowTest : NoteflowPerfTest() {

    @Test
    fun aLongNoteflowOpensLikeAShortOne() = withApp { activity ->
        val hub = hubViewModel(activity)
        val worst = FrameRecorder(activity).use { recorder ->
            HUBS.flatMap { name ->
                (0 until REPEATS).flatMap { index ->
                    // From another noteflow of the same short kind each time.
                    activity.runOnUiThread { hub.selectHub(flow("Bravo")) }
                    Thread.sleep(IDLE_MS)
                    val switch = recorder.record(MAX_MS, quietMs = QUIET_MS) {
                        hub.selectHub(flow(name))
                    }
                    report(index, name, "switch", switch)
                    val note = clickableWithDescription("Daily, unfinished")
                    val open = recorder.record(MAX_MS, onUiThread = false, quietMs = QUIET_MS) {
                        check(note.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                    }
                    report(index, name, "open-note", open)
                    val landing = recorder.record(MAX_MS, quietMs = QUIET_MS) {
                        activity.onBackPressedDispatcher.onBackPressed()
                    }
                    report(index, name, "landing", landing)
                    listOf(switch, open, landing)
                }
            }.maxOf { it.changes.size }
        }
        assertTrue("Home changed the picture $worst times", worst in 1..MAX_CHANGES)
    }

    @Test
    fun homeKeepsItsPlaceAfterANoteAndANewNoteflowStartsAtTheTop() = withApp { activity ->
        val hub = hubViewModel(activity)
        activity.runOnUiThread { hub.selectHub(flow(SyntheticNoteflowVault.LONG_LISTS)) }
        Thread.sleep(IDLE_MS)
        repeat(3) {
            node("a scrollable list") { it.isScrollable }
                .performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            Thread.sleep(IDLE_MS)
        }
        assertFalse("Home did not scroll", isOnScreen("Daily, unfinished"))
        FrameRecorder(activity).use { recorder ->
            val before = recorder.capture()
            val link = node("a link in the noteflow") {
                // Compose exposes a link inside a text as a bare clickable child.
                it.isClickable &&
                    !it.isEditable &&
                    it.childCount == 0 &&
                    it.contentDescription == null &&
                    it.text == null
            }
            check(link.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            Thread.sleep(IDLE_MS)
            val away = recorder.changedPercent(before, recorder.capture())
            activity.runOnUiThread { activity.onBackPressedDispatcher.onBackPressed() }
            Thread.sleep(IDLE_MS)
            val back = recorder.changedPercent(before, recorder.capture())
            assertTrue("The note did not open", away > 1.0)
            assertTrue("Home moved: $back% differs", back < 0.1)
        }

        activity.runOnUiThread { hub.selectHub(flow("Bravo")) }
        Thread.sleep(IDLE_MS)
        assertTrue("The other noteflow is not at its top", isOnScreen("Daily, unfinished"))
    }

    private fun flow(name: String) = NoteId(SyntheticNoteflowVault.flowPath(name))

    private companion object {
        val HUBS = listOf(
            "Alpha",
            SyntheticNoteflowVault.LONG_LISTS,
            SyntheticNoteflowVault.LONG_MIXED
        )
        const val REPEATS = 4
        const val IDLE_MS = 1_000L
        const val QUIET_MS = 700L
        const val MAX_MS = 6_000L
        const val MAX_CHANGES = 1
    }
}
