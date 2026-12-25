package com.eskerra.go.feature.todayhub

import com.eskerra.go.core.markdown.PreparedMarkdown
import com.eskerra.go.core.markdown.PreparedSegment
import com.eskerra.go.core.model.NoteContent
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NotePath
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.ActiveTodayHubStore
import com.eskerra.go.core.repository.NoteContentRepository
import com.eskerra.go.core.repository.ParsedMarkdownCachePort
import com.eskerra.go.core.usecase.LoadTodayHub
import com.eskerra.go.core.usecase.LoadTodayHubRow
import com.eskerra.go.data.notes.FakeNoteRegistryRepository
import com.eskerra.go.data.notes.NoteRegistryCache
import com.eskerra.go.data.todayhub.FakeTodayHubSnapshotStore
import com.mikepenz.markdown.model.State
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/** Switching hubs paints from memory in one step while the vault scan is still running. */
@OptIn(ExperimentalCoroutinesApi::class)
class TodayHubSwitchTest {
    private val home = NoteId("Home/Today.md")
    private val work = NoteId("Work/Today.md")
    private var rowReadMs = ROW_READ_MS

    /** Forgets everything at once, as the real cache may after many notes were opened. */
    private val forgetfulCache = object : ParsedMarkdownCachePort {
        override fun peek(markdown: String): PreparedMarkdown? = null
        override suspend fun warm(markdown: String) = Unit
        override suspend fun get(markdown: String) = PreparedMarkdown(
            listOf(PreparedSegment.Markdown(State.Loading()))
        )
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun switchPublishesHubAndRowTogetherBeforeTheScanEnds() = runTest {
        val vm = loadedViewModel()
        val seen = mutableListOf<TodayHubUiState>()
        val collector = launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect { seen += it }
        }
        seen.clear()

        vm.selectHub(work)
        advanceTimeBy(ROW_READ_MS * 5)

        val shown = seen.single() as TodayHubUiState.Content
        assertEquals(work, shown.activeHubId)
        assertEquals("Work/$THIS_WEEK.md", shown.row?.columns?.first())

        advanceUntilIdle()
        assertEquals("The unchanged reload must not publish again", 1, seen.size)
        collector.cancel()
    }

    @Test
    fun weekSteppedToDuringTheScanSurvivesIt() = runTest {
        val vm = loadedViewModel()
        vm.selectHub(work)
        advanceTimeBy(ROW_READ_MS * 5)

        vm.previousWeek()
        advanceUntilIdle()

        val state = vm.uiState.value as TodayHubUiState.Content
        assertEquals(LAST_WEEK, state.selectedWeekStem)
        assertEquals("Work/$LAST_WEEK.md", state.row?.columns?.first())
    }

    @Test
    fun weekStepKeepsTheOldWeekUntilTheNewOneIsComplete() = runTest {
        val vm = loadedViewModel()
        val seen = mutableListOf<TodayHubUiState>()
        val collector = launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.uiState.collect { seen += it }
        }
        seen.clear()

        vm.previousWeek()
        advanceUntilIdle()

        val shown = seen.single() as TodayHubUiState.Content
        assertEquals(LAST_WEEK, shown.selectedWeekStem)
        assertEquals("Home/$LAST_WEEK.md", shown.row?.columns?.first())
        collector.cancel()
    }

    @Test
    fun slowWeekStepShowsTheNewWeekWithASpinner() = runTest {
        val vm = loadedViewModel()
        rowReadMs = TodayHubViewModel.ROW_NAV_LOADING_DELAY_MS * 2

        vm.previousWeek()
        advanceTimeBy(TodayHubViewModel.ROW_NAV_LOADING_DELAY_MS + 1)

        val waiting = vm.uiState.value as TodayHubUiState.Content
        assertEquals(LAST_WEEK, waiting.selectedWeekStem)
        assertEquals(true, waiting.rowLoading)
        assertEquals("The old week's text must not stand under the new date", null, waiting.row)

        advanceUntilIdle()
        val done = vm.uiState.value as TodayHubUiState.Content
        assertEquals(false, done.rowLoading)
        assertEquals("Home/$LAST_WEEK.md", done.row?.columns?.first())
    }

    @Test
    fun hubCarriesItsTextSoTheSharedCacheMayForgetIt() = runTest {
        val vm = loadedViewModel()
        vm.selectHub(work)
        advanceUntilIdle()

        val state = vm.uiState.value as TodayHubUiState.Content
        assertEquals(state.row?.columns?.map { it.trim() }, state.columns.map { it.source })
        assertEquals(1, state.columns.first().blocks.size)
    }

    @Test
    fun retryDuringTheRowReadKeepsTheNewHub() = runTest {
        val vm = loadedViewModel()
        vm.selectHub(work)
        runCurrent()

        vm.retry()
        advanceUntilIdle()

        assertEquals(work, (vm.uiState.value as TodayHubUiState.Content).activeHubId)
    }

    @Test
    fun lastOfTwoQuickSwitchesWins() = runTest {
        val vm = loadedViewModel()
        vm.selectHub(work)
        advanceTimeBy(ROW_READ_MS * 5)
        vm.selectHub(home)
        advanceUntilIdle()

        assertEquals(home, (vm.uiState.value as TodayHubUiState.Content).activeHubId)
        assertEquals(home, vm.header.value?.hubId)
    }

    private fun TestScope.loadedViewModel(): TodayHubViewModel {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val paths = listOf(home.value, work.value) +
            listOf("Home", "Work").flatMap { listOf("$it/$LAST_WEEK.md", "$it/$THIS_WEEK.md") }
        val registry = FakeNoteRegistryRepository(
            result = Result.success(
                NoteRegistry.fromNotes(
                    paths.map { NoteSummary(NoteId(it), it.substringBefore('/'), "", false) }
                )
            ),
            refreshDelayMs = SCAN_MS
        )
        val content = object : NoteContentRepository {
            override suspend fun load(
                config: WorkspaceConfig,
                filesDir: File,
                noteId: NoteId
            ): Result<NoteContent> {
                delay(rowReadMs)
                val path = NotePath.fromRelativePath(noteId.value).getOrThrow()
                return Result.success(NoteContent(noteId, path, noteId.value))
            }
        }
        val today = { LocalDate(2026, 11, 4) }
        val vm = TodayHubViewModel(
            config = WorkspaceConfig("vault", "vault", null, "main", 1),
            filesDir = File("."),
            loadTodayHub = LoadTodayHub(
                NoteRegistryCache(registry),
                content,
                fakeNoteflowRepository(registry),
                today,
                forgetfulCache
            ),
            loadTodayHubRow = LoadTodayHubRow(content),
            activeTodayHubStore = object : ActiveTodayHubStore {
                override suspend fun read(): String? = null
                override suspend fun save(noteId: String) = Unit
            },
            todayHubSnapshotStore = FakeTodayHubSnapshotStore(),
            today = today
        )
        vm.startDeferredRefresh()
        advanceUntilIdle()
        assertEquals(home, (vm.uiState.value as TodayHubUiState.Content).activeHubId)
        return vm
    }

    private companion object {
        const val SCAN_MS = 1_000L
        const val ROW_READ_MS = 10L
        const val LAST_WEEK = "2026-10-26"
        const val THIS_WEEK = "2026-11-02"
    }
}
