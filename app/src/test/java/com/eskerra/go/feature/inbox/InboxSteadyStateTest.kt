package com.eskerra.go.feature.inbox

import com.eskerra.go.core.inbox.InboxScope
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.ActiveTodayHubStore
import com.eskerra.go.core.usecase.DeleteInboxNotes
import com.eskerra.go.core.usecase.LoadGitStatusSummary
import com.eskerra.go.core.usecase.LoadInboxSummaries
import com.eskerra.go.core.usecase.LoadInboxSummariesCached
import com.eskerra.go.data.git.JGitWorkspaceRepository
import com.eskerra.go.data.notes.FakeInboxSnapshotStore
import com.eskerra.go.data.notes.FakeNoteRegistryRepository
import com.eskerra.go.data.notes.FakeNoteWriteRepository
import com.eskerra.go.data.notes.NoteRegistryCache
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test

/** The inbox never shows a state it has to take back: no false "empty", no passing spinner. */
@OptIn(ExperimentalCoroutinesApi::class)
class InboxSteadyStateTest {
    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun anInboxNotReadYetIsNotCalledEmpty() = runTest {
        val loader = loader(FakeNoteRegistryRepository.withInboxNotes())
        loader.deferUntilLaunchSettled()
        val model = model(loader)

        model.setSnoozeActive(false)
        model.setSnoozeActive(true)
        model.setScope(InboxScope("Work"))
        assertFalse(model.uiState.value is InboxUiState.Empty)

        loader.onLaunchSettled()
        assertEquals(InboxUiState.Empty, model.uiState.value)
    }

    @Test
    fun refreshingAnEmptyInboxKeepsItsTextOnScreen() = runTest {
        val repository = FakeNoteRegistryRepository.withInboxNotes()
        val model = model(loader(repository))
        val scans = repository.refreshCount
        val seen = mutableListOf<InboxUiState>()
        val collector = launch(UnconfinedTestDispatcher(testScheduler)) {
            model.uiState.collect { seen += it }
        }

        model.refresh()
        advanceUntilIdle()

        assertEquals(scans + 1, repository.refreshCount)
        assertEquals(listOf<InboxUiState>(InboxUiState.Empty), seen)
        collector.cancel()
    }

    @Test
    fun followsTheHubShownOnHome() = runTest {
        val home = NoteSummary(NoteId("Home/Inbox/a.md"), "A", "", true)
        val work = NoteSummary(NoteId("Work/Inbox/b.md"), "B", "", true)
        val model = model(loader(FakeNoteRegistryRepository.withInboxNotes(home, work)))
        val hub = MutableStateFlow("Home")
        model.followHub(hub.map { InboxScope(it) })
        assertEquals(listOf(home), (model.uiState.value as InboxUiState.Content).notes)

        hub.value = "Work"

        assertEquals(listOf(work), (model.uiState.value as InboxUiState.Content).notes)
    }

    @Test
    fun theShownHubWinsFromASlowlyReadStoredOne() = runTest {
        val work = NoteSummary(NoteId("Work/Inbox/b.md"), "B", "", true)
        val stored = CompletableDeferred<String>()
        val store = object : ActiveTodayHubStore {
            override suspend fun read() = stored.await()
            override suspend fun save(noteId: String) = Unit
        }
        val model = model(loader(FakeNoteRegistryRepository.withInboxNotes(work)), store)

        model.setScope(InboxScope("Work"))
        stored.complete("Home/.flow")

        assertEquals(listOf(work), (model.uiState.value as InboxUiState.Content).notes)
    }

    private fun loader(repository: FakeNoteRegistryRepository) = LoadInboxSummariesCached(
        LoadInboxSummaries(NoteRegistryCache(repository)),
        FakeInboxSnapshotStore()
    )

    private fun model(loader: LoadInboxSummariesCached, store: ActiveTodayHubStore? = null) =
        InboxViewModel(
            WorkspaceConfig("Test", "vault", null, "main", 1),
            File("."),
            loader,
            DeleteInboxNotes(
                FakeNoteWriteRepository(),
                NoteRegistryCache(FakeNoteRegistryRepository.withInboxNotes()),
                LoadGitStatusSummary(JGitWorkspaceRepository())
            ),
            store
        )
}
