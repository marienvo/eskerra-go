package com.eskerra.go.core.usecase

import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.NoteRegistryRepository
import com.eskerra.go.data.credentials.FakeCredentialStore
import com.eskerra.go.data.git.JGitRemoteSyncRepository
import com.eskerra.go.data.git.JGitWorkspaceRepository
import com.eskerra.go.data.git.TestGitRepos
import com.eskerra.go.data.notes.FileNoteRegistryRepository
import com.eskerra.go.data.notes.NoteRegistryCache
import com.eskerra.go.data.workspace.WorkspacePaths
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** A noteflow switch paints from the registry, so a sync may not take it away while it rescans. */
class ManualSyncRegistryTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val git = JGitWorkspaceRepository()

    @Test
    fun registryStaysReadableAndStillGetsAPulledChangeOfTheSameSize() = runTest {
        val remote = TestGitRepos.fileUri(
            TestGitRepos.initBareRemote(File(temp.root, "remote.git"))
        )
        val other = temp.newFolder("other")
        git.cloneFrom(remote, other).getOrThrow()
        push(other, "# Old\n")
        val filesDir = temp.newFolder("files")
        git.cloneFrom(remote, File(filesDir, WorkspacePaths.DEFAULT_RELATIVE_PATH)).getOrThrow()
        val config = WorkspaceConfig(
            "Test",
            WorkspacePaths.DEFAULT_RELATIVE_PATH,
            remote,
            git.status(other).getOrThrow().branch,
            0L
        )
        lateinit var cache: NoteRegistryCache
        val seenDuringScan = mutableListOf<List<String>?>()
        val files = FileNoteRegistryRepository()
        cache = NoteRegistryCache(object : NoteRegistryRepository {
            override suspend fun refresh(
                config: WorkspaceConfig,
                filesDir: File,
                previousRegistry: NoteRegistry?
            ): Result<NoteRegistry> {
                seenDuringScan += cache.registry.value?.titles()
                return files.refresh(config, filesDir, previousRegistry)
            }
        })
        cache.refresh(config, filesDir).getOrThrow()
        push(other, "# New\n")

        val syncs = JGitRemoteSyncRepository(git)
        val result = ManualSyncNow(
            remoteSyncRepository = syncs,
            credentialStore = FakeCredentialStore(),
            registryCache = cache,
            loadSyncStatus = LoadSyncStatus(syncs)
        )(config, filesDir).getOrThrow()

        assertTrue(result.pulled)
        assertEquals(listOf(null, listOf("Old")), seenDuringScan)
        assertEquals(listOf("New"), cache.registry.value?.titles())
    }

    private fun NoteRegistry.titles() = notes.map { it.title }

    private fun push(clone: File, body: String) {
        git.writeFile(clone, "Inbox/a.md", body).getOrThrow()
        git.stageAll(clone).getOrThrow()
        git.commit(clone, "edit").getOrThrow()
        git.push(clone).getOrThrow()
    }
}
