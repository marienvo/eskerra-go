package com.eskerra.go.core.usecase

import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.data.credentials.FakeCredentialStore
import com.eskerra.go.data.git.GitSyncMutex
import com.eskerra.go.data.git.JGitWorkspaceRepository
import com.eskerra.go.data.workspace.DefaultWorkspaceSetupCompletion
import com.eskerra.go.data.workspace.DefaultWorkspaceSetupRepository
import com.eskerra.go.data.workspace.FakeWorkspaceStore
import com.eskerra.go.data.workspace.WorkspacePaths
import com.eskerra.go.data.workspace.WorkspaceSetupMode
import com.eskerra.go.data.workspace.repositoryA
import com.eskerra.go.data.workspace.repositoryB
import java.io.File
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Adding, switching and removing repositories, on real directories. */
class RepositoryLifecycleTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val git = JGitWorkspaceRepository()
    private val store = FakeWorkspaceStore()
    private val credentials = FakeCredentialStore()
    private val locks = GitSyncMutex()
    private val events = mutableListOf<String>()
    private val filesDir get() = temp.root

    private val switch = SwitchRepository(
        workspaceStore = store,
        gitSyncMutex = locks,
        activateCaches = { events += "caches ${it.name}" },
        silence = { events += "silence ${it.name}" }
    )

    private fun remove(vararg forget: suspend (WorkspaceConfig) -> Unit) =
        RemoveRepository(store, locks, forget.toList())

    private val add = DefaultWorkspaceSetupCompletion(
        setupRepository =
        DefaultWorkspaceSetupRepository(git) { WorkspacePaths.newRelativePath() },
        workspaceStore = store,
        credentialStore = credentials,
        gitSyncMutex = locks,
        addsRepository = true
    )

    private fun directoryOf(config: WorkspaceConfig) = File(filesDir, config.relativePath)

    @Before
    fun createRepositories() = runBlocking {
        listOf(repositoryA, repositoryB).forEach {
            git.initOrOpen(directoryOf(it).apply { mkdirs() }).getOrThrow()
            store.save(it)
        }
    }

    @Test
    fun switchingSilencesThePreviousRepository() = runBlocking {
        val result = switch(repositoryB.relativePath, filesDir)

        assertEquals(repositoryB, result.getOrThrow())
        assertEquals(repositoryB, store.read())
        assertEquals(listOf("caches B", "silence A"), events)
    }

    /** Otherwise the app would show one repository while another is stored as the active one. */
    @Test
    fun aStoredSwitchSucceedsAlsoWhenSilencingFails() = runBlocking {
        val failing = SwitchRepository(store, locks, {}, { error("disk") })

        assertEquals(repositoryB, failing(repositoryB.relativePath, filesDir).getOrThrow())
        assertEquals(repositoryB, store.read())
    }

    @Test
    fun switchingToTheActiveRepositoryChangesNothing() = runBlocking {
        switch(repositoryA.relativePath, filesDir).getOrThrow()

        assertTrue(events.isEmpty())
    }

    @Test
    fun aDamagedRepositoryDoesNotBecomeActive() = runBlocking {
        File(directoryOf(repositoryB), ".git").deleteRecursively()

        assertTrue(switch(repositoryB.relativePath, filesDir).isFailure)

        assertEquals(repositoryA, store.read())
        assertTrue(events.isEmpty())
    }

    /** `mutex` protects the working tree and notification delivery; `syncRun` is the network. */
    @Test
    fun switchingWaitsForLocalWorkButNotForTheNetwork() = runBlocking {
        locks.syncRun.withLock {
            withTimeout(5_000) { switch(repositoryB.relativePath, filesDir).getOrThrow() }
        }
        locks.mutex.lock()
        val waiting = async { switch(repositoryA.relativePath, filesDir) }
        assertNull(withTimeoutOrNull(100) { waiting.join() })
        locks.mutex.unlock()
        withTimeout(5_000) { waiting.await().getOrThrow() }
        assertEquals(repositoryA, store.read())
    }

    @Test
    fun theActiveRepositoryIsNotRemoved() = runBlocking {
        val forgotten = mutableListOf<String>()

        val result = remove({ forgotten += it.name })(repositoryA.relativePath, filesDir)

        assertTrue(result.isFailure)
        assertTrue(directoryOf(repositoryA).isDirectory)
        assertTrue(forgotten.isEmpty())
        assertEquals(2, store.readAll().all.size)
    }

    @Test
    fun removingDeletesThatRepositoryOnly_alsoWhenOneStepFails() = runBlocking {
        val forgotten = mutableListOf<String>()

        remove({ error("disk") }, { forgotten += it.name })(repositoryB.relativePath, filesDir)
            .getOrThrow()

        assertEquals(listOf("B"), forgotten)
        assertEquals(listOf(repositoryA), store.readAll().all)
        assertFalse(directoryOf(repositoryB).exists())
        assertTrue(File(directoryOf(repositoryA), ".git").isDirectory)
    }

    @Test
    fun anAddedRepositoryGetsItsOwnDirectoryAndIsNotActive() = runBlocking {
        File(directoryOf(repositoryA), "note.md").writeText("mine")

        val added = addLocal("C").getOrThrow()

        assertTrue(WorkspacePaths.isAdded(added.relativePath))
        assertNotEquals(repositoryB.relativePath, added.relativePath)
        assertTrue(WorkspacePaths.isValidGitWorkspace(directoryOf(added)))
        assertEquals(repositoryA, store.read())
        assertEquals("mine", File(directoryOf(repositoryA), "note.md").readText())
    }

    @Test
    fun aFailedCloneRegistersNothing() = runBlocking {
        val result = add.completeAndPersist(
            WorkspaceSetupMode.Clone,
            "C",
            "main",
            "file://${filesDir.path}/no-such-remote.git",
            null,
            filesDir
        )

        assertTrue(result.isFailure)
        assertEquals(listOf(repositoryA, repositoryB), store.readAll().all)
    }

    @Test
    fun addingClearsWhatAnInterruptedCloneLeftBehind() = runBlocking {
        val abandoned = File(filesDir, "workspaces/abandoned").apply { mkdirs() }
        File(abandoned, "half").writeText("x")

        addLocal("C").getOrThrow()

        assertFalse(abandoned.exists())
        assertTrue(directoryOf(repositoryB).isDirectory)
    }

    private suspend fun addLocal(name: String) = add.completeAndPersist(
        WorkspaceSetupMode.InitializeLocal,
        name,
        "",
        null,
        null,
        filesDir
    )
}
