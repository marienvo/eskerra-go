package com.eskerra.go.data.board

import com.eskerra.go.core.board.BoardNoteColor
import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.NoteCommitTimes
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileBoardRepositoryTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val config = WorkspaceConfig("Test", "vault", null, "main", 1)
    private val lookups = mutableListOf<Set<String>>()
    private var history = mapOf<String, Long>()
    private val repository = FileBoardRepository(
        object : NoteCommitTimes {
            override fun lastCommitted(workspaceDir: File, paths: Set<String>): Map<String, Long> {
                lookups += paths
                return history.filterKeys { it in paths }
            }
        }
    )
    private lateinit var root: File

    @Before
    fun setUp() {
        root = temp.newFolder("vault")
    }

    private fun write(path: String, text: String = "") =
        File(root, path).apply { parentFile!!.mkdirs() }.writeText(text)

    private fun note(path: String, mtime: Long = 1L) = NoteSummary(
        NoteId(path),
        path,
        "",
        isInbox = false,
        lastModifiedEpochMillis = mtime
    )

    private fun boardsIn(vararg directories: String) = runBlocking {
        repository.boardsIn(config, temp.root, directories.toSet()).map { it.directory }
    }

    private fun read(vararg notes: NoteSummary) = runBlocking {
        repository.read(config, temp.root, BoardRef("B"), notes.toList())
    }

    private fun times(vararg notes: NoteSummary) = runBlocking {
        repository.commitTimes(config, temp.root, notes.toList()).mapKeys { it.key.value }
    }

    @Test
    fun recognizesEveryMarkerNameButNotOtherFolders() {
        write("A/.board")
        write("A/deep/.noteboard")
        write("C/.noteground")
        write("D/.Board")
        write("E/.board/file")

        assertEquals(
            listOf("A", "A/deep", "C"),
            boardsIn("A", "A/deep", "C", "D", "E")
        )
    }

    @Test
    fun rootNoteflowsExcludedFoldersAndSymlinksAreNoBoards() {
        write(".board")
        write("Flow/.board")
        write("Flow/.flow", "{}")
        write("Templates/x/.board")
        write("Linked/note.md")
        Files.createSymbolicLink(
            File(root, "Linked/.board").toPath(),
            File(root, ".board").toPath()
        )

        assertTrue(boardsIn("", "Flow", "Templates/x", "Linked", "../vault").isEmpty())
    }

    @Test
    fun theCurrentMarkerWinsOverLegacyOnes() {
        write("B/.noteground", """{"version":1,"customOrder":["old.md"]}""")
        assertEquals(listOf("old"), read()!!.order.stems)

        write("B/.board", """{"version":1,"customOrder":["new.md"]}""")
        assertEquals(listOf("new"), read()!!.order.stems)
    }

    @Test
    fun aFolderWithoutMarkerIsNoBoard() {
        write("B/a.md")
        assertNull(read(note("B/a.md")))
    }

    @Test
    fun colorsAreReadAgainOnlyForANewRevision() {
        write("B/.board")
        write("B/a.md", "---\ncolor: sage\n---\n")
        val id = NoteId("B/a.md")
        assertEquals(BoardNoteColor.SAGE, read(note("B/a.md"))!!.colors[id])

        write("B/a.md", "---\ncolor: sky\n---\n")
        assertEquals(BoardNoteColor.SAGE, read(note("B/a.md"))!!.colors[id])
        assertEquals(BoardNoteColor.SKY, read(note("B/a.md", mtime = 2L))!!.colors[id])
    }

    @Test
    fun aMissingNoteIsAPlainCard() {
        write("B/.board")
        assertTrue(read(note("B/gone.md"))!!.colors.isEmpty())
    }

    @Test
    fun onlyUndatedNotesAreLookedUpAgain() {
        write("B/.board")
        history = mapOf("B/a.md" to 5L)
        val a = note("B/a.md")
        val b = note("B/b.md")

        assertEquals(mapOf("B/a.md" to 5L, "B/b.md" to 0L), times(a, b))
        history = mapOf("B/b.md" to 7L)
        assertEquals(mapOf("B/a.md" to 5L, "B/b.md" to 7L), times(a, b))
        times(a, b)

        assertEquals(listOf(setOf("B/a.md", "B/b.md"), setOf("B/b.md")), lookups)
        assertEquals(5L, read(a)!!.knownCommitTimes[a.id])
    }
}
