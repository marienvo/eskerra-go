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
import com.eskerra.go.app.RepositoryViewModelStores
import com.eskerra.go.data.workspace.WorkspacePaths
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

    /** The ViewModels of the one repository that these tests set up. */
    protected fun repositoryViewModels(activity: MainActivity): ViewModelProvider {
        val stores = ViewModelProvider(activity)[RepositoryViewModelStores::class.java]
        return ViewModelProvider(stores.ownerOf(WorkspacePaths.DEFAULT_RELATIVE_PATH))
    }

    protected fun hubViewModel(activity: MainActivity): TodayHubViewModel =
        repositoryViewModels(activity)["today-hub:", TodayHubViewModel::class.java]

    protected fun withApp(block: (MainActivity) -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var activity: MainActivity
            scenario.onActivity { activity = it }
            Thread.sleep(SETTLE_MS)
            block(activity)
        }
    }

    protected fun clickableWithDescription(description: String): AccessibilityNodeInfo =
        node("'$description'") { it.contentDescription?.toString() == description }

    /** A row or line that shows [text]; Compose puts the text on a child of what is clickable. */
    protected fun clickableWithText(text: String): AccessibilityNodeInfo =
        node("clickable '$text'") { it.isClickable && !it.isEditable && it.says(text) }

    protected fun iconButton(description: String): AccessibilityNodeInfo =
        node("button '$description'") { it.isClickable && it.isDescribedAs(description) }

    private fun AccessibilityNodeInfo.isDescribedAs(wanted: String): Boolean =
        contentDescription?.toString() == wanted ||
            (0 until childCount).any { getChild(it)?.isDescribedAs(wanted) == true }

    /** Compose exposes a link inside a text as a bare clickable child. */
    protected fun linkInTheNoteflow(): AccessibilityNodeInfo = node("a link in the noteflow") {
        it.isClickable &&
            !it.isEditable &&
            it.childCount == 0 &&
            it.contentDescription == null &&
            it.text == null
    }

    protected fun isOnScreen(text: String): Boolean =
        findNode { it.text?.toString() == text } != null

    protected fun isDescribedOnScreen(description: String): Boolean =
        findNode { it.contentDescription?.toString() == description } != null

    private fun AccessibilityNodeInfo.says(wanted: String): Boolean = text?.toString() == wanted ||
        (0 until childCount).any { getChild(it)?.says(wanted) == true }

    /** Waits for the first node that [matches]; [what] names it in the failure. */
    protected fun node(
        what: String,
        matches: (AccessibilityNodeInfo) -> Boolean
    ): AccessibilityNodeInfo {
        val deadline = SystemClock.uptimeMillis() + SETTLE_MS
        while (SystemClock.uptimeMillis() < deadline) {
            findNode(matches)?.let { return it }
            Thread.sleep(100)
        }
        error("Not on screen: $what")
    }

    private fun findNode(matches: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        // Without this a node of the previous Home can be returned, whose click does nothing.
        instrumentation.uiAutomation.clearCache()
        return instrumentation.uiAutomation.rootInActiveWindow?.find(matches)
    }

    private fun AccessibilityNodeInfo.find(
        matches: (AccessibilityNodeInfo) -> Boolean
    ): AccessibilityNodeInfo? = takeIf(matches)
        ?: (0 until childCount).firstNotNullOfOrNull { getChild(it)?.find(matches) }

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
