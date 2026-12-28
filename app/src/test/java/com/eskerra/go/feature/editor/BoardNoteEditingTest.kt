package com.eskerra.go.feature.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.usecase.CreateBoardNote
import com.eskerra.go.core.usecase.LoadEditableNote
import com.eskerra.go.core.usecase.LoadGitStatusSummary
import com.eskerra.go.core.usecase.NoteEditability
import com.eskerra.go.core.usecase.SaveNote
import com.eskerra.go.data.board.FileBoardRepository
import com.eskerra.go.data.git.JGitNoteCommitTimes
import com.eskerra.go.data.git.JGitWorkspaceRepository
import com.eskerra.go.data.notes.FileNoteContentRepository
import com.eskerra.go.data.notes.FileNoteRegistryRepository
import com.eskerra.go.data.notes.FileNoteWriteRepository
import com.eskerra.go.data.notes.NoteRegistryCache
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The editor on a Board note, on real files. */
@OptIn(ExperimentalCoroutinesApi::class)
class BoardNoteEditingTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val config =
        WorkspaceConfig("Notes", WorkspacePaths.DEFAULT_RELATIVE_PATH, null, "master", 1L)
    private val drafts = MemoryDraftStore()
    private val boards = FileBoardRepository(JGitNoteCommitTimes())
    private val writes = FileNoteWriteRepository(JGitWorkspaceRepository())
    private val registry = NoteRegistryCache(FileNoteRegistryRepository())
    private val opened = mutableListOf<ViewModel>()
    private lateinit var filesDir: File
    private lateinit var note: File

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        filesDir = temp.newFolder("files")
        val vault = File(filesDir, WorkspacePaths.DEFAULT_RELATIVE_PATH).apply { mkdirs() }
        JGitWorkspaceRepository().initOrOpen(vault).getOrThrow()
        note = File(vault, "Ideas/Card.md").apply { parentFile!!.mkdirs() }
        File(vault, "Ideas/.board").writeText("")
        note.writeText(ORIGINAL)
    }

    /** Work still on its way back from the disk would otherwise find no main dispatcher. */
    @After
    fun tearDown() {
        runBlocking { opened.forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() } }
        Dispatchers.resetMain()
    }

    @Test
    fun onlyWhatWasTypedChanges() = runBlocking {
        val editor = opened()
        assertEquals(ORIGINAL, editor.content().draftMarkdown)

        editor.updateDraft(ORIGINAL.replace("Body", "Text"))
        editor.save()
        withTimeout(WAIT_MS) { editor.noteSavedEvents.first() }

        assertEquals(ORIGINAL.replace("Body", "Text"), note.readText())
    }

    @Test
    fun aVersionFromElsewhereIsReplacedOnlyByASecondSave() = runBlocking {
        val editor = opened()
        editor.updateDraft("# Mine")
        note.writeText(OTHER)

        editor.save()
        val warned = editor.waitFor { it.errorMessage != null && !it.isSaving }
        assertEquals(NoteEditorViewModel.CHANGED_WHILE_EDITING_MESSAGE, warned.errorMessage)
        assertEquals("# Mine", warned.draftMarkdown)
        assertEquals(OTHER, note.readText())

        editor.saveOnLeave()
        editor.waitFor { !it.isSaving }
        assertEquals("Leaving is no choice for this version", OTHER, note.readText())
        assertEquals("# Mine", drafts.stored.values.single().text)

        editor.save()
        withTimeout(WAIT_MS) { editor.noteSavedEvents.first() }
        assertEquals("# Mine", note.readText())
    }

    @Test
    fun everyComposerKeepsItsOwnDraft() = runBlocking {
        val create = CreateBoardNote(boards, writes, registry)
        fun composer(key: String) = CreateInboxNoteViewModel(
            createNote = { create(config, filesDir, BoardRef("Ideas"), it) },
            draftKey = key
        ).apply {
            opened += this
            useDrafts(drafts)
        }
        val inbox = composer(ComposerDraft.INBOX_KEY)
        val ideas = composer(ComposerDraft.boardKey("Ideas"))

        inbox.updateDraft("For the inbox")
        ideas.updateDraft("For the Board")
        inbox.persistDraft()
        ideas.persistDraft()

        assertEquals(
            setOf("For the inbox", "For the Board"),
            drafts.stored.values.map { it.text }.toSet()
        )
        val again = composer(ComposerDraft.boardKey("Ideas"))
        assertEquals("For the Board", (again.uiState.value as CreateInboxUiState.Content).draft)
    }

    private suspend fun opened(): NoteEditorViewModel {
        val editability = NoteEditability(boards)
        val editor = NoteEditorViewModel(
            config,
            filesDir,
            NoteId("Ideas/Card.md"),
            LoadEditableNote(registry, FileNoteContentRepository(), editability),
            SaveNote(writes, registry, editability = editability),
            LoadGitStatusSummary(JGitWorkspaceRepository(), Dispatchers.IO)
        )
        opened += editor
        editor.useDrafts(drafts)
        editor.waitFor { true }
        return editor
    }

    private fun NoteEditorViewModel.content() = uiState.value as NoteEditorUiState.Content

    private suspend fun NoteEditorViewModel.waitFor(
        condition: (NoteEditorUiState.Content) -> Boolean
    ) = withTimeout(WAIT_MS) {
        uiState.first { it is NoteEditorUiState.Content && condition(it) }
    } as NoteEditorUiState.Content

    private companion object {
        const val WAIT_MS = 10_000L
        const val ORIGINAL = "---\ncolor: sage\n---\n\n#  Card\n\n\nBody  \n\n"
        const val OTHER = "# From Studio"
    }
}
