package com.eskerra.go.perf

import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.eskerra.go.MainActivity
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.todayhub.WeekRowTarget
import com.eskerra.go.feature.todayhub.TodayHubUiState
import com.eskerra.go.feature.todayhub.TodayHubViewModel
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** One Edit button opens the whole week, with a field per column, and saving returns to it. */
@RunWith(AndroidJUnit4::class)
class WeekEditTest : NoteflowPerfTest() {
    private val root = File(app.filesDir, SyntheticNoteflowVault.config.relativePath)

    /** The seeded week is higher than the screen, and the text checked here would be below it. */
    @Before
    fun shortenTheWeek() {
        val hub = File(root, HUB)
        hub.listFiles { file -> file.name.endsWith(".md") }!!.single()
            .writeText(listOf("Plan", "- task", "- later").joinToString(MARK))
    }

    @Test
    fun severalColumnsAreSavedAtOnce_andHomeShowsThemInOnePiece() = withApp { activity ->
        val hub = shown(activity)
        val week = weekFile(hub)
        val later = week.readText().split(MARK)[2]
        val changes = FrameRecorder(activity).use { recorder ->
            (0 until REPEATS).map { index ->
                click(iconButton("Edit"))
                type("Note content", "Plan $index")
                type("Tasks", "- task $index")
                val save = clickableWithText("Save")
                val recording = recorder.record(MAX_MS, onUiThread = false, quietMs = IDLE_MS) {
                    check(save.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                }
                report(index, HUB, "week-save", recording)
                Thread.sleep(IDLE_MS)
                assertEquals("Plan $index$MARK- task $index$MARK$later", week.readText())
                assertTrue("Home shows it", isOnScreen("Plan $index"))
                recording.changes.count { it.changedPercent > CURSOR_PERCENT }
            }
        }
        assertEquals("Pictures per save", List(REPEATS) { 1 }, changes)
    }

    @Test
    fun aWeekWithoutAFileCanBeFilledAndEmptied() = withApp { activity ->
        val hub = shown(activity)
        activity.runOnUiThread { hub.openWeek(missingWeek(hub), null) }
        Thread.sleep(IDLE_MS)
        val week = weekFile(hub)
        assertFalse(week.exists())

        click(iconButton("Edit"))
        type("Later", "- filled")
        click(clickableWithText("Save"))
        assertEquals("$MARK$MARK- filled", week.readText())
        assertEquals("Back at the same week", week, weekFile(hub))

        click(iconButton("Edit"))
        assertFalse("A week has no Delete", isDescribedOnScreen("Delete"))
        type("Later", "")
        click(clickableWithText("Save"))
        assertFalse(week.exists())
        assertEquals("Back at the same week", week, weekFile(hub))
    }

    @Test
    fun aLongColumnGrowsAndKeepsItsCursorAboveTheKeyboard() = withApp { activity ->
        shown(activity)
        click(iconButton("Edit"))
        click(field("Tasks"))
        // The process may still hold the text that another test saved here.
        val text = focusedField().text?.toString().orEmpty()
        assertTrue("The cursor is in '$text'", text.startsWith("- task"))
        val short = heightOf(focusedField())
        type(focusedField(), (1..60).joinToString("\n") { "- line $it" })
        assertTrue("It grew", heightOf(focusedField()) > short)

        val target = focusedField()
        val end = target.text.length
        target.performAction(
            AccessibilityNodeInfo.ACTION_SET_SELECTION,
            Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, end)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, end)
            }
        )
        Thread.sleep(IDLE_MS)

        val insets = ViewCompat.getRootWindowInsets(activity.window.decorView)!!
        assertTrue("The keyboard is up", insets.isVisible(WindowInsetsCompat.Type.ime()))
        val bounds = Rect().also { focusedField().getBoundsInScreen(it) }
        val keyboardTop = activity.window.decorView.height -
            insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
        assertTrue("The end at ${bounds.bottom} is above $keyboardTop", bounds.bottom < keyboardTop)
    }

    private fun shown(activity: MainActivity): TodayHubViewModel {
        val hub = hubViewModel(activity)
        activity.runOnUiThread { hub.selectHub(NoteId(SyntheticNoteflowVault.flowPath(HUB))) }
        Thread.sleep(IDLE_MS)
        return hub
    }

    private fun content(hub: TodayHubViewModel) = hub.uiState.value as TodayHubUiState.Content

    private fun weekFile(hub: TodayHubViewModel): File =
        File(root, content(hub).row!!.rowNoteId.value)

    private fun missingWeek(hub: TodayHubViewModel) =
        WeekRowTarget(content(hub).activeHubId, "2026-01-05")

    private fun field(name: String) =
        node("the field $name") { it.isEditable && it.contentDescription?.toString() == name }

    /** While it has the cursor, a field does not report its name. */
    private fun focusedField() = node("the field with the cursor") { it.isEditable && it.isFocused }

    private fun heightOf(node: AccessibilityNodeInfo) =
        Rect().also { node.getBoundsInScreen(it) }.height()

    private fun click(target: AccessibilityNodeInfo) {
        check(target.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        Thread.sleep(IDLE_MS)
    }

    private fun type(name: String, text: String) = type(field(name), text)

    private fun type(field: AccessibilityNodeInfo, text: String) {
        val arguments = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        check(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments))
        Thread.sleep(TYPE_MS)
    }

    private companion object {
        const val HUB = "Charlie"
        const val REPEATS = 3
        const val IDLE_MS = 1_000L
        const val TYPE_MS = 300L
        const val MAX_MS = 4_000L
        const val MARK = "\n\n::today-section::\n\n"

        /** The blinking cursor's own change. */
        const val CURSOR_PERCENT = 0.1
    }
}
