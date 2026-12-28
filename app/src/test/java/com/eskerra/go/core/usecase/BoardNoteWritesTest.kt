package com.eskerra.go.core.usecase

import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.SaveNoteError
import com.eskerra.go.core.model.SaveNoteException
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.RecentNotesStore
import com.eskerra.go.data.board.FileBoardRepository
import com.eskerra.go.data.git.JGitNoteCommitTimes
import com.eskerra.go.data.git.JGitWorkspaceRepository
import com.eskerra.go.data.notes.FileNoteContentRepository
import com.eskerra.go.data.notes.FileNoteRegistryRepository
import com.eskerra.go.data.notes.FileNoteWriteRepository
import com.eskerra.go.data.notes.NoteContentCache
import com.eskerra.go.data.notes.NoteRegistryCache
import com.eskerra.go.data.notes.ParsedMarkdownCache
import com.eskerra.go.data.workspace.WorkspacePaths
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Creating and editing the notes of a Board, on real files. */
class BoardNoteWritesTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val config =
        WorkspaceConfig("Notes", WorkspacePaths.DEFAULT_RELATIVE_PATH, null, "master", 1L)
    private val board = BoardRef("Topics/Ideas")
    private val boards = FileBoardRepository(JGitNoteCommitTimes())
    private val writes = FileNoteWriteRepository(JGitWorkspaceRepository())
    private val registry = NoteRegistryCache(FileNoteRegistryRepository())
    private val editability = NoteEditability(boards)
    private val create = CreateBoardNote(boards, writes, registry)
    private val load = LoadEditableNote(registry, FileNoteContentRepository(), editability)
    private val save = SaveNote(writes, registry, editability = editability)

    private lateinit var filesDir: File
    private lateinit var vault: File

    @Before
    fun setUp() {
        filesDir = temp.newFolder("files")
        vault = File(filesDir, WorkspacePaths.DEFAULT_RELATIVE_PATH).apply { mkdirs() }
        JGitWorkspaceRepository().initOrOpen(vault).getOrThrow()
        write("Topics/Ideas/.board", ORDER)
    }

    private fun write(path: String, text: String) =
        File(vault, path).apply { parentFile!!.mkdirs() }.writeText(text)

    @Test
    fun aNewNoteIsDirectlyOnTheBoardAndLeavesItsOrderAlone() = runTest {
        val note = create(config, filesDir, board, "My idea\nBody").getOrThrow().note

        assertEquals("Topics/Ideas/My idea.md", note.path.value)
        assertEquals("# My idea\n\nBody", File(vault, note.path.value).readText())
        assertFalse(note.isInbox)
        assertTrue(note.canEdit)
        assertEquals(ORDER, File(vault, "Topics/Ideas/.board").readText())
    }

    @Test
    fun aTakenNameIsNeverOverwritten() = runTest {
        val first = create(config, filesDir, board, "Same\nOne").getOrThrow().note
        val second = create(config, filesDir, board, "Same\nTwo").getOrThrow().note

        assertTrue(first.path != second.path)
        assertEquals("# Same\n\nOne", File(vault, first.path.value).readText())
        assertEquals("# Same\n\nTwo", File(vault, second.path.value).readText())
    }

    @Test
    fun aBoardThatIsGoneDoesNotComeBack() = runTest {
        File(vault, "Topics").deleteRecursively()

        assertTrue(create(config, filesDir, board, "Late").isFailure)
        assertFalse(File(vault, "Topics").exists())
    }

    @Test
    fun onlyNotesDirectlyOnABoardAreEditable() = runTest {
        write("Topics/Ideas/Card.md", "# Card")
        write("Topics/Ideas/Sub/Deep.md", "# Deep")
        write("Topics/Plain.md", "# Plain")
        suspend fun canEdit(path: String) =
            load(config, filesDir, NoteId(path)).getOrThrow().canEdit

        assertTrue(canEdit("Topics/Ideas/Card.md"))
        assertFalse(canEdit("Topics/Ideas/Sub/Deep.md"))
        assertFalse(canEdit("Topics/Plain.md"))
        val refused = save(config, filesDir, NoteId("Topics/Plain.md"), "# Other")
        assertEquals(SaveNoteError.ReadOnlyNote, refused.saveError())
        assertEquals("# Plain", File(vault, "Topics/Plain.md").readText())
    }

    @Test
    fun theReaderOffersToEditACard_alsoInItsFirstPicture() = runTest {
        write("Topics/Ideas/Card.md", "# Card")
        write("Topics/Plain.md", "# Plain")
        val content = NoteContentCache(FileNoteContentRepository())
        val warm = WarmNote(content, ParsedMarkdownCache(), editability = editability)
        val read = LoadNoteForReading(registry, content, editability = editability)
        registry.refresh(config, filesDir)

        listOf("Topics/Ideas/Card.md" to true, "Topics/Plain.md" to false).forEach { (path, edit) ->
            warm(config, filesDir, NoteId(path))
            assertEquals(path, edit, read.peek(config, NoteId(path))?.canEdit)
            assertEquals(path, edit, read(config, filesDir, NoteId(path)).getOrThrow().canEdit)
        }
    }

    @Test
    fun aSaveDoesNotReplaceAVersionItHasNotSeen() = runTest {
        val id = NoteId("Topics/Ideas/Card.md")
        write(id.value, "# From Studio")

        val result = save(config, filesDir, id, "# Mine", expectedMarkdown = "# Card")

        assertEquals(SaveNoteError.ChangedOnDisk, result.saveError())
        assertEquals("# From Studio", File(vault, id.value).readText())
    }

    @Test
    fun onlyTheCardsOfABoardAreRemembered() = runTest {
        val opened = mutableListOf<Pair<String, NoteId>>()
        val record = RecordOpenedNote(
            editability,
            object : RecentNotesStore {
                override fun recent(
                    config: WorkspaceConfig,
                    directory: String
                ): Flow<List<NoteId>> = emptyFlow()

                override suspend fun opened(
                    config: WorkspaceConfig,
                    directory: String,
                    noteId: NoteId
                ) {
                    opened += directory to noteId
                }
            }
        )

        listOf("Topics/Ideas/Card.md", "Topics/Plain.md", "Inbox/New.md", "Root.md").forEach {
            record(config, filesDir, NoteId(it))
        }

        assertEquals(listOf("Topics/Ideas" to NoteId("Topics/Ideas/Card.md")), opened)
    }

    private fun Result<*>.saveError() = (exceptionOrNull() as SaveNoteException).error

    private companion object {
        const val ORDER = """{"version":1,"customOrder":["Card.md"]}"""
    }
}
