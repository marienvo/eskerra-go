package com.eskerra.go.feature.todayhub

import com.eskerra.go.core.model.NoteContent
import com.eskerra.go.core.model.NoteContentError
import com.eskerra.go.core.model.NoteContentException
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NotePath
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.ActiveTodayHubStore
import com.eskerra.go.core.repository.NoteContentRepository
import com.eskerra.go.core.todayhub.WeekRowTarget
import com.eskerra.go.core.usecase.LoadTodayHub
import com.eskerra.go.core.usecase.LoadTodayHubRow
import com.eskerra.go.data.notes.FakeNoteRegistryRepository
import com.eskerra.go.data.notes.FakeNoteRegistrySnapshotStore
import com.eskerra.go.data.notes.NoteRegistryCache
import com.eskerra.go.data.todayhub.FakeTodayHubSnapshotStore
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class TodayHubOpenWeekTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val config = WorkspaceConfig("vault", "vault", null, "main", 1)
    private val home = NoteId("Home/Today.md")
    private val work = NoteId("Work/Today.md")
    private var day = LocalDate(2026, 11, 2)
    private var suffix = ""
    private val snapshots = FakeTodayHubSnapshotStore()

    @Before
    fun setUpMainDispatcher() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDownMainDispatcher() = Dispatchers.resetMain()

    @Test
    fun openingAWeekOfTheShownHubSelectsIt() = runTest {
        val vm = loaded()

        vm.openWeek(WeekRowTarget(home, OLD), null)
        advanceUntilIdle()

        assertShown(vm, home, OLD)
        assertEquals(WeekRowTarget(home, OLD), vm.weekReveal.value?.target)
    }

    @Test
    fun openingAWeekOfAnotherHubSwitches() = runTest {
        val vm = loaded()

        vm.openWeek(WeekRowTarget(work, OLD), null)
        advanceUntilIdle()

        assertShown(vm, work, OLD)
    }

    @Test
    fun weekOpenedBeforeTheDeferredRefreshWins() = runTest {
        val vm = viewModel()

        vm.openWeek(WeekRowTarget(work, OLD), null)
        vm.startDeferredRefresh()
        advanceUntilIdle()

        assertShown(vm, work, OLD)
    }

    @Test
    fun openedWeekSurvivesAReload() = runTest {
        val vm = loaded()
        vm.openWeek(WeekRowTarget(home, OLD), null)
        advanceUntilIdle()

        vm.retry()
        advanceUntilIdle()

        assertShown(vm, home, OLD)
    }

    @Test
    fun resetAndHubSwitchForgetThePick() = runTest {
        val vm = loaded()
        vm.openWeek(WeekRowTarget(home, OLD), null)
        advanceUntilIdle()

        vm.resetToCurrentWeek()
        vm.retry()
        advanceUntilIdle()
        assertShown(vm, home, CURRENT)

        vm.openWeek(WeekRowTarget(home, OLD), null)
        vm.selectHub(work)
        advanceUntilIdle()
        vm.selectHub(home)
        advanceUntilIdle()

        assertShown(vm, home, CURRENT)
        assertNull(vm.weekReveal.value)
    }

    @Test
    fun newDayReturnsToTheCurrentWeek() = runTest {
        val vm = loaded()
        vm.openWeek(WeekRowTarget(home, OLD), null)
        advanceUntilIdle()

        day = LocalDate(2026, 11, 3)
        vm.refreshOnDayChange()
        advanceUntilIdle()

        assertShown(vm, home, CURRENT)
    }

    @Test
    fun weekWithoutAFileShowsEmptyAndStaysOutOfTheSnapshot() = runTest {
        val vm = loaded()

        vm.openWeek(WeekRowTarget(home, MISSING), null)
        advanceUntilIdle()

        val state = assertShown(vm, home, MISSING)
        assertTrue(state.row?.columns.orEmpty().all { it.isBlank() })
        assertEquals(CURRENT, snapshots.read(config, temp.root)?.selectedWeekStem)
    }

    @Test
    fun reloadingShowsTheSavedTextOfTheSameWeek() = runTest {
        val vm = loaded()
        vm.openWeek(WeekRowTarget(home, OLD), null)
        advanceUntilIdle()

        suffix = " edited"
        vm.reloadWeek()

        assertEquals("Home/$OLD.md edited", assertShown(vm, home, OLD).row?.columns?.first())
    }

    @Test
    fun handledRevealIsGone() = runTest {
        val vm = loaded()
        vm.openWeek(WeekRowTarget(home, OLD), null)
        val reveal = vm.weekReveal.value
        assertNotNull(reveal)

        vm.onWeekRevealed(reveal!!.requestId)

        assertNull(vm.weekReveal.value)
    }

    private fun assertShown(
        vm: TodayHubViewModel,
        hub: NoteId,
        stem: String
    ): TodayHubUiState.Content {
        val state = vm.uiState.value as TodayHubUiState.Content
        assertEquals(hub, state.activeHubId)
        assertEquals(stem, state.selectedWeekStem)
        return state
    }

    private fun kotlinx.coroutines.test.TestScope.loaded(): TodayHubViewModel = viewModel().also {
        it.startDeferredRefresh()
        advanceUntilIdle()
    }

    private fun viewModel(): TodayHubViewModel {
        val notes = FakeNoteRegistryRepository(
            result = Result.success(
                NoteRegistry.fromNotes(
                    listOf(home, work, NoteId("Home/$OLD.md"), NoteId("Work/$OLD.md")).map {
                        NoteSummary(it, it.value.substringBefore('/'), "", false)
                    }
                )
            )
        )
        val filesDir = temp.newFolder()
        File(filesDir, config.relativePath).mkdirs()
        val content = object : NoteContentRepository {
            override suspend fun load(
                config: WorkspaceConfig,
                filesDir: File,
                noteId: NoteId
            ): Result<NoteContent> = if (MISSING in noteId.value) {
                Result.failure(NoteContentException(NoteContentError.NotFound))
            } else {
                Result.success(
                    NoteContent(
                        noteId,
                        NotePath.fromRelativePath(noteId.value).getOrThrow(),
                        noteId.value + suffix
                    )
                )
            }
        }
        return TodayHubViewModel(
            config = config,
            filesDir = filesDir,
            loadTodayHub = LoadTodayHub(
                NoteRegistryCache(notes, FakeNoteRegistrySnapshotStore()),
                content,
                fakeNoteflowRepository(notes),
                today = { day }
            ),
            loadTodayHubRow = LoadTodayHubRow(content),
            activeTodayHubStore = object : ActiveTodayHubStore {
                override suspend fun read(): String? = null
                override suspend fun save(noteId: String) = Unit
            },
            todayHubSnapshotStore = snapshots,
            today = { day }
        )
    }

    private companion object {
        const val CURRENT = "2026-11-02"
        const val OLD = "2026-10-05"
        const val MISSING = "2026-09-07"
    }
}
