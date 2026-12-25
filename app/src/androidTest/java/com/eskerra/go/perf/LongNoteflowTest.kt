package com.eskerra.go.perf

import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.eskerra.go.core.model.NoteId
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
                    listOf(switch, landing)
                }
            }.maxOf { it.changes.size }
        }
        assertTrue("Home changed the picture $worst times", worst in 1..MAX_CHANGES)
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
        const val MAX_CHANGES = 2
    }
}
