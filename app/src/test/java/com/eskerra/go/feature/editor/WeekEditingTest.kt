package com.eskerra.go.feature.editor

import androidx.lifecycle.viewModelScope
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.usecase.LoadEditableNote
import com.eskerra.go.core.usecase.LoadGitStatusSummary
import com.eskerra.go.core.usecase.NoteEditability
import com.eskerra.go.core.usecase.SaveNote
import com.eskerra.go.data.git.JGitWorkspaceRepository
import com.eskerra.go.data.notes.FileNoteContentRepository
import com.eskerra.go.data.notes.FileNoteRegistryRepository
import com.eskerra.go.data.notes.FileNoteWriteRepository
import com.eskerra.go.data.notes.NoteRegistryCache
import com.eskerra.go.data.todayhub.FileNoteflowRepository
import com.eskerra.go.data.workspace.WorkspacePaths
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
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

/** The editor on a week of a noteflow, on real files. */
@OptIn(ExperimentalCoroutinesApi::class)
class WeekEditingTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val config =
        WorkspaceConfig("Notes", WorkspacePaths.DEFAULT_RELATIVE_PATH, null, "master", 1L)
    private val drafts = MemoryDraftStore()
    private val editability = NoteEditability(noteflows = FileNoteflowRepository())
    private val registry = NoteRegistryCache(FileNoteRegistryRepository())
    private val opened = mutableListOf<NoteEditorViewModel>()
    private lateinit var filesDir: File
    private lateinit var flow: File
    private lateinit var week: File

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        filesDir = temp.newFolder("files")
        val vault = File(filesDir, WorkspacePaths.DEFAULT_RELATIVE_PATH).apply { mkdirs() }
        JGitWorkspaceRepository().initOrOpen(vault).getOrThrow()
        flow = File(vault, "Work/.flow").apply { parentFile!!.mkdirs() }
        flow.writeText("""{"version":1,"title":"Work","settings":{"columns":["Tasks"]}}""")
        week = File(vault, "Work/2026-11-02.md")
    }

    @After
    fun tearDown() {
        runBlocking { opened.forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() } }
        Dispatchers.resetMain()
    }

    @Test
    fun oneFieldPerColumn_andOnlyTheTypedOneChanges() = runBlocking {
        week.writeText("Plan$MARK- one\n- two")
        val editor = opened()
        assertEquals(
            listOf(NoteColumn(null, "Plan"), NoteColumn("Tasks", "- one\n- two")),
            editor.content().columns()
        )

        editor.updateSection(1, "- one\n- three")
        editor.saveAndWait()

        assertEquals("Plan$MARK- one\n- three", week.readText())
    }

    @Test
    fun typingKeepsBlankLinesUntilTheSaveTrimsThem() = runBlocking {
        week.writeText("Plan${MARK}Tasks")
        val editor = opened()

        editor.updateSection(0, "Plan\n\n")
        assertEquals("Plan\n\n", editor.content().columns()[0].text)
        assertFalse("Nothing to store yet", editor.content().isDirty)
        editor.updateSection(0, "Plan\n\nMore\n")
        assertEquals("Tasks", editor.content().columns()[1].text)
        editor.saveAndWait()

        assertEquals("Plan\n\nMore${MARK}Tasks", week.readText())
    }

    @Test
    fun aTypedDelimiterDoesNotMoveTextToAnotherColumn() = runBlocking {
        week.writeText("Plan${MARK}Tasks")
        val editor = opened()

        editor.updateSection(0, "A\n\n::today-section::\n\nB")

        assertEquals(listOf("A\n\n\nB", "Tasks"), editor.content().columns().map { it.text })
    }

    @Test
    fun sectionsBeyondTheColumnsKeepTheirOwnField() = runBlocking {
        week.writeText("a${MARK}b${MARK}c")
        val editor = opened()
        assertEquals(listOf(null, "Tasks", null), editor.content().columns().map { it.header })

        editor.updateSection(0, "A")
        editor.saveAndWait()

        assertEquals("A${MARK}b${MARK}c", week.readText())
    }

    @Test
    fun aWeekWithoutAFileIsCreated_andEmptyingItRemovesTheFile() = runBlocking {
        val first = opened()
        first.updateSection(1, "- new")
        first.saveAndWait()
        assertEquals("$MARK- new", week.readText())
        assertNotNull(registered())

        val second = opened()
        second.updateSection(1, " \n")
        second.saveAndWait()
        assertFalse(week.exists())
        assertNull(registered())
        assertTrue(flow.exists())
    }

    @Test
    fun leavingTheAppSaves_butNeverRemovesTheWeek() = runBlocking {
        week.writeText("Plan${MARK}Tasks")
        val editor = opened()
        editor.updateSection(0, "Plan B")
        editor.saveOnLeave()
        val saved = editor.waitFor { it.saveMessage != null }
        assertEquals("Plan B${MARK}Tasks", week.readText())
        assertEquals("Still a field per column", 2, saved.columns().size)

        editor.updateSection(0, "")
        editor.updateSection(1, "")
        editor.saveOnLeave()
        editor.waitFor { !it.isSaving }
        assertEquals("Plan B${MARK}Tasks", week.readText())

        val again = opened().waitFor { it.isDirty }
        assertEquals(listOf("", ""), again.columns().map { it.text })
    }

    @Test
    fun aDraftTypedOverMoreColumnsLosesNone() = runBlocking {
        week.writeText("a${MARK}b")
        opened().apply {
            updateSection(1, "typed")
            week.writeText("from Studio${MARK}b")
            saveOnLeave()
            waitFor { !it.isSaving }
        }
        flow.writeText("""{"version":1}""")
        week.writeText("a")

        val restored = opened().waitFor { it.isDirty }

        assertEquals(listOf("a", "typed"), restored.columns().map { it.text })
    }

    @Test
    fun aVersionFromStudioIsReplacedOnlyByASecondSave() = runBlocking {
        val editor = opened()
        editor.updateSection(0, "Mine")
        week.writeText("From Studio")

        editor.save()
        editor.waitFor { it.errorMessage == NoteEditorViewModel.CHANGED_WHILE_EDITING_MESSAGE }
        assertEquals("From Studio", week.readText())
        assertEquals("Mine", editor.content().columns()[0].text)

        editor.saveAndWait()
        assertEquals("Mine$MARK", week.readText())
    }

    @Test
    fun onlyADateBesideAValidMarkerIsAWeek() = runBlocking {
        suspend fun isWeek(path: String) =
            editability.weekOf(config, filesDir, NoteId(path)) != null

        assertTrue(isWeek("Work/2026-11-02.md"))
        assertFalse(isWeek("Work/Plan.md"))
        assertFalse(isWeek("Work/Journal/2026-11-02.md"))
        assertFalse(isWeek("2026-11-02.md"))
        flow.writeText("""{"version":2}""")
        assertFalse(isWeek("Work/2026-11-02.md"))
    }

    private suspend fun registered() = registry.current(config, filesDir)
        ?.notes?.find { it.id == NoteId(WEEK) }

    private suspend fun opened(): NoteEditorViewModel {
        val writes = FileNoteWriteRepository(JGitWorkspaceRepository())
        val editor = NoteEditorViewModel(
            config,
            filesDir,
            NoteId(WEEK),
            LoadEditableNote(registry, FileNoteContentRepository(), editability),
            SaveNote(writes, registry, editability = editability),
            LoadGitStatusSummary(JGitWorkspaceRepository(), Dispatchers.IO)
        )
        opened += editor
        editor.useDrafts(drafts)
        editor.waitFor { true }
        return editor
    }

    private suspend fun NoteEditorViewModel.saveAndWait() {
        save()
        withTimeout(WAIT_MS) { noteSavedEvents.first() }
    }

    private fun NoteEditorViewModel.content() = uiState.value as NoteEditorUiState.Content

    private suspend fun NoteEditorViewModel.waitFor(
        condition: (NoteEditorUiState.Content) -> Boolean
    ) = withTimeout(WAIT_MS) {
        uiState.first { it is NoteEditorUiState.Content && condition(it) }
    } as NoteEditorUiState.Content

    private companion object {
        const val WAIT_MS = 10_000L
        const val WEEK = "Work/2026-11-02.md"
        const val MARK = "\n\n::today-section::\n\n"
    }
}
