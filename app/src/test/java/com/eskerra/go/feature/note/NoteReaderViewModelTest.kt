package com.eskerra.go.feature.note

import com.eskerra.go.core.markdown.PreparedMarkdown
import com.eskerra.go.core.model.NoteContent
import com.eskerra.go.core.model.NoteContentError
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteIndexError
import com.eskerra.go.core.model.NotePath
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.NoteContentRepository
import com.eskerra.go.core.usecase.LoadNoteForReading
import com.eskerra.go.data.notes.FakeNoteContentRepository
import com.eskerra.go.data.notes.FakeNoteRegistryRepository
import com.eskerra.go.data.notes.NoteRegistryCache
import com.eskerra.go.data.notes.ParsedMarkdownCache
import com.eskerra.go.data.workspace.WorkspacePaths
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NoteReaderViewModelTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val config = WorkspaceConfig(
        name = "My Notes",
        relativePath = WorkspacePaths.DEFAULT_RELATIVE_PATH,
        remoteUri = null,
        branch = "master",
        setupCompletedAtEpochMs = 1_700_000_000_000L
    )

    // A real markdown parse dispatches to Dispatchers.Default internally; these tests assert
    // synchronous state right after construction, so `prepare` here stays trivial and on the
    // calling thread — the async-preparation behavior itself is covered by ParsedMarkdownCacheTest.
    private fun instantParsedMarkdownCache() = ParsedMarkdownCache(
        prepare = { PreparedMarkdown(emptyList()) }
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
        val viewModel = NoteReaderViewModel(
            config = config,
            filesDir = temp.newFolder("files"),
            noteId = noteId,
            loadNoteForReading = LoadNoteForReading(NoteRegistryCache(registry), content),
            parsedMarkdownCache = instantParsedMarkdownCache()
        )

        assertEquals(NoteReaderUiState.Loading, viewModel.uiState.value)
    }

    @Test
    fun aWarmNoteIsThereAtOnce_andLoadingThenCorrectsIt() = runTest {
        val noteId = NoteId("Inbox/First.md")
        val registryCache = NoteRegistryCache(
            FakeNoteRegistryRepository.withInboxNotes(summary(noteId, "First"))
        )
        val filesDir = temp.newFolder("files")
        registryCache.refresh(config, filesDir)
        val parsed = instantParsedMarkdownCache().also { it.warm("Old") }
        val stale = object : NoteContentRepository {
            override suspend fun load(
                config: WorkspaceConfig,
                filesDir: File,
                noteId: NoteId
            ): Result<NoteContent> {
                delay(1_000L)
                return Result.success(contentOf("New"))
            }

            override fun peek(config: WorkspaceConfig, noteId: NoteId) = contentOf("Old")

            private fun contentOf(text: String) = NoteContent(noteId, NotePath(noteId.value), text)
        }
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))

        val viewModel = NoteReaderViewModel(
            config = config,
            filesDir = filesDir,
            noteId = noteId,
            loadNoteForReading = LoadNoteForReading(registryCache, stale),
            parsedMarkdownCache = parsed
        )

        fun shown() = (viewModel.uiState.value as NoteReaderUiState.Content).bodyMarkdown
        assertEquals("Old", shown())
        advanceUntilIdle()
        assertEquals("New", shown())
    }

    @Test
    fun successStateContainsTitlePathAndRegistry() = runTest {
        val noteId = NoteId("Inbox/First.md")
        val secondId = NoteId("Second.md")
        val registry = FakeNoteRegistryRepository.withInboxNotes(
            summary(noteId, "First"),
            summary(secondId, "Second")
        )
        val content = FakeNoteContentRepository.withContent(noteId, "Hello [[Second]].")
        val viewModel = NoteReaderViewModel(
            config = config,
            filesDir = temp.newFolder("files"),
            noteId = noteId,
            loadNoteForReading = LoadNoteForReading(NoteRegistryCache(registry), content),
            parsedMarkdownCache = instantParsedMarkdownCache()
        )

        val state = viewModel.uiState.value as NoteReaderUiState.Content
        assertEquals("First", state.title)
        assertEquals(noteId, state.noteId)
        assertEquals("Inbox/First.md", state.path)
        assertEquals("Hello [[Second]].", state.document.content.markdown)
        assertTrue(state.document.registry.notes.any { it.id == secondId })
        // Title and body are published together: preparedBody is already available on this first
        // state, never arriving on a later recomposition.
        assertEquals(PreparedMarkdown(emptyList()), state.preparedBody)
    }

    @Test
    fun notFoundStateWhenRegistryMissesNote() = runTest {
        val noteId = NoteId("Inbox/Missing.md")
        val registry = FakeNoteRegistryRepository()
        val content = FakeNoteContentRepository.withContent(noteId, "# Missing")
        val viewModel = NoteReaderViewModel(
            config = config,
            filesDir = temp.newFolder("files"),
            noteId = noteId,
            loadNoteForReading = LoadNoteForReading(NoteRegistryCache(registry), content),
            parsedMarkdownCache = instantParsedMarkdownCache()
        )

        assertEquals(NoteReaderUiState.NotFound, viewModel.uiState.value)
    }

    @Test
    fun errorStateWhenContentReadFails() = runTest {
        val noteId = NoteId("Inbox/First.md")
        val registry = FakeNoteRegistryRepository.withInboxNotes(summary(noteId, "First"))
        val content = FakeNoteContentRepository.failing(NoteContentError.ReadFailed("disk"))
        val viewModel = NoteReaderViewModel(
            config = config,
            filesDir = temp.newFolder("files"),
            noteId = noteId,
            loadNoteForReading = LoadNoteForReading(NoteRegistryCache(registry), content),
            parsedMarkdownCache = instantParsedMarkdownCache()
        )

        assertEquals(
            NoteReaderUiState.Error(NoteReaderViewModel.READ_ERROR_MESSAGE),
            viewModel.uiState.value
        )
    }

    @Test
    fun invalidNoteIdStateForBlankPath() = runTest {
        val viewModel = NoteReaderViewModel(
            config = config,
            filesDir = temp.newFolder("files"),
            noteId = NoteId(""),
            loadNoteForReading = LoadNoteForReading(
                NoteRegistryCache(FakeNoteRegistryRepository()),
                FakeNoteContentRepository()
            ),
            parsedMarkdownCache = instantParsedMarkdownCache()
        )

        assertEquals(NoteReaderUiState.InvalidNoteId, viewModel.uiState.value)
    }

    @Test
    fun workspaceMissingMapsToSafeMessage() = runTest {
        val noteId = NoteId("Inbox/First.md")
        val registry = FakeNoteRegistryRepository.failing(
            NoteIndexError.WorkspaceMissing(null)
        )
        val viewModel = NoteReaderViewModel(
            config = config,
            filesDir = temp.newFolder("files"),
            noteId = noteId,
            loadNoteForReading = LoadNoteForReading(
                NoteRegistryCache(registry),
                FakeNoteContentRepository()
            ),
            parsedMarkdownCache = instantParsedMarkdownCache()
        )

        assertEquals(
            NoteReaderUiState.Error(NoteReaderViewModel.WORKSPACE_MISSING_MESSAGE),
            viewModel.uiState.value
        )
    }

    @Test
    fun retryReloadsAfterFailure() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)

        val noteId = NoteId("Inbox/First.md")
        val registry = FakeNoteRegistryRepository.withInboxNotes(summary(noteId, "First"))
        val content = FakeNoteContentRepository.failing(NoteContentError.ReadFailed("disk"))
        val viewModel = NoteReaderViewModel(
            config = config,
            filesDir = temp.newFolder("files"),
            noteId = noteId,
            loadNoteForReading = LoadNoteForReading(NoteRegistryCache(registry), content),
            parsedMarkdownCache = instantParsedMarkdownCache()
        )
        dispatcher.scheduler.runCurrent()
        assertEquals(
            NoteReaderUiState.Error(NoteReaderViewModel.READ_ERROR_MESSAGE),
            viewModel.uiState.value
        )

        content.setResult(
            Result.success(
                com.eskerra.go.core.model.NoteContent(
                    noteId,
                    com.eskerra.go.core.model.NotePath.fromRelativePath(noteId.value).getOrThrow(),
                    "# First"
                )
            )
        )
        viewModel.retry()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value is NoteReaderUiState.Content)
    }

    @Test
    fun retryReloadsUpdatedNoteContent() = runTest {
        val noteId = NoteId("Inbox/First.md")
        val registry = FakeNoteRegistryRepository.withInboxNotes(summary(noteId, "First"))
        val content = FakeNoteContentRepository.withContent(noteId, "# Original")
        val viewModel = NoteReaderViewModel(
            config = config,
            filesDir = temp.newFolder("files"),
            noteId = noteId,
            loadNoteForReading = LoadNoteForReading(NoteRegistryCache(registry), content),
            parsedMarkdownCache = instantParsedMarkdownCache()
        )

        val original = viewModel.uiState.value as NoteReaderUiState.Content
        assertEquals("# Original", original.document.content.markdown)

        content.setResult(
            Result.success(
                com.eskerra.go.core.model.NoteContent(
                    noteId,
                    com.eskerra.go.core.model.NotePath.fromRelativePath(noteId.value).getOrThrow(),
                    "# Updated after save"
                )
            )
        )
        viewModel.retry()
        advanceUntilIdle()

        val refreshed = viewModel.uiState.value as NoteReaderUiState.Content
        assertEquals("# Updated after save", refreshed.document.content.markdown)
    }

    @Test
    fun refreshNeverEmptiesTheScreen() = runTest {
        val noteId = NoteId("Inbox/First.md")
        val registry = FakeNoteRegistryRepository.withInboxNotes(summary(noteId, "First"))
        val content = FakeNoteContentRepository.withContent(noteId, "# Original")
        val viewModel = NoteReaderViewModel(
            config = config,
            filesDir = temp.newFolder("files"),
            noteId = noteId,
            loadNoteForReading = LoadNoteForReading(NoteRegistryCache(registry), content),
            parsedMarkdownCache = instantParsedMarkdownCache()
        )
        val original = viewModel.uiState.value
        content.setLoadDelayMs(1_000L)

        viewModel.refresh()

        assertEquals(original, viewModel.uiState.value)
    }

    private fun summary(id: NoteId, title: String): NoteSummary =
        NoteSummary(id = id, title = title, snippet = "", isInbox = true)
}
