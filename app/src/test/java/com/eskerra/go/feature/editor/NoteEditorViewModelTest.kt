package com.eskerra.go.feature.editor

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.WorkspaceGitStatusRepository
import com.eskerra.go.core.usecase.LoadEditableNote
import com.eskerra.go.core.usecase.LoadGitStatusSummary
import com.eskerra.go.core.usecase.SaveNote
import com.eskerra.go.data.git.JGitWorkspaceRepository
import com.eskerra.go.data.notes.FakeNoteContentRepository
import com.eskerra.go.data.notes.FakeNoteRegistryRepository
import com.eskerra.go.data.notes.FakeNoteWriteRepository
import com.eskerra.go.data.notes.NoteRegistryCache
import com.eskerra.go.data.workspace.WorkspacePaths
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NoteEditorViewModelTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val config = WorkspaceConfig(
        name = "My Notes",
        relativePath = WorkspacePaths.DEFAULT_RELATIVE_PATH,
        remoteUri = null,
        branch = "master",
        setupCompletedAtEpochMs = 1_700_000_000_000L
    )

    @Before
    fun setUpMainDispatcher() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDownMainDispatcher() {
        Dispatchers.resetMain()
    }

    @Test
    fun startsInLoading() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)

        val noteId = NoteId("Inbox/First.md")
        val registry = FakeNoteRegistryRepository.withInboxNotes(summary(noteId, "First"))
        val content = FakeNoteContentRepository.withContent(noteId, "# First")
        content.setLoadDelayMs(1_000L)
        val viewModel = editorViewModel(noteId, registry, content)

        assertEquals(NoteEditorUiState.Loading, viewModel.uiState.value)
    }

    @Test
    fun displaysLoadedContentWithGitStatus() = runTest {
        val noteId = NoteId("Inbox/First.md")
        val registry = FakeNoteRegistryRepository.withInboxNotes(summary(noteId, "First"))
        val content = FakeNoteContentRepository.withContent(noteId, "# First\n\nBody")
        val viewModel = editorViewModel(noteId, registry, content)

        val state = viewModel.uiState.value as NoteEditorUiState.Content
        assertEquals("First\n\nBody", state.draftMarkdown)
        assertFalse(state.isDirty)
    }

    @Test
    fun updatesDraftAndDirtyFlag() = runTest {
        val noteId = NoteId("Inbox/First.md")
        val registry = FakeNoteRegistryRepository.withInboxNotes(summary(noteId, "First"))
        val content = FakeNoteContentRepository.withContent(noteId, "# First")
        val viewModel = editorViewModel(noteId, registry, content)

        viewModel.updateDraft("First\n\nEdited")

        val state = viewModel.uiState.value as NoteEditorUiState.Content
        assertEquals("First\n\nEdited", state.draftMarkdown)
        assertTrue(state.isDirty)
    }

    @Test
    fun afterASaveNothingChangesUntilTheEditorCloses() = runTest {
        val noteId = NoteId("Inbox/First.md")
        val registry = FakeNoteRegistryRepository.withInboxNotes(summary(noteId, "First"))
        val content = FakeNoteContentRepository.withContent(noteId, "# First")
        val writeRepository = FakeNoteWriteRepository()
        val viewModel = editorViewModel(noteId, registry, content, writeRepository)

        viewModel.updateDraft("First\n\nSaved body")
        val typed = viewModel.uiState.value as NoteEditorUiState.Content
        viewModel.save()
        advanceUntilIdle()

        assertEquals("# First\n\nSaved body", writeRepository.writtenPaths.single().second)
        assertEquals(typed.copy(isSaving = true), viewModel.uiState.value)
    }

    @Test
    fun theSavedTextIsWarmBeforeTheEditorCloses() = runTest {
        val noteId = NoteId("Inbox/First.md")
        val registry = FakeNoteRegistryRepository.withInboxNotes(summary(noteId, "First"))
        val content = FakeNoteContentRepository.withContent(noteId, "# First")
        val steps = mutableListOf<String>()
        val viewModel = NoteEditorViewModel(
            config = config,
            filesDir = temp.newFolder("files"),
            noteId = noteId,
            loadEditableNote = LoadEditableNote(NoteRegistryCache(registry), content),
            saveNote = SaveNote(FakeNoteWriteRepository(), NoteRegistryCache(registry)),
            loadGitStatusSummary = loadGitStatusSummary()
        )
        val collectJob = launch { viewModel.noteSavedEvents.collect { steps += "close" } }

        viewModel.updateDraft("First\n\nSaved body")
        viewModel.save(beforeClosing = { steps += "warm" })
        advanceUntilIdle()

        assertEquals(listOf("warm", "close"), steps)
        collectJob.cancel()
    }

    @Test
    fun saveEmitsNoteSavedEventOnce() = runTest {
        val noteId = NoteId("Inbox/First.md")
        val registry = FakeNoteRegistryRepository.withInboxNotes(summary(noteId, "First"))
        val content = FakeNoteContentRepository.withContent(noteId, "# First")
        val viewModel = editorViewModel(noteId, registry, content)
        val events = mutableListOf<Unit>()
        val collectJob = launch { viewModel.noteSavedEvents.collect { events.add(Unit) } }

        viewModel.updateDraft("First\n\nSaved body")
        viewModel.save()
        advanceUntilIdle()

        assertEquals(1, events.size)
        collectJob.cancel()
    }

    @Test
    fun failedSaveDoesNotEmitNoteSavedEvent() = runTest {
        val noteId = NoteId("Inbox/First.md")
        val registry = FakeNoteRegistryRepository.withInboxNotes(summary(noteId, "First"))
        val content = FakeNoteContentRepository.withContent(noteId, "# First")
        val writeRepository = FakeNoteWriteRepository.failing(
            com.eskerra.go.core.model.NoteWriteError.WriteFailed("disk")
        )
        val saveNote = SaveNote(
            writeRepository = writeRepository,
            registryCache = NoteRegistryCache(registry)
        )
        val viewModel = NoteEditorViewModel(
            config = config,
            filesDir = temp.newFolder("files"),
            noteId = noteId,
            loadEditableNote = LoadEditableNote(NoteRegistryCache(registry), content),
            saveNote = saveNote,
            loadGitStatusSummary = loadGitStatusSummary()
        )
        val events = mutableListOf<Unit>()
        val collectJob = launch { viewModel.noteSavedEvents.collect { events.add(Unit) } }

        viewModel.updateDraft("First\n\nDraft kept")
        viewModel.save()
        advanceUntilIdle()

        assertTrue(events.isEmpty())
        collectJob.cancel()
    }

    @Test
    fun failedSaveKeepsDraft() = runTest {
        val noteId = NoteId("Inbox/First.md")
        val registry = FakeNoteRegistryRepository.withInboxNotes(summary(noteId, "First"))
        val content = FakeNoteContentRepository.withContent(noteId, "# First")
        val writeRepository = FakeNoteWriteRepository.failing(
            com.eskerra.go.core.model.NoteWriteError.WriteFailed("disk")
        )
        val saveNote = SaveNote(
            writeRepository = writeRepository,
            registryCache = NoteRegistryCache(registry)
        )
        val viewModel = NoteEditorViewModel(
            config = config,
            filesDir = temp.newFolder("files"),
            noteId = noteId,
            loadEditableNote = LoadEditableNote(NoteRegistryCache(registry), content),
            saveNote = saveNote,
            loadGitStatusSummary = loadGitStatusSummary()
        )

        viewModel.updateDraft("First\n\nDraft kept")
        viewModel.save()
        advanceUntilIdle()

        val state = viewModel.uiState.value as NoteEditorUiState.Content
        assertEquals("First\n\nDraft kept", state.draftMarkdown)
        assertTrue(state.isDirty)
        assertEquals(NoteEditorViewModel.SAVE_ERROR_MESSAGE, state.errorMessage)
    }

    @Test
    fun aNoteOutsideTheInboxIsEditedAsMarkdown() = runTest {
        val noteId = NoteId("Projects/Plan.md")
        val registry = FakeNoteRegistryRepository.withInboxNotes(
            NoteSummary(noteId, "Plan", "", isInbox = false)
        )
        val content = FakeNoteContentRepository.withContent(noteId, "# Plan")
        val viewModel = editorViewModel(noteId, registry, content)

        viewModel.updateDraft("# Plan\n\nMore")

        val state = viewModel.uiState.value as NoteEditorUiState.Content
        assertEquals("# Plan\n\nMore", state.draftMarkdown)
        assertTrue(state.hasUnsavedText)
    }

    @Test
    fun gitStatusFailureDoesNotBlockEditorLoad() = runTest {
        val filesDir = temp.newFolder("files")
        val workspaceDir = File(filesDir, WorkspacePaths.DEFAULT_RELATIVE_PATH)
        workspaceDir.mkdirs()
        JGitWorkspaceRepository().initOrOpen(workspaceDir).getOrThrow()

        val noteId = NoteId("Inbox/First.md")
        val registry = FakeNoteRegistryRepository.withInboxNotes(summary(noteId, "First"))
        val content = FakeNoteContentRepository.withContent(noteId, "# First")
        val gitRepository = com.eskerra.go.data.git.StatusFailingGitRepository()
        val viewModel = NoteEditorViewModel(
            config = config,
            filesDir = filesDir,
            noteId = noteId,
            loadEditableNote = LoadEditableNote(NoteRegistryCache(registry), content),
            saveNote = SaveNote(
                writeRepository = FakeNoteWriteRepository(),
                registryCache = NoteRegistryCache(registry)
            ),
            loadGitStatusSummary = loadGitStatusSummary(gitRepository)
        )

        val state = viewModel.uiState.value as NoteEditorUiState.Content
        assertEquals("First", state.draftMarkdown)
        assertEquals(
            com.eskerra.go.core.model.GitStatusSummary.State.Error,
            state.gitStatus?.state
        )
        assertEquals("Git status unavailable", state.gitStatus?.formatLabel())
    }

    @Test
    fun noteIsEditableWhileGitStatusIsStillLoading() = runTest {
        val noteId = NoteId("Inbox/First.md")
        val registry = FakeNoteRegistryRepository.withInboxNotes(summary(noteId, "First"))
        val content = FakeNoteContentRepository.withContent(noteId, "# First")
        val viewModel = NoteEditorViewModel(
            config = config,
            filesDir = temp.newFolder("files"),
            noteId = noteId,
            loadEditableNote = LoadEditableNote(NoteRegistryCache(registry), content),
            saveNote = SaveNote(
                writeRepository = FakeNoteWriteRepository(),
                registryCache = NoteRegistryCache(registry)
            ),
            loadGitStatusSummary = LoadGitStatusSummary(
                JGitWorkspaceRepository(),
                StandardTestDispatcher(testScheduler)
            )
        )

        assertNull((viewModel.uiState.value as NoteEditorUiState.Content).gitStatus)
        viewModel.updateDraft("First\n\nTyped early")
        advanceUntilIdle()

        val state = viewModel.uiState.value as NoteEditorUiState.Content
        assertNotNull(state.gitStatus)
        assertEquals("First\n\nTyped early", state.draftMarkdown)
        assertTrue(state.isDirty)
    }

    @Test
    fun saveFinishesWithoutGitStatusAndDropsTheOneFromBeforeIt() = runTest {
        val noteId = NoteId("Inbox/First.md")
        val registry = FakeNoteRegistryRepository.withInboxNotes(summary(noteId, "First"))
        val content = FakeNoteContentRepository.withContent(noteId, "# First")
        val viewModel = NoteEditorViewModel(
            config = config,
            filesDir = temp.newFolder("files"),
            noteId = noteId,
            loadEditableNote = LoadEditableNote(NoteRegistryCache(registry), content),
            saveNote = SaveNote(FakeNoteWriteRepository(), NoteRegistryCache(registry)),
            loadGitStatusSummary = LoadGitStatusSummary(
                JGitWorkspaceRepository(),
                StandardTestDispatcher(testScheduler)
            )
        )

        viewModel.updateDraft("First\n\nSaved body")
        viewModel.save()
        val saved = viewModel.uiState.value as NoteEditorUiState.Content
        advanceUntilIdle()

        assertEquals(saved, viewModel.uiState.value)
        assertNull(saved.gitStatus)
    }

    @Test
    fun notFoundStateWhenRegistryMissesNote() = runTest {
        val noteId = NoteId("Inbox/Missing.md")
        val viewModel = editorViewModel(
            noteId,
            FakeNoteRegistryRepository(),
            FakeNoteContentRepository.withContent(noteId, "# Missing")
        )

        assertEquals(NoteEditorUiState.NotFound, viewModel.uiState.value)
    }

    private fun editorViewModel(
        noteId: NoteId,
        registry: FakeNoteRegistryRepository,
        content: FakeNoteContentRepository,
        writeRepository: FakeNoteWriteRepository = FakeNoteWriteRepository()
    ): NoteEditorViewModel = NoteEditorViewModel(
        config = config,
        filesDir = temp.newFolder("files"),
        noteId = noteId,
        loadEditableNote = LoadEditableNote(NoteRegistryCache(registry), content),
        saveNote = SaveNote(
            writeRepository = writeRepository,
            registryCache = NoteRegistryCache(registry)
        ),
        loadGitStatusSummary = loadGitStatusSummary()
    )

    private fun loadGitStatusSummary(
        gitRepository: WorkspaceGitStatusRepository = JGitWorkspaceRepository()
    ): LoadGitStatusSummary = LoadGitStatusSummary(gitRepository, Dispatchers.Main)

    private fun summary(id: NoteId, title: String): NoteSummary =
        NoteSummary(id = id, title = title, snippet = "", isInbox = true)
}
