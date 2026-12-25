package com.eskerra.go.data.notes

import com.eskerra.go.core.inbox.NoteTokens
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.NoteToken
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.NoteDoneRequest
import com.eskerra.go.data.git.GitSyncMutex
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileInboxDoneRepositoryTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val config = WorkspaceConfig("Test", "vault", null, "main", 1L)
    private val repository = FileInboxDoneRepository(GitSyncMutex())

    private fun dated(file: File) = NoteSummary(
        id = NoteId("Log/${file.name}"),
        title = "t",
        snippet = "",
        isInbox = false,
        lastModifiedEpochMillis = file.lastModified(),
        sizeBytes = file.length()
    )

    private fun request(note: NoteSummary) = NoteDoneRequest(note.id, dated = note)

    private fun note(root: File, text: String) = File(root, "vault/Log/2026-10-29.md").apply {
        parentFile!!.mkdirs()
        writeText(text)
    }

    @Test
    fun marksTheListedRevision() = runBlocking {
        val root = temp.newFolder()
        val file = note(root, "# Day\n")

        assertTrue(repository.markDone(config, root, request(dated(file))).isSuccess)

        assertEquals("# Day \u2705\n", file.readText())
        assertEquals(listOf("2026-10-29.md"), file.parentFile!!.list()!!.toList())
    }

    @Test
    fun rejectsANoteThatChangedSinceListing() = runBlocking {
        val root = temp.newFolder()
        val file = note(root, "# Day\n")
        val listed = dated(file)
        file.writeText("# Day, edited\n")

        assertTrue(repository.markDone(config, root, request(listed)).isFailure)

        assertEquals("# Day, edited\n", file.readText())
    }

    @Test
    fun marksTitleAndTokenInOneWrite() = runBlocking {
        val root = temp.newFolder()
        val text = "# Day\r\n- call @2026-10-29\r\n"
        val file = note(root, text)
        val request = NoteDoneRequest(
            noteId = NoteId("Log/2026-10-29.md"),
            dated = dated(file),
            tokens = NoteTokens.scan(text)
        )

        assertEquals(
            emptyList<NoteToken>(),
            repository.markDone(config, root, request).getOrThrow()
        )

        assertEquals("# Day \u2705\r\n- call @~~2026-10-29~~\r\n", file.readText())
    }
}
