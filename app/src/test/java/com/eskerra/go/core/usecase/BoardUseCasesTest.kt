package com.eskerra.go.core.usecase

import com.eskerra.go.core.board.Board
import com.eskerra.go.core.board.BoardOrder
import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.BoardFiles
import com.eskerra.go.core.repository.BoardRepository
import com.eskerra.go.core.repository.NoteRegistryCachePort
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BoardUseCasesTest {

    private val config = WorkspaceConfig("Test", "vault", null, "main", 1)
    private val filesDir = File("/tmp/does-not-matter")
    private val board = BoardRef("B")

    private val cache = object : NoteRegistryCachePort {
        override val registry = MutableStateFlow<NoteRegistry?>(null)
        override suspend fun current(config: WorkspaceConfig, filesDir: File) = registry.value
        override suspend fun refresh(
            config: WorkspaceConfig,
            filesDir: File
        ): Result<NoteRegistry> = error("A Board must not start a vault scan")
    }

    private val repository = object : BoardRepository {
        var markers = setOf("B", "Z/a", "C")
        var known = emptyMap<NoteId, Long>()

        override suspend fun boardsIn(
            config: WorkspaceConfig,
            filesDir: File,
            directories: Set<String>
        ) = directories.filter { it in markers }.map(::BoardRef)

        override suspend fun read(
            config: WorkspaceConfig,
            filesDir: File,
            board: BoardRef,
            notes: List<NoteSummary>
        ) = BoardFiles(BoardOrder(), emptyMap(), known).takeIf { board.directory in markers }

        override suspend fun commitTimes(
            config: WorkspaceConfig,
            filesDir: File,
            notes: List<NoteSummary>
        ): Map<NoteId, Long> {
            delay(LOOKUP_MS)
            return notes.associate { it.id to if (it.fileName == "draft.md") 0L else COMMITTED }
        }
    }

    private fun publish(vararg paths: String) {
        cache.registry.value = NoteRegistry.fromNotes(
            paths.map { NoteSummary(NoteId(it), it, "", false, lastModifiedEpochMillis = MTIME) }
        )
    }

    @Test
    fun discoveryFollowsTheNoteFoldersAndSortsByName() = runTest {
        val seen = mutableListOf<List<String>>()
        val job = launch {
            DiscoverBoards(cache, repository)(config, filesDir).collect { boards ->
                seen += boards.map { it.directory }
            }
        }
        publish("B/1.md", "Z/a/1.md", "Other/1.md", "root.md")
        runCurrent()
        publish("B/1.md", "B/2.md", "Z/a/1.md", "Other/1.md")
        runCurrent()
        publish("B/1.md", "C/1.md")
        runCurrent()

        assertEquals(listOf(listOf("Z/a", "B"), listOf("B", "C")), seen)
        job.cancel()
    }

    @Test
    fun cardsComeBeforeTheirDates() = runTest {
        val seen = mutableListOf<Board?>()
        val loadBoard = LoadBoard(cache, repository)
        val job = launch { loadBoard(config, filesDir, board).collect(seen::add) }
        publish("B/a.md", "B/draft.md")
        runCurrent()
        assertEquals(listOf(null, null), seen.single()!!.notes.map { it.changedAtEpochMillis })

        advanceUntilIdle()
        assertEquals(
            "An uncommitted note keeps its file time",
            listOf(COMMITTED, MTIME),
            seen.last()!!.notes.map { it.changedAtEpochMillis }
        )
        job.cancel()
    }

    @Test
    fun noHistoryIsReadBeforeItIsAllowed() = runTest {
        val seen = mutableListOf<Board?>()
        val allowed = CompletableDeferred<Unit>()
        val loadBoard = LoadBoard(cache, repository)
        val job = launch {
            loadBoard(config, filesDir, board) { allowed.await() }.collect(seen::add)
        }
        publish("B/a.md")
        advanceUntilIdle()
        assertNull(seen.single()!!.notes.single().changedAtEpochMillis)

        allowed.complete(Unit)
        advanceUntilIdle()
        assertEquals(COMMITTED, seen.last()!!.notes.single().changedAtEpochMillis)
        job.cancel()
    }

    @Test
    fun aNewerRegistryReplacesALookupThatStillRuns() = runTest {
        val seen = mutableListOf<Board?>()
        val loadBoard = LoadBoard(cache, repository)
        val job = launch { loadBoard(config, filesDir, board).collect(seen::add) }
        publish("B/a.md")
        runCurrent()
        advanceTimeBy(LOOKUP_MS / 2)
        publish("B/b.md")
        advanceUntilIdle()

        assertEquals(
            listOf("B/a.md", "B/b.md", "B/b.md"),
            seen.map { it!!.notes.single().id.value }
        )

        repository.markers = emptySet()
        publish("B/c.md")
        advanceUntilIdle()
        assertNull(seen.last())
        job.cancel()
    }

    private companion object {
        const val LOOKUP_MS = 1_000L
        const val COMMITTED = 5L
        const val MTIME = 9L
    }
}
