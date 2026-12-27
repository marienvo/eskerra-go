package com.eskerra.go.perf

import android.app.Activity
import android.content.Intent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.eskerra.go.MainActivity
import com.eskerra.go.core.model.NoteId
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Switches noteflows in the real app and reports every visual change the user could see. */
@RunWith(AndroidJUnit4::class)
class NoteflowSwitchFlickerTest : NoteflowPerfTest() {
    @Test
    fun landingOnHomeFromANoteChangesThePictureOnce() = withApp { activity ->
        val worst = FrameRecorder(activity).use { recorder ->
            (0 until REPEATS).maxOf { index ->
                check(clickableWithText("Daily").performAction(AccessibilityNodeInfo.ACTION_CLICK))
                Thread.sleep(RECORD_MS)
                val recording = recorder.record(RECORD_MS) {
                    activity.onBackPressedDispatcher.onBackPressed()
                }
                report(index, "home", "landing", recording)
                recording.changes.size
            }
        }
        assertTrue("Landing changed the picture $worst times", worst <= MAX_CHANGES)
    }

    @Test
    fun startingOnHomeRevealsItOnce() {
        withApp { } // Leaves the snapshots a normal start paints from.
        val worst = (0 until STARTS).maxOf { index ->
            val recording = recordStart()
            report(index, "home", "start", recording)
            recording.changes.size
        }
        assertTrue("Starting changed the picture $worst times", worst in 1..MAX_START_CHANGES)
    }

    private fun recordStart(): FrameRecorder.Recording {
        val created = CompletableFuture<Activity>()
        val callback = object : ActivityLifecycleCallback {
            override fun onActivityLifecycleChanged(activity: Activity, stage: Stage) {
                if (activity is MainActivity) created.complete(activity)
            }
        }
        val monitor = ActivityLifecycleMonitorRegistry.getInstance()
        instrumentation.runOnMainSync { monitor.addLifecycleCallback(callback) }
        app.startActivity(
            Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        val activity = created.get(SETTLE_MS, TimeUnit.MILLISECONDS)
        val recording = FrameRecorder(activity).use { it.record(RECORD_MS) { } }
        instrumentation.runOnMainSync {
            monitor.removeLifecycleCallback(callback)
            activity.finish()
        }
        instrumentation.waitForIdleSync()
        Thread.sleep(500)
        return recording
    }

    @Test
    fun switchingNoteflowChangesThePictureOnce() = withApp { activity ->
        val hub = hubViewModel(activity)
        val hubs = SyntheticNoteflowVault.hubs
        val order = hubs.drop(1).map { it to "first" } +
            (0 until REPEATS).flatMap { hubs.map { hub -> hub to "repeat" } }
        val worst = FrameRecorder(activity).use { recorder ->
            order.mapIndexed { index, (name, kind) ->
                val recording = recorder.record(RECORD_MS) {
                    hub.selectHub(NoteId(SyntheticNoteflowVault.flowPath(name)))
                }
                report(index, name, kind, recording)
                recording.changes.size
            }.max()
        }
        assertTrue("A switch changed the picture $worst times", worst <= MAX_CHANGES)
    }

    @Test
    fun switchingNoteflowOnTheInboxChangesThePictureOnce() = withApp { activity ->
        val hub = hubViewModel(activity)
        val inbox = clickableWithText("Inbox")
        check(inbox.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        Thread.sleep(RECORD_MS)
        val hubs = SyntheticNoteflowVault.hubs
        val worst = FrameRecorder(activity).use { recorder ->
            (hubs.drop(1) + hubs).mapIndexed { index, name ->
                val recording = recorder.record(RECORD_MS) {
                    hub.selectHub(NoteId(SyntheticNoteflowVault.flowPath(name)))
                }
                report(index, "inbox-$name", "switch", recording)
                recording.changes.size
            }.max()
        }
        assertTrue("A switch on the inbox changed the picture $worst times", worst == 1)
    }

    private companion object {
        const val STARTS = 4
        const val REPEATS = 2

        /** Header plus body may land one frame apart; more is the staged pop-in. */
        const val MAX_CHANGES = 2

        /** Window, menu button and note input appear first by design; then Home, in one step. */
        const val MAX_START_CHANGES = 4
    }
}
