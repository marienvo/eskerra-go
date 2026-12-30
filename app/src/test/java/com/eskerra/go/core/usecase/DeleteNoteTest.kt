package com.eskerra.go.core.usecase

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.data.git.JGitWorkspaceRepository
import com.eskerra.go.data.notes.FileNoteContentRepository
import com.eskerra.go.data.notes.FileNoteRegistryRepository
import com.eskerra.go.data.notes.FileNoteWriteRepository
import com.eskerra.go.data.notes.NoteContentCache
import com.eskerra.go.data.notes.NoteRegistryCache
import com.eskerra.go.data.workspace.WorkspacePaths
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Deleting a note, on real files. */
class DeleteNoteTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val config =
        WorkspaceConfig("Notes", WorkspacePaths.DEFAULT_RELATIVE_PATH, null, "master", 1L)
    private val registry = NoteRegistryCache(FileNoteRegistryRepository())
    private val content = NoteContentCache(FileNoteContentRepository())
    private val delete =
        DeleteNote(FileNoteWriteRepository(JGitWorkspaceRepository()), registry, content)
    private lateinit var filesDir: File
    private lateinit var vault: File

    @Before
    fun setUp() {
        filesDir = temp.newFolder("files")
        vault = File(filesDir, WorkspacePaths.DEFAULT_RELATIVE_PATH).apply { mkdirs() }
        listOf("Projects/Plan.md", "Projects/Plan 2.md", "Inbox/Plan.md").forEach {
            File(vault, it).apply { parentFile!!.mkdirs() }.writeText("# $it")
        }
    }

    @Test
    fun removesThatNoteOnly_alsoFromTheRegistryAndTheCache() = runTest {
        val id = NoteId("Projects/Plan.md")
        registry.refresh(config, filesDir)
        content.load(config, filesDir, id)
        assertNotNull(content.peek(config, id))

        delete(config, filesDir, id).getOrThrow()

        assertFalse(File(vault, id.value).exists())
        val left = setOf("Projects/Plan 2.md", "Inbox/Plan.md")
        assertEquals(left, registry.registry.value!!.notes.map { it.id.value }.toSet())
        assertTrue(left.all { File(vault, it).readText() == "# $it" })
        assertNull(content.peek(config, id))
        assertTrue(content.load(config, filesDir, id).isFailure)
    }

    @Test
    fun refusesAPathOutsideTheWorkspace() = runTest {
        val secret = File(filesDir, "secret.md").apply { writeText("secret") }
        val up = "../".repeat(WorkspacePaths.DEFAULT_RELATIVE_PATH.split('/').size)

        listOf("${up}secret.md", secret.absolutePath, ".git/config").forEach {
            assertTrue(it, delete(config, filesDir, NoteId(it)).isFailure)
        }

        assertEquals("secret", secret.readText())
    }
}
