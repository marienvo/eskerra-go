package com.eskerra.go.perf

import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.eskerra.go.MainActivity
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.data.board.DataStoreRecentNotesStore
import com.eskerra.go.data.todayhub.DataStoreActiveTodayHubStore
import java.io.File
import kotlinx.coroutines.runBlocking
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
                        linkInTheNoteflow()
                    },
                    recorder.back(activity, index, "note-to-home"),
                    recorder.tap(index, "home-to-inbox") { clickableWithText("Inbox") },
                    recorder.tap(index, "inbox-to-note") { clickableWithText(inbox) },
                    recorder.tap(index, "note-to-editor") { clickableWithText("Edit") },
                    recorder.back(activity, index, "editor-to-note"),
                    recorder.back(activity, index, "note-to-inbox"),
                    recorder.tap(index, "select", AccessibilityNodeInfo.ACTION_LONG_CLICK) {
                        clickableWithText(inbox)
                    },
                    recorder.back(activity, index, "deselect"),
                    recorder.back(activity, index, "inbox-to-home"),
                    recorder.tap(index, "home-to-inbox-tab") { clickableWithText("Inbox") },
                    recorder.tap(index, "inbox-to-home-tab") { clickableWithText("Home") },
                    recorder.tap(index, "home-to-more") { clickableWithText("More") },
                    recorder.tap(index, "more-to-settings") {
                        clickableWithText("Reminder settings")
                    },
                    recorder.back(activity, index, "settings-to-more"),
                    recorder.back(activity, index, "more-to-home")
                )
            }
        }
        val inPieces = steps.filter { it.second != 1 }
        assertEquals("Screens that arrived in pieces", emptyList<Pair<String, Int>>(), inPieces)
    }

    /** Opening a note puts it on top of Recent, which must be so before Recent is back. */
    @Test
    fun theScreensOfABoardArriveInOnePiece() {
        val root = File(app.filesDir, SyntheticNoteflowVault.config.relativePath)
        File(root, "Ideas").mkdirs()
        File(root, "Ideas/.board").writeText("")
        val cards = listOf("First", "Second", "Third")
        cards.forEach {
            File(root, "Ideas/$it.md").writeText("---\ncolor: sage\n---\n# $it\n\nText")
        }
        val board = DataStoreActiveTodayHubStore(app)
        val recents = DataStoreRecentNotesStore(app)
        runBlocking {
            board.saveBoard("Ideas")
            cards.forEach {
                recents.opened(SyntheticNoteflowVault.config, "Ideas", NoteId("Ideas/$it.md"))
            }
        }
        try {
            withApp { activity ->
                val steps = FrameRecorder(activity).use { recorder ->
                    cards.take(REPEATS).flatMapIndexed { index, card ->
                        listOf(
                            recorder.tap(index, "board-to-note") { clickableWithText(card) },
                            recorder.back(activity, index, "note-to-board"),
                            recorder.tap(index, "board-to-recent") { clickableWithText("Recent") },
                            recorder.tap(index, "recent-to-note") { clickableWithText("Third") },
                            recorder.back(activity, index, "note-to-recent"),
                            recorder.tap(index, "recent-to-board") { clickableWithText("Home") }
                        )
                    }
                }
                val inPieces = steps.filter { it.second != 1 }
                assertEquals(emptyList<Pair<String, Int>>(), inPieces)
            }
        } finally {
            runBlocking { board.saveBoard(null) }
        }
    }

    private fun FrameRecorder.tap(
        index: Int,
        step: String,
        action: Int = AccessibilityNodeInfo.ACTION_CLICK,
        find: () -> AccessibilityNodeInfo
    ): Pair<String, Int> {
        val target = find()
        val recording = record(MAX_MS, onUiThread = false, quietMs = QUIET_MS) {
            check(target.performAction(action))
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

    private companion object {
        const val HUB = "Charlie"
        const val REPEATS = 2
        const val IDLE_MS = 1_000L
        const val QUIET_MS = 700L
        const val MAX_MS = 4_000L
    }
}
