package com.eskerra.go.data.notes

import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.NoteRegistryRepository
import com.eskerra.go.data.workspace.WorkspacePaths
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CoalescingNoteRegistryRepositoryTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val config = WorkspaceConfig(
        name = "My Notes",
        relativePath = WorkspacePaths.DEFAULT_RELATIVE_PATH,
        remoteUri = null,
        branch = "master",
        setupCompletedAtEpochMs = 1_700_000_000_000L
    )

    @Test
    fun refresh_forwardsPreviousRegistryToDelegate() = runTest {
        val filesDir = temp.newFolder("files")
        val previous = NoteRegistry.fromNotes(emptyList())
        val delegate = FakeNoteRegistryRepository()
        val repository = CoalescingNoteRegistryRepository(delegate)

        repository.refresh(config, filesDir, previous)

        assertEquals(previous, delegate.lastPreviousRegistry)
    }

    @Test
    fun refresh_coalescesConcurrentCallsForSameWorkspace() = runTest {
        val filesDir = temp.newFolder("files")
        val delegate = FakeNoteRegistryRepository(refreshDelayMs = 200)
        val repository = CoalescingNoteRegistryRepository(delegate)

        coroutineScope {
            val first = async { repository.refresh(config, filesDir) }
            delay(50)
            val second = async { repository.refresh(config, filesDir) }
            assertEquals(first.await(), second.await())
        }

        assertEquals(1, delegate.refreshCount)
    }

    @Test
    fun refresh_sequentialCallsEachScanAgain() = runTest {
        val filesDir = temp.newFolder("files")
        val delegate = FakeNoteRegistryRepository()
        val repository = CoalescingNoteRegistryRepository(delegate)

        repository.refresh(config, filesDir)
        repository.refresh(config, filesDir)

        assertEquals(2, delegate.refreshCount)
    }

    @Test
    fun refresh_delegatesToUnderlyingRepository() = runTest {
        val filesDir = temp.newFolder("files")
        val workspaceDir = File(filesDir, WorkspacePaths.DEFAULT_RELATIVE_PATH)
        workspaceDir.mkdirs()
        File(workspaceDir, "Inbox").mkdirs()
        File(workspaceDir, "Inbox/hello.md").writeText("# Hello\n\nBody.")

        val repository = CoalescingNoteRegistryRepository(FileNoteRegistryRepository())
        val result = repository.refresh(config, filesDir)

        assertTrue(result.isSuccess)
        assertEquals(1, result.getOrThrow().inboxSummaries.size)
    }

    @Test
    fun refresh_earlyConcurrentJoinCoalescesToSingleScan() = runTest {
        val filesDir = temp.newFolder("files")
        val delegate = FakeNoteRegistryRepository(refreshDelayMs = 100)
        val repository = CoalescingNoteRegistryRepository(delegate)

        coroutineScope {
            val first = async { repository.refresh(config, filesDir) }
            val second = async { repository.refresh(config, filesDir) }
            first.await()
            second.await()
        }

        assertEquals(1, delegate.refreshCount)
    }

    @Test
    fun refresh_lateJoinAfterInFlightStartRunsSecondScan() = runBlocking {
        val filesDir = temp.newFolder("files")
        val delegate = FakeNoteRegistryRepository(refreshDelayMs = 100)
        val repository = CoalescingNoteRegistryRepository(delegate)

        val first = async { repository.refresh(config, filesDir) }
        delay(60)
        val second = async { repository.refresh(config, filesDir) }
        first.await()
        second.await()

        assertEquals(2, delegate.refreshCount)
    }

    @Test
    fun refresh_waiterGetsResultWhenOwnerCancelled() = runTest {
        val filesDir = temp.newFolder("files")
        val delegate = FakeNoteRegistryRepository(refreshDelayMs = 150)
        val repository = CoalescingNoteRegistryRepository(delegate)

        val waiter = async {
            delay(30)
            repository.refresh(config, filesDir)
        }
        val owner = launch {
            try {
                repository.refresh(config, filesDir)
            } catch (_: CancellationException) {
            }
        }
        delay(80)
        owner.cancel()
        assertTrue(waiter.await().isSuccess)
        assertEquals(1, delegate.refreshCount)
    }

    /**
     * On `Dispatchers.Main.immediate` completing the scan resumes a waiter inside that very call.
     * The waiter must not find the finished scan again, or it rejoins it forever and freezes the UI.
     */
    @Test(timeout = 10_000)
    fun refresh_lateWaiterResumedInlineByTheOwnerFinishes() {
        val filesDir = temp.newFolder("files")
        val delegate = object : NoteRegistryRepository {
            val scans = AtomicInteger()

            override suspend fun refresh(
                config: WorkspaceConfig,
                filesDir: File,
                previousRegistry: NoteRegistry?
            ): Result<NoteRegistry> = withContext(Dispatchers.IO) {
                scans.incrementAndGet()
                delay(150)
                Result.success(NoteRegistry.fromNotes(emptyList()))
            }
        }
        val repository = CoalescingNoteRegistryRepository(delegate)

        ImmediateDispatcher().use { main ->
            runBlocking {
                val owner = async(main) { repository.refresh(config, filesDir) }
                delay(80)
                val waiter = async(main) { repository.refresh(config, filesDir) }

                assertTrue(owner.await().isSuccess)
                assertTrue(waiter.await().isSuccess)
            }
        }

        assertEquals(2, delegate.scans.get())
    }

    /** Runs inline when already on its own thread, like `Dispatchers.Main.immediate`. */
    private class ImmediateDispatcher :
        CoroutineDispatcher(),
        AutoCloseable {
        private lateinit var thread: Thread
        private val executor = Executors.newSingleThreadExecutor { task ->
            Thread(task, "immediate-main").apply { isDaemon = true }.also { thread = it }
        }.also { it.submit {}.get() }

        override fun isDispatchNeeded(context: CoroutineContext) = Thread.currentThread() != thread

        override fun dispatch(context: CoroutineContext, block: Runnable) = executor.execute(block)

        override fun close() {
            executor.shutdown()
        }
    }
}
