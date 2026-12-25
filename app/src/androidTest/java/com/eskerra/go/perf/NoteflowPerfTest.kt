package com.eskerra.go.perf

import android.graphics.Bitmap
import android.os.Bundle
import android.os.SystemClock
import android.util.Base64
import android.view.accessibility.AccessibilityNodeInfo
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.eskerra.go.EskerraGoApplication
import com.eskerra.go.MainActivity
import com.eskerra.go.feature.todayhub.TodayHubViewModel
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before

/** Runs the real app on [SyntheticNoteflowVault] and reports what [FrameRecorder] saw. */
abstract class NoteflowPerfTest {
    protected val app = ApplicationProvider.getApplicationContext<EskerraGoApplication>()
    protected val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Before
    fun seed() = runBlocking {
        SyntheticNoteflowVault.create(app.filesDir)
        app.syncRuntime.workspaceStore.save(SyntheticNoteflowVault.config)
    }

    @After
    fun clear() = runBlocking { app.syncRuntime.workspaceStore.clear() }

    protected fun hubViewModel(activity: MainActivity): TodayHubViewModel =
        ViewModelProvider(activity)["today-hub:", TodayHubViewModel::class.java]

    protected fun click(description: String) {
        val node = clickableWithDescription(description)
        check(node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) { "Click was refused" }
    }

    protected fun withApp(block: (MainActivity) -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var activity: MainActivity
            scenario.onActivity { activity = it }
            Thread.sleep(SETTLE_MS)
            block(activity)
        }
    }

    /** Clicks through accessibility. Finds the node first, so the search is not measured. */
    protected fun clickableWithDescription(description: String): AccessibilityNodeInfo {
        val deadline = SystemClock.uptimeMillis() + SETTLE_MS
        while (SystemClock.uptimeMillis() < deadline) {
            // Without this a node of the previous Home can be returned, whose click does nothing.
            instrumentation.uiAutomation.clearCache()
            instrumentation.uiAutomation.rootInActiveWindow?.find(description)?.let { return it }
            Thread.sleep(100)
        }
        error("Nothing on screen is described as '$description'")
    }

    private fun AccessibilityNodeInfo.find(description: String): AccessibilityNodeInfo? =
        takeIf { it.contentDescription?.toString() == description }
            ?: (0 until childCount).firstNotNullOfOrNull { getChild(it)?.find(description) }

    internal fun report(
        index: Int,
        name: String,
        kind: String,
        recording: FrameRecorder.Recording
    ) {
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

    protected companion object {
        const val SETTLE_MS = 5_000L
        const val RECORD_MS = 2_000L
    }
}
