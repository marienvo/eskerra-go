package com.eskerra.go.data.notes

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.NoteRegistryRepository
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NoteRegistryCachePatchTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val config = WorkspaceConfig(
        name = "Test",
        relativePath = "workspaces/main",
        remoteUri = null,
        branch = "main",
        setupCompletedAtEpochMs = 1L
    )

    @Test
    fun patch_listsAWrittenNoteAndDropsADeletedOne() = runTest {
        val inbox = inbox()
        File(inbox, "a.md").writeText("# A")
        val cache = NoteRegistryCache(FileNoteRegistryRepository(), snapshotScope = backgroundScope)
        cache.refresh(config, folder.root)
        File(inbox, "b.md").writeText("# B")
        File(inbox, "a.md").delete()

        val patched = cache.patch(
            config,
            folder.root,
            setOf(NoteId("Inbox/a.md"), NoteId("Inbox/b.md"))
        ).getOrThrow()

        assertEquals(listOf("Inbox/b.md"), patched.notes.map { it.id.value })
    }

    @Test
    fun scanThatBeganBeforeAPatch_doesNotUndoIt() = runTest {
        val inbox = inbox()
        File(inbox, "a.md").writeText("# A")
        val real = FileNoteRegistryRepository()
        val gate = CompletableDeferred<Unit>()
        var hold = false
        val cache = NoteRegistryCache(
            object : NoteRegistryRepository by real {
                override suspend fun refresh(
                    config: WorkspaceConfig,
                    filesDir: File,
                    previousRegistry: NoteRegistry?
                ): Result<NoteRegistry> {
                    val scanned = real.refresh(config, filesDir, previousRegistry)
                    if (hold) gate.await()
                    return scanned
                }
            },
            snapshotScope = backgroundScope
        )
        cache.refresh(config, folder.root)
        hold = true
        val scan = async { cache.refresh(config, folder.root) }
        // The scan runs on a real dispatcher; let it read the old state before writing.
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            kotlinx.coroutines.delay(200)
        }
        runCurrent()
        File(inbox, "b.md").writeText("# B")

        cache.patch(config, folder.root, setOf(NoteId("Inbox/b.md")))
        gate.complete(Unit)
        scan.await()

        assertEquals(
            listOf("Inbox/a.md", "Inbox/b.md"),
            cache.registry.value?.notes?.map { it.id.value }
        )
    }

    private fun inbox(): File = File(folder.root, "workspaces/main/Inbox").apply { mkdirs() }
}
