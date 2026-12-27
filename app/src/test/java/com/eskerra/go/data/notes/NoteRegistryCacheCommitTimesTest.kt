package com.eskerra.go.data.notes

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.NoteCommitTimes
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reading history may take seconds; nobody may wait for it. */
class NoteRegistryCacheCommitTimesTest {
    private val config = WorkspaceConfig("Test", "vault", null, "main", 1)
    private val filesDir = File("/tmp/does-not-matter")
    private val firstStarted = CountDownLatch(1)
    private val firstMayEnd = CountDownLatch(1)
    private val lookups = LinkedBlockingQueue<Set<String>>()

    /** The first lookup takes long; later ones find nothing. */
    private val slowHistory = object : NoteCommitTimes {
        override fun lastCommitted(workspaceDir: File, paths: Set<String>): Map<String, Long> {
            lookups += paths
            if (firstStarted.count == 0L) return emptyMap()
            firstStarted.countDown()
            check(firstMayEnd.await(WAIT_MS, TimeUnit.MILLISECONDS))
            return paths.associateWith { COMMITTED }
        }
    }

    private fun registry(mtime: Long) = NoteRegistry.fromNotes(
        listOf(
            NoteSummary(NoteId("Inbox/a.md"), "a", "", true, 9_000L, 1L),
            NoteSummary(NoteId("Inbox/b.md"), "b", "", true, mtime, 1L)
        )
    )

    @Test
    fun refreshesDoNotWaitAndTimesFollowForUnchangedNotesOnly() = runBlocking {
        val repository = FakeNoteRegistryRepository(Result.success(registry(mtime = 9_000L)))
        val cache = NoteRegistryCache(repository, commitTimes = CommitTimeLookup(slowHistory))

        withTimeout(WAIT_MS) {
            assertEquals(
                registry(mtime = 9_000L),
                cache.refresh(config, filesDir).getOrThrow()
            )
            // b.md changes while the history of its old content is being read.
            assertTrue(firstStarted.await(WAIT_MS, TimeUnit.MILLISECONDS))
            repository.setResult(Result.success(registry(mtime = 9_500L)))
            cache.refresh(config, filesDir).getOrThrow()
            firstMayEnd.countDown()

            val dated = cache.registry.first { it!!.notes.first().committedAtEpochMillis > 0L }!!
            assertEquals(COMMITTED, dated.notes[0].committedAtEpochMillis)
            assertEquals(9_500L, dated.notes[1].lastModifiedEpochMillis)
            assertEquals(0L, dated.notes[1].committedAtEpochMillis)

            // The waiting lookup asks only for what is still undated.
            assertEquals(setOf("Inbox/a.md", "Inbox/b.md"), lookups.poll())
            assertEquals(setOf("Inbox/b.md"), lookups.poll(WAIT_MS, TimeUnit.MILLISECONDS))
        }
        Unit
    }

    private companion object {
        const val COMMITTED = 5_000L
        const val WAIT_MS = 5_000L
    }
}
