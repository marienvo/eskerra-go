package com.eskerra.go.core.usecase

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.SaveNoteError
import com.eskerra.go.core.model.SaveNoteException
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.data.git.JGitWorkspaceRepository
import com.eskerra.go.data.notes.FakeNoteRegistryRepository
import com.eskerra.go.data.notes.FakeNoteWriteRepository
import com.eskerra.go.data.notes.FileNoteRegistryRepository
import com.eskerra.go.data.notes.FileNoteWriteRepository
import com.eskerra.go.data.notes.NoteRegistryCache
import com.eskerra.go.data.workspace.WorkspacePaths
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SaveNoteTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val config = WorkspaceConfig(
        name = "My Notes",
        relativePath = WorkspacePaths.DEFAULT_RELATIVE_PATH,
        remoteUri = null,
        branch = "master",
        setupCompletedAtEpochMs = 1_700_000_000_000L
    )

    @Test
    fun writesFullUtf8MarkdownToInboxNote() = runTest {
        val filesDir = temp.newFolder("files")
        val workspaceDir = gitWorkspace(filesDir)
        File(workspaceDir, "Inbox").mkdirs()
        File(workspaceDir, "Inbox/First.md").writeText("# First\n\nOld body")

        val gitRepository = JGitWorkspaceRepository()
        val writeRepository = FileNoteWriteRepository(gitRepository)
        val useCase = SaveNote(
            writeRepository = writeRepository,
            registryCache = NoteRegistryCache(FileNoteRegistryRepository())
        )

        val updated = "# First\n\nUpdated body"
        val result = useCase(config, filesDir, NoteId("Inbox/First.md"), updated).getOrThrow()

        assertEquals(updated, result.note.markdown)
        assertEquals(updated, File(workspaceDir, "Inbox/First.md").readText())
    }

    @Test
    fun rejectsPathTraversal() = runTest {
        val filesDir = temp.newFolder("files")
        gitWorkspace(filesDir)
        val useCase = SaveNote(
            writeRepository = FileNoteWriteRepository(JGitWorkspaceRepository()),
            registryCache = NoteRegistryCache(
                FakeNoteRegistryRepository.withInboxNotes(
                    NoteSummary(NoteId("Inbox/First.md"), "First", "", isInbox = true)
                )
            )
        )

        listOf(
            NoteId("../secret.md"),
            NoteId("Inbox/../secret.md"),
            NoteId("..\\secret.md")
        ).forEach { noteId ->
            val result = useCase(config, filesDir, noteId, "# Secret")
            assertTrue("Expected failure for $noteId", result.isFailure)
            val error = (result.exceptionOrNull() as SaveNoteException).error
            assertTrue(error is SaveNoteError.InvalidNoteId)
        }
    }

    @Test
    fun savesANoteOutsideTheInboxExactlyAsTyped() = runTest {
        val filesDir = temp.newFolder("files")
        val plan = File(gitWorkspace(filesDir), "Projects/Plan.md")
        plan.parentFile!!.mkdirs()
        plan.writeText("---\r\nkey: value\r\n---\r\n\r\n#  Plan\r\n\r\nBody  \r\n\r\n")
        val opened = plan.readText()
        val typed = opened.replace("Body", "Text")

        val saved = saveOnDisk()(config, filesDir, NoteId("Projects/Plan.md"), typed, opened)

        assertFalse(saved.getOrThrow().note.isInbox)
        assertEquals(typed, plan.readText())
    }

    @Test
    fun doesNotReplaceAVersionOfAPlainNoteItHasNotSeen() = runTest {
        val filesDir = temp.newFolder("files")
        val plan = File(gitWorkspace(filesDir), "Projects/Plan.md")
        plan.parentFile!!.mkdirs()
        plan.writeText("# From Studio")

        val result =
            saveOnDisk()(config, filesDir, NoteId("Projects/Plan.md"), "# Mine", "# Plan")

        assertEquals(
            SaveNoteError.ChangedOnDisk,
            (result.exceptionOrNull() as SaveNoteException).error
        )
        assertEquals("# From Studio", plan.readText())
    }

    @Test
    fun refusesAFileThatIsNotUtf8() = runTest {
        val filesDir = temp.newFolder("files")
        val plan = File(gitWorkspace(filesDir), "Projects/Plan.md")
        plan.parentFile!!.mkdirs()
        val latin1 = "# Caf\u00e9".toByteArray(Charsets.ISO_8859_1)
        plan.writeBytes(latin1)
        val opened = plan.readText()

        val result =
            saveOnDisk()(config, filesDir, NoteId("Projects/Plan.md"), "$opened!", opened)

        assertEquals(
            SaveNoteError.NotUtf8,
            (result.exceptionOrNull() as SaveNoteException).error
        )
        assertArrayEquals(latin1, plan.readBytes())
    }

    @Test
    fun rejectsMissingNoteFromRefreshedRegistry() = runTest {
        val filesDir = temp.newFolder("files")
        gitWorkspace(filesDir)
        val useCase = SaveNote(
            writeRepository = FakeNoteWriteRepository(),
            registryCache = NoteRegistryCache(FakeNoteRegistryRepository())
        )

        val result = useCase(config, filesDir, NoteId("Inbox/Missing.md"), "# Missing")

        assertTrue(result.isFailure)
        val error = (result.exceptionOrNull() as SaveNoteException).error
        assertTrue(error is SaveNoteError.NotFound)
    }

    @Test
    fun saveRefreshesRegistryOnceWhenCacheWarm() = runTest {
        val filesDir = temp.newFolder("files")
        val workspaceDir = gitWorkspace(filesDir)
        File(workspaceDir, "Inbox").mkdirs()
        File(workspaceDir, "Inbox/First.md").writeText("# First")

        val noteId = NoteId("Inbox/First.md")
        val registry = FakeNoteRegistryRepository.withInboxNotes(
            NoteSummary(noteId, "First", "", isInbox = true)
        )
        val cache = NoteRegistryCache(registry)
        cache.refresh(config, filesDir)
        assertEquals(1, registry.refreshCount)

        val useCase = SaveNote(
            writeRepository = FileNoteWriteRepository(JGitWorkspaceRepository()),
            registryCache = cache
        )

        useCase(config, filesDir, noteId, "# First\n\nSaved")

        assertEquals(2, registry.refreshCount)
        assertTrue(registry.lastPreviousRegistry != null)
    }

    private fun saveOnDisk() = SaveNote(
        writeRepository = FileNoteWriteRepository(JGitWorkspaceRepository()),
        registryCache = NoteRegistryCache(FileNoteRegistryRepository())
    )

    private fun gitWorkspace(filesDir: File): File {
        val dir = File(filesDir, WorkspacePaths.DEFAULT_RELATIVE_PATH)
        dir.mkdirs()
        JGitWorkspaceRepository().initOrOpen(dir).getOrThrow()
        return dir
    }
}
