package com.eskerra.go.feature.inbox

import com.eskerra.go.core.inbox.InboxEntry
import com.eskerra.go.core.inbox.InboxSnooze
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.NoteToken
import com.eskerra.go.core.usecase.MarkDoneResult
import com.eskerra.go.core.usecase.SnoozeInboxNotes
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class InboxDoneViewModelTest {
    private val good = dated("Flow/Work/2026-11-01.md")
    private val bad = dated("Flow/Home/2026-11-01.md")
    private val action = InboxEntry.Token(
        NoteId("Plan.md"),
        NoteToken(
            kind = NoteToken.Kind.ACTION,
            slug = "a",
            stamp = "2026-01-01_0900",
            text = "@[a]2026-01-01_0900",
            anchor = "",
            ordinal = 0,
            position = 0,
            display = "Plan"
        ),
        1L
    )
    private val shown = listOf(good, bad, action)
    private val tomorrow = LocalDate.now().plusDays(1)
    private val snoozed = mutableListOf<Pair<List<NoteId>, Instant>>()
    private val viewModel = InboxDoneViewModel(
        markEntriesDone = { MarkDoneResult(emptySet(), it.map(InboxEntry::noteId)) },
        snoozeNotes = { notes, until ->
            snoozed += notes.map { it.id } to until
            val (failed, succeeded) = notes.map { it.id }.partition { it == bad.noteId }
            SnoozeInboxNotes.Outcome(succeeded, failed, refreshFailed = false)
        }
    )

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun snoozesTheSelectedDatedNotesAndKeepsAFailedOneSelected() = runTest {
        listOf(good, bad).forEach { viewModel.toggle(it.key) }
        viewModel.snooze(shown, tomorrow)

        val until = InboxSnooze.until(tomorrow, ZoneId.systemDefault())
        assertEquals(listOf(listOf(good.noteId, bad.noteId) to until), snoozed)
        assertEquals(setOf(bad.key), viewModel.state.value.selected)
        assertNotNull(viewModel.state.value.error)
        assertEquals(listOf(good.noteId.value), viewModel.mutations.first())
    }

    @Test
    fun aSelectionWithAnActionIsNotSnoozed() {
        listOf(good, action).forEach { viewModel.toggle(it.key) }
        viewModel.snooze(shown, tomorrow)

        assertTrue(snoozed.isEmpty())
        assertEquals(setOf(good.key, action.key), viewModel.state.value.selected)
    }

    @Test
    fun todayIsRefused() {
        viewModel.toggle(good.key)
        viewModel.snooze(shown, LocalDate.now())

        assertTrue(snoozed.isEmpty())
        assertNotNull(viewModel.state.value.error)
    }

    @Test
    fun markingDoneStillWorksForEveryRow() = runTest {
        listOf(good, action).forEach { viewModel.toggle(it.key) }
        viewModel.markDone(shown)

        assertTrue(viewModel.state.value.selected.isEmpty())
        assertNull(viewModel.state.value.error)
        assertEquals(listOf("Flow/Work/2026-11-01.md", "Plan.md"), viewModel.mutations.first())
    }

    private fun dated(path: String) =
        InboxEntry.DatedNote(NoteSummary(NoteId(path), path, "", isInbox = false), "Work")
}
