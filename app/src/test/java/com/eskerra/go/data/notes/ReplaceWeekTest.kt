package com.eskerra.go.data.notes

import com.eskerra.go.core.model.NotePath
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.data.git.GitSyncMutex
import com.eskerra.go.data.git.JGitWorkspaceRepository
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ReplaceWeekTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val config = WorkspaceConfig("Test", "vault", null, "main", 1)
    private val mutex = GitSyncMutex()
    private val repository = FileNoteWriteRepository(JGitWorkspaceRepository(), mutex)
    private lateinit var filesDir: File
    private lateinit var week: File

    @Before
    fun setUp() {
        filesDir = temp.newFolder()
        week = File(filesDir, "vault/Work/2026-11-02.md").apply { parentFile!!.mkdirs() }
        File(week.parentFile, ".flow").writeText("""{"version":1}""")
    }

    private suspend fun replace(expected: String, markdown: String, path: String = WEEK) =
        repository.replaceWeek(config, filesDir, NotePath(path), expected, markdown)

    @Test
    fun createsChangesAndRemoves() = runBlocking {
        assertTrue(replace("", "One").getOrThrow())
        assertEquals("One", week.readText())
        assertTrue(replace("One", "Two").getOrThrow())
        assertEquals("Two", week.readText())
        assertTrue(replace("Two", "").getOrThrow())
        assertFalse(week.exists())
        assertTrue(replace("", "").getOrThrow())
        assertFalse(week.exists())
    }

    @Test
    fun leavesAnUnseenVersionAlone() = runBlocking {
        assertFalse("Removed elsewhere", replace("One", "Two").getOrThrow())
        assertFalse(week.exists())
        week.writeText("From Studio")
        assertFalse(replace("", "Mine").getOrThrow())
        assertFalse(replace("One", "").getOrThrow())
        assertEquals("From Studio", week.readText())
    }

    @Test
    fun refusesAFileThatIsNotUtf8() = runBlocking {
        val bytes = byteArrayOf('a'.code.toByte(), 0xE9.toByte())
        week.writeBytes(bytes)

        assertTrue(replace(bytes.toString(Charsets.UTF_8), "Mine").isFailure)
        assertTrue(bytes.contentEquals(week.readBytes()))
    }

    @Test
    fun aNoteflowThatIsGoneDoesNotComeBack() = runBlocking {
        week.parentFile!!.deleteRecursively()

        assertTrue(replace("", "Late").isFailure)
        assertFalse(week.parentFile!!.exists())
    }

    @Test
    fun neverWritesOutsideTheWorkspace() = runBlocking {
        val outside = File(filesDir, "outside").apply { mkdirs() }
        File(outside, ".flow").writeText("""{"version":1}""")
        Files.createSymbolicLink(File(filesDir, "vault/Link").toPath(), outside.toPath())

        assertTrue(replace("", "x", "../outside/2026-11-02.md").isFailure)
        assertTrue(replace("", "x", "Link/2026-11-02.md").isFailure)
        assertEquals(listOf(".flow"), outside.list()!!.toList())
    }

    @Test
    fun comparesAfterTheSyncIsDone() = runBlocking {
        week.writeText("One")
        mutex.mutex.lock()
        val pending = async { replace("One", "Mine") }
        assertNull(withTimeoutOrNull(100) { pending.await() })
        week.writeText("From sync")
        mutex.mutex.unlock()

        assertFalse(pending.await().getOrThrow())
        assertEquals("From sync", week.readText())
    }

    private companion object {
        const val WEEK = "Work/2026-11-02.md"
    }
}
