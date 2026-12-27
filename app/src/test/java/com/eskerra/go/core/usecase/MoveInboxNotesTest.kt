package com.eskerra.go.core.usecase

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.data.git.JGitWorkspaceRepository
import com.eskerra.go.data.notes.FakeNoteContentRepository
import com.eskerra.go.data.notes.FakeNoteRegistryRepository
import com.eskerra.go.data.notes.FileNoteWriteRepository
import com.eskerra.go.data.notes.NoteContentCache
import com.eskerra.go.data.notes.NoteRegistryCache
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MoveInboxNotesTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val config = WorkspaceConfig("Test", "vault", null, "main", 1)
    private val usecase = MoveInboxNotes(
        FileNoteWriteRepository(JGitWorkspaceRepository()),
        NoteRegistryCache(FakeNoteRegistryRepository()),
        NoteContentCache(FakeNoteContentRepository())
    )

    private fun file(path: String, bytes: ByteArray? = null): File {
        val file = File(temporary.root, "vault/$path")
        if (bytes != null) {
            file.parentFile?.mkdirs()
            file.writeBytes(bytes)
        }
        return file
    }

    private fun move(target: String, vararg paths: String) = runBlocking {
        val ids = paths.map(::NoteId)
        usecase(
            config,
            temporary.root,
            ids,
            ids.map { NoteSummary(it, "", "", true) },
            target
        )
    }

    @Test
    fun movesBytesUnchangedIntoMissingInbox() {
        val bytes = "# Title\r\nbody without final newline".toByteArray()
        file("Inbox/note.md", bytes)

        val outcome = move("Work", "Inbox/note.md")

        assertEquals(NoteId("Work/Inbox/note.md"), outcome.moved.single().to)
        assertArrayEquals(bytes, file("Work/Inbox/note.md").readBytes())
        assertFalse(file("Inbox/note.md").exists())
    }

    @Test
    fun neverReplacesANoteWithTheSameName() {
        file("Inbox/note.md", "new".toByteArray())
        file("Work/Inbox/Note.md", "old".toByteArray())

        val outcome = move("Work", "Inbox/note.md")

        assertEquals(NoteId("Work/Inbox/note-2.md"), outcome.moved.single().to)
        assertEquals("old", file("Work/Inbox/Note.md").readText())
        assertEquals("new", file("Work/Inbox/note-2.md").readText())
    }

    @Test
    fun reportsNotesThatCannotMoveAndMovesTheRest() {
        file("Inbox/good.md", "a".toByteArray())
        file("Work/Inbox/there.md", "b".toByteArray())

        val outcome = move("Work", "Inbox/good.md", "Inbox/gone.md", "Work/Inbox/there.md")

        assertEquals(listOf(NoteId("Inbox/good.md")), outcome.moved.map { it.from })
        assertEquals(
            listOf(NoteId("Inbox/gone.md"), NoteId("Work/Inbox/there.md")),
            outcome.failed
        )
    }
}
