package com.eskerra.go.core.usecase

import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.data.credentials.FakeCredentialStore
import com.eskerra.go.data.git.JGitRemoteSyncRepository
import com.eskerra.go.data.git.JGitWorkspaceRepository
import com.eskerra.go.data.git.TestGitRepos
import com.eskerra.go.data.notes.FileNoteContentRepository
import com.eskerra.go.data.notes.FileNoteRegistryRepository
import com.eskerra.go.data.notes.NoteContentCache
import com.eskerra.go.data.notes.NoteRegistryCache
import com.eskerra.go.data.workspace.repositoryA
import com.eskerra.go.data.workspace.repositoryB
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Syncing a repository that is not on display must not show. */
class ManualSyncOtherRepositoryTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val git = JGitWorkspaceRepository()

    @Test
    fun itsNotesArePushedAndTheCacheKeepsTheActiveOnes() = runTest {
        val remote = TestGitRepos.fileUri(TestGitRepos.initBareRemote(File(temp.root, "b.git")))
        val seed = temp.newFolder("seed")
        git.cloneFrom(remote, seed).getOrThrow()
        write(seed, "Inbox/seed.md", "# Seed")
        git.stageAll(seed).getOrThrow()
        git.commit(seed, "seed").getOrThrow()
        git.push(seed).getOrThrow()

        val other = repositoryB.copy(
            remoteUri = remote,
            branch = git.status(seed).getOrThrow().branch
        )
        git.cloneFrom(remote, directoryOf(other)).getOrThrow()
        write(directoryOf(other), "Inbox/new.md", "# New")
        write(directoryOf(repositoryA), "Inbox/active.md", "# Active")

        val cache = NoteRegistryCache(FileNoteRegistryRepository())
        cache.refresh(repositoryA, temp.root).getOrThrow()
        val syncs = JGitRemoteSyncRepository(git)
        val result = ManualSyncNow(
            remoteSyncRepository = syncs,
            credentialStore = FakeCredentialStore(),
            registryCache = cache,
            contentCache = NoteContentCache(FileNoteContentRepository()),
            loadSyncStatus = LoadSyncStatus(syncs),
            isActive = { it.relativePath == repositoryA.relativePath }
        )(other, temp.root).getOrThrow()

        assertTrue(result.pushed)
        assertEquals(listOf("Active"), cache.registry.value?.notes?.map { it.title })
    }

    private fun directoryOf(config: WorkspaceConfig) = File(temp.root, config.relativePath)

    private fun write(dir: File, path: String, text: String) =
        File(dir, path).apply { parentFile?.mkdirs() }.writeText("$text\n")
}
