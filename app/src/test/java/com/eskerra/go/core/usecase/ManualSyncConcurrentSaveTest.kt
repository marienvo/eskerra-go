package com.eskerra.go.core.usecase

import com.eskerra.go.core.model.NotePath
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.RemoteSyncRepository
import com.eskerra.go.data.credentials.FakeCredentialStore
import com.eskerra.go.data.git.GitSyncMutex
import com.eskerra.go.data.git.JGitRemoteSyncRepository
import com.eskerra.go.data.git.JGitWorkspaceRepository
import com.eskerra.go.data.git.TestGitRepos
import com.eskerra.go.data.notes.FileNoteRegistryRepository
import com.eskerra.go.data.notes.FileNoteWriteRepository
import com.eskerra.go.data.notes.NoteRegistryCache
import com.eskerra.go.data.workspace.WorkspacePaths
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** A note saved while the network is busy must not wait for it, nor be lost by integration. */
class ManualSyncConcurrentSaveTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val gitRepo = JGitWorkspaceRepository()
    private val jgit = JGitRemoteSyncRepository(gitRepo)
    private val mutex = GitSyncMutex()
    private val writes = FileNoteWriteRepository(gitRepo, mutex)

    @Test
    fun saveDuringFetch_isMergedWithRemoteChangesAndPushed() = runTest {
        val setup = clonedWorkspace()
        pushFromElsewhere(setup, "Projects/remote.md", "remote")
        val sync = syncWith(duringFetch = { save(setup, "Inbox/typed.md", "typed meanwhile") })

        val result = sync(setup.config, setup.filesDir).getOrThrow()

        assertTrue(result.pulled)
        assertTrue(result.pushed)
        val remote = cloneRemote(setup, "after-fetch")
        assertEquals("typed meanwhile", File(remote, "Inbox/typed.md").readText())
        assertEquals("remote", File(remote, "Projects/remote.md").readText())
    }

    @Test
    fun conflictingSaveDuringFetch_isKeptAsACopy() = runTest {
        val setup = clonedWorkspace()
        pushFromElsewhere(setup, "Inbox/shared.md", "from elsewhere")
        val sync = syncWith(duringFetch = { save(setup, "Inbox/shared.md", "typed meanwhile") })

        val result = sync(setup.config, setup.filesDir).getOrThrow()

        val copy = File(setup.workspaceDir, result.conflictCopies.single())
        assertEquals("typed meanwhile", copy.readText())
        assertEquals("from elsewhere", File(setup.workspaceDir, "Inbox/shared.md").readText())
    }

    @Test
    fun saveDuringPush_staysAndGoesWithTheNextSync() = runTest {
        val setup = clonedWorkspace()
        save(setup, "Inbox/first.md", "first")
        var saved = false
        val sync = syncWith(
            duringPush = {
                if (!saved) save(setup, "Inbox/second.md", "second")
                saved = true
            }
        )

        sync(setup.config, setup.filesDir).getOrThrow()
        val next = sync(setup.config, setup.filesDir).getOrThrow()

        assertTrue(next.pushed)
        assertEquals("second", File(cloneRemote(setup, "after-push"), "Inbox/second.md").readText())
    }

    @Test
    fun aDeletedNoteOutsideTheInbox_isDeletedOnTheRemote() = runTest {
        val setup = clonedWorkspace()
        save(setup, "Projects/plan.md", "plan")
        syncWith()(setup.config, setup.filesDir).getOrThrow()
        delete(setup, "Projects/plan.md")

        assertTrue(syncWith()(setup.config, setup.filesDir).getOrThrow().pushed)

        val remote = cloneRemote(setup, "after-delete")
        assertFalse(File(remote, "Projects/plan.md").exists())
        assertTrue(File(remote, "Inbox/shared.md").exists())
    }

    @Test
    fun aNoteChangedElsewhereMeanwhile_comesBackInsteadOfBeingLost() = runTest {
        val setup = clonedWorkspace()
        pushFromElsewhere(setup, "Inbox/shared.md", "from elsewhere")
        delete(setup, "Inbox/shared.md")

        val result = syncWith()(setup.config, setup.filesDir).getOrThrow()

        assertEquals("from elsewhere", File(setup.workspaceDir, "Inbox/shared.md").readText())
        assertTrue(result.conflictCopies.isEmpty())
        val remote = cloneRemote(setup, "after-conflict")
        assertEquals("from elsewhere", File(remote, "Inbox/shared.md").readText())
    }

    private fun syncWith(duringFetch: () -> Unit = {}, duringPush: () -> Unit = {}): ManualSyncNow {
        var fetched = false
        val remoteSync = object : RemoteSyncRepository by jgit {
            override fun fetch(workingDir: File, httpsToken: String?): Result<Unit> =
                jgit.fetch(workingDir, httpsToken).also {
                    // Only the first: the fetch after a push is a later moment.
                    if (!fetched) duringFetch()
                    fetched = true
                }

            override fun push(workingDir: File, branch: String, httpsToken: String?): Result<Unit> {
                duringPush()
                return jgit.push(workingDir, branch, httpsToken)
            }
        }
        return ManualSyncNow(
            remoteSyncRepository = remoteSync,
            credentialStore = FakeCredentialStore(),
            registryCache = NoteRegistryCache(FileNoteRegistryRepository()),
            loadSyncStatus = LoadSyncStatus(remoteSync),
            gitSyncMutex = mutex
        )
    }

    /** Fails after a few seconds if the sync holds the worktree lock across the network. */
    private fun save(setup: Setup, path: String, text: String) = runBlocking {
        withTimeout(5_000) {
            writes.write(setup.config, setup.filesDir, NotePath(path), text).getOrThrow()
        }
    }

    private fun delete(setup: Setup, path: String) = runBlocking {
        writes.delete(setup.config, setup.filesDir, NotePath(path)).getOrThrow()
    }

    private fun pushFromElsewhere(setup: Setup, path: String, text: String) {
        val producer = cloneRemote(setup, "producer")
        gitRepo.writeFile(producer, path, text).getOrThrow()
        gitRepo.stageAll(producer).getOrThrow()
        gitRepo.commit(producer, "Remote change").getOrThrow()
        gitRepo.push(producer).getOrThrow()
    }

    private fun cloneRemote(setup: Setup, name: String): File {
        val directory = temp.newFolder(name)
        gitRepo.cloneFrom(setup.remoteUri, directory).getOrThrow()
        return directory
    }

    private class Setup(
        val filesDir: File,
        val workspaceDir: File,
        val remoteUri: String,
        val config: WorkspaceConfig
    )

    private fun clonedWorkspace(): Setup {
        val remoteUri = TestGitRepos.fileUri(
            TestGitRepos.initBareRemote(File(temp.root, "bare.git"))
        )
        val seed = temp.newFolder("seed")
        gitRepo.cloneFrom(remoteUri, seed).getOrThrow()
        gitRepo.writeFile(seed, "Inbox/shared.md", "seed").getOrThrow()
        gitRepo.stageAll(seed).getOrThrow()
        gitRepo.commit(seed, "Seed").getOrThrow()
        gitRepo.push(seed).getOrThrow()
        val branch = gitRepo.status(seed).getOrThrow().branch
        val filesDir = temp.newFolder("files")
        val workspaceDir = File(filesDir, WorkspacePaths.DEFAULT_RELATIVE_PATH)
        gitRepo.cloneFrom(remoteUri, workspaceDir).getOrThrow()
        val config =
            WorkspaceConfig("Test", WorkspacePaths.DEFAULT_RELATIVE_PATH, remoteUri, branch, 0L)
        return Setup(filesDir, workspaceDir, remoteUri, config)
    }
}
