package com.eskerra.go.feature.editor

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.Draft
import com.eskerra.go.core.repository.DraftStore
import com.eskerra.go.core.usecase.LoadEditableNote
import com.eskerra.go.core.usecase.LoadGitStatusSummary
import com.eskerra.go.core.usecase.SaveNote
import com.eskerra.go.data.git.JGitWorkspaceRepository
import com.eskerra.go.data.notes.FakeNoteContentRepository
import com.eskerra.go.data.notes.FakeNoteRegistryRepository
import com.eskerra.go.data.notes.FakeNoteWriteRepository
import com.eskerra.go.data.notes.NoteRegistryCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class NoteEditorAutosaveTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val dispatcher = StandardTestDispatcher()
    private val noteId = NoteId("Inbox/First.md")
    private val writes = FakeNoteWriteRepository()
    private val drafts = MemoryDraftStore()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun leaving_savesAChangedNote() = runTest(dispatcher) {
        val viewModel = opened()
        viewModel.updateDraft("First\n\nEdited")

        viewModel.saveOnLeave()
        advanceUntilIdle()

        assertEquals(1, writes.writeCount)
        assertNull(drafts.stored["editor:Inbox/First.md"])
    }

    @Test
    fun leaving_doesNotRewriteWhatWasTypedAndUndone() = runTest(dispatcher) {
        val viewModel = opened()
        val original = (viewModel.uiState.value as NoteEditorUiState.Content).draftMarkdown
        viewModel.updateDraft("$original x")
        viewModel.updateDraft(original)

        viewModel.saveOnLeave()
        advanceUntilIdle()

        assertEquals(0, writes.writeCount)
    }

    @Test
    fun leaving_neverReplacesANewerVersion() = runTest(dispatcher) {
        val viewModel = opened()
        viewModel.updateDraft("First\n\nEdited")
        writes.onDisk = "# First\n\nChanged on another device"

        viewModel.saveOnLeave()
        advanceUntilIdle()

        assertEquals(0, writes.writeCount)
        assertEquals("First\n\nEdited", drafts.stored.values.single().text)
        val state = viewModel.uiState.value as NoteEditorUiState.Content
        assertEquals(NoteEditorViewModel.CHANGED_ON_DISK_MESSAGE, state.errorMessage)
    }

    @Test
    fun anOutdatedDraft_isShownButNotSavedByItself() = runTest(dispatcher) {
        drafts.stored["editor:Inbox/First.md"] = Draft("# Older", "First\n\nTyped earlier")

        val viewModel = opened()
        viewModel.saveOnLeave()
        advanceUntilIdle()

        assertEquals(0, writes.writeCount)
        val state = viewModel.uiState.value as NoteEditorUiState.Content
        assertEquals("First\n\nTyped earlier", state.draftMarkdown)
        assertEquals(NoteEditorViewModel.OUTDATED_DRAFT_MESSAGE, state.errorMessage)
    }

    @Test
    fun discarding_dropsTheTextAndTheDraft_withoutWriting() = runTest(dispatcher) {
        drafts.stored["editor:Inbox/First.md"] = Draft("# Older", "First\n\nTyped earlier")
        val viewModel = opened()

        viewModel.discard()
        advanceUntilIdle()
        viewModel.saveOnLeave()
        advanceUntilIdle()

        assertEquals(0, writes.writeCount)
        assertNull(drafts.stored["editor:Inbox/First.md"])
        assertFalse((viewModel.uiState.value as NoteEditorUiState.Content).hasUnsavedText)
        viewModel.discardedEvents.first()
    }

    @Test
    fun onlyRealChanges_countAsUnsaved() = runTest(dispatcher) {
        val viewModel = opened()
        fun content() = viewModel.uiState.value as NoteEditorUiState.Content
        val original = content().draftMarkdown

        assertFalse(content().hasUnsavedText)
        viewModel.updateDraft("$original x")
        assertTrue(content().hasUnsavedText)
        viewModel.updateDraft(original)
        assertFalse(content().hasUnsavedText)
    }

    private fun TestScope.opened(): NoteEditorViewModel {
        val registry = FakeNoteRegistryRepository.withInboxNotes(
            NoteSummary(noteId, "First", "", isInbox = true)
        )
        val content = FakeNoteContentRepository.withContent(noteId, "# First")
        val viewModel = NoteEditorViewModel(
            config = WorkspaceConfig("Test", "workspaces/main", null, "main", 1L),
            filesDir = temp.newFolder(),
            noteId = noteId,
            loadEditableNote = LoadEditableNote(NoteRegistryCache(registry), content),
            saveNote = SaveNote(writes, NoteRegistryCache(registry)),
            loadGitStatusSummary = LoadGitStatusSummary(JGitWorkspaceRepository(), dispatcher)
        )
        viewModel.useDrafts(drafts)
        advanceUntilIdle()
        return viewModel
    }

    private class MemoryDraftStore : DraftStore {
        val stored = mutableMapOf<String, Draft>()
        override suspend fun read(key: String): Draft? = stored[key]
        override suspend fun write(key: String, draft: Draft) {
            stored[key] = draft
        }
        override suspend fun clear(key: String) {
            stored.remove(key)
        }
    }
}
