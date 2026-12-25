package com.eskerra.go.perf

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.SystemClock
import android.util.Base64
import android.view.accessibility.AccessibilityNodeInfo
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.eskerra.go.EskerraGoApplication
import com.eskerra.go.MainActivity
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.feature.todayhub.TodayHubViewModel
import java.io.ByteArrayOutputStream
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Switches noteflows in the real app and reports every visual change the user could see. */
@RunWith(AndroidJUnit4::class)
class NoteflowSwitchFlickerTest {
    private val app = ApplicationProvider.getApplicationContext<EskerraGoApplication>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Before
    fun seed() = runBlocking {
        SyntheticNoteflowVault.create(app.filesDir)
        app.syncRuntime.workspaceStore.save(SyntheticNoteflowVault.config)
    }

    @After
    fun clear() = runBlocking { app.syncRuntime.workspaceStore.clear() }

    @Test
    fun landingOnHomeFromANoteChangesThePictureOnce() = withApp { activity ->
        val worst = FrameRecorder(activity).use { recorder ->
            (0 until REPEATS).maxOf { index ->
                clickableWithDescription("Daily, unfinished")
                    .performAction(AccessibilityNodeInfo.ACTION_CLICK)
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
        val hub = ViewModelProvider(activity)["today-hub:", TodayHubViewModel::class.java]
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

    private fun withApp(block: (MainActivity) -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var activity: MainActivity
            scenario.onActivity { activity = it }
            Thread.sleep(SETTLE_MS)
            block(activity)
        }
    }

    /** Clicks through accessibility. Finds the node first, so the search is not measured. */
    private fun clickableWithDescription(description: String): AccessibilityNodeInfo {
        val deadline = SystemClock.uptimeMillis() + SETTLE_MS
        while (SystemClock.uptimeMillis() < deadline) {
            instrumentation.uiAutomation.rootInActiveWindow?.find(description)?.let { return it }
            Thread.sleep(100)
        }
        error("Nothing on screen is described as '$description'")
    }

    private fun AccessibilityNodeInfo.find(description: String): AccessibilityNodeInfo? =
        takeIf { it.contentDescription?.toString() == description }
            ?: (0 until childCount).firstNotNullOfOrNull { getChild(it)?.find(description) }

    private fun report(index: Int, name: String, kind: String, recording: FrameRecorder.Recording) {
        val steps = recording.changes.joinToString(" ") {
            "%d:%.1f%%".format(it.atMs, it.changedPercent)
        }
        val status = Bundle()
        status.putString(
            "flicker",
            "$kind $name changes=${recording.changes.size} " +
                "first=${recording.changes.firstOrNull()?.atMs} " +
                "stable=${recording.changes.lastOrNull()?.atMs} " +
                "samples=${recording.samples} [$steps]"
        )
        if (InstrumentationRegistry.getArguments().getString("frames") != "off" && index < 2) {
            recording.changes.take(8).forEachIndexed { step, change ->
                status.putString("frame-$index-$step-${change.atMs}", png(change.bitmap))
            }
        }
        instrumentation.sendStatus(0, status)
    }

    private fun png(bitmap: Bitmap): String = ByteArrayOutputStream().use {
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        Base64.encodeToString(it.toByteArray(), Base64.NO_WRAP)
    }

    private companion object {
        const val SETTLE_MS = 5_000L
        const val RECORD_MS = 2_000L
        const val STARTS = 4
        const val REPEATS = 2

        /** Header plus body may land one frame apart; more is the staged pop-in. */
        const val MAX_CHANGES = 2

        /** Window, menu button and note input appear first by design; then Home, in one step. */
        const val MAX_START_CHANGES = 4
    }
}
