package com.eskerra.go.data.notes

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.NoteRegistryRepository
import com.eskerra.go.data.workspace.repositoryA
import com.eskerra.go.data.workspace.repositoryB
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The cache holds the notes of one repository, whichever others are read meanwhile. */
class NoteRegistryCacheOwnerTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val files = FileNoteRegistryRepository()

    @Before
    fun writeNotes() {
        listOf(repositoryA, repositoryB).forEach { config ->
            val inbox = File(temp.root, "${config.relativePath}/Inbox").apply { mkdirs() }
            File(inbox, "note.md").writeText("# Note of ${config.name}\n")
        }
    }

    @Test
    fun readingAnotherRepositoryLeavesTheCacheAlone() = runBlocking {
        val cache = NoteRegistryCache(files)
        cache.refresh(repositoryA, temp.root).getOrThrow()

        val other = cache.refresh(repositoryB, temp.root).getOrThrow()
        cache.patch(repositoryB, temp.root, setOf(NoteId("Inbox/note.md"))).getOrThrow()

        assertEquals(listOf("Note of B"), other.titles())
        assertEquals(listOf("Note of A"), cache.registry.value?.titles())
        assertEquals(listOf("Note of A"), cache.current(repositoryA, temp.root)?.titles())
        assertNull(cache.current(repositoryB, temp.root))
    }

    @Test
    fun activatingForgetsThePreviousRepositoryAtOnce() = runBlocking {
        val cache = NoteRegistryCache(files)
        cache.refresh(repositoryA, temp.root).getOrThrow()

        cache.activate(repositoryB)

        assertNull(cache.registry.value)
        cache.refresh(repositoryB, temp.root).getOrThrow()
        assertEquals(listOf("Note of B"), cache.registry.value?.titles())
        cache.activate(repositoryB)
        assertEquals(listOf("Note of B"), cache.registry.value?.titles())
    }

    @Test
    fun aScanThatEndsAfterTheSwitchIsNotPublished() = runBlocking {
        val scanning = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val cache = NoteRegistryCache(object : NoteRegistryRepository {
            override suspend fun refresh(
                config: WorkspaceConfig,
                filesDir: File,
                previousRegistry: NoteRegistry?
            ): Result<NoteRegistry> {
                scanning.complete(Unit)
                release.await()
                return files.refresh(config, filesDir, previousRegistry)
            }
        })
        val scan = async { cache.refresh(repositoryA, temp.root) }
        scanning.await()

        cache.activate(repositoryB)
        release.complete(Unit)

        assertEquals(listOf("Note of A"), scan.await().getOrThrow().titles())
        assertNull(cache.registry.value)
    }

    private fun NoteRegistry.titles() = notes.map { it.title }
}
