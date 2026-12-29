package com.eskerra.go

import android.content.Context
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.eskerra.go.core.model.DurableSyncStatus
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.data.sync.SyncRuntimeProvider
import com.eskerra.go.data.workspace.WorkspacePaths
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.eclipse.jgit.api.Git
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * ViewModels survive an Activity recreate (rotation, theme, font size); the composition does not.
 * Nothing a ViewModel holds may therefore point back into the composition that created it.
 *
 * Replaces the workspace of the installed app, so it only runs in the lab testbed package.
 */
@RunWith(AndroidJUnit4::class)
class StaleUiAfterRecreateTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val runtime by lazy { (context as SyncRuntimeProvider).syncRuntime }
    private val base = File(context.cacheDir, "recreate-${System.nanoTime()}")
    private val remoteDir = File(base, "remote.git")
    private lateinit var author: Git
    private lateinit var workspace: File

    @Before
    fun seedSyntheticWorkspace() {
        assumeTrue(context.packageName == TESTBED_PACKAGE)
        Git.init().setBare(true).setInitialBranch("main").setDirectory(remoteDir).call().close()
        val uri = "file://${remoteDir.absolutePath}"
        author = Git.cloneRepository().setURI(uri).setDirectory(File(base, "author")).call()
        commit(".flow", """{"version":1,"title":"Recreate"}""")
        push("# Today\n")
        workspace = WorkspacePaths
            .resolve(context.filesDir, WorkspacePaths.DEFAULT_RELATIVE_PATH)
            .getOrThrow()
        workspace.deleteRecursively()
        Git.cloneRepository().setURI(uri).setDirectory(workspace).call().close()
        runBlocking {
            runtime.workspaceStore.save(
                WorkspaceConfig(
                    "Recreate",
                    WorkspacePaths.DEFAULT_RELATIVE_PATH,
                    uri,
                    "main",
                    System.currentTimeMillis()
                )
            )
        }
    }

    @Test
    fun syncAfterRecreateRefreshesTheHub() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            awaitNode(UNFINISHED)
            Thread.sleep(SETTLE_MS)
            scenario.recreate()
            Thread.sleep(SETTLE_MS)

            push("# Today ✅\n")
            sync()

            assertTrue("hub still shows the old note", await { find(UNFINISHED) == null })
        }
    }

    @Test
    fun readStatusToggledAfterRecreateIsWritten() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            click(UNFINISHED)
            awaitNode(MARK_READ)
            Thread.sleep(SETTLE_MS)
            scenario.recreate()
            Thread.sleep(SETTLE_MS)

            click(MARK_READ)

            val note = File(workspace, NOTE_PATH)
            assertTrue("read status was not written", await { "✅" in note.readText() })
        }
    }

    private fun commit(path: String, text: String) {
        File(author.repository.workTree, path).apply { parentFile!!.mkdirs() }.writeText(text)
        author.add().addFilepattern(".").call()
        author.commit().setMessage(path).setAuthor("t", "t@example.invalid")
            .setCommitter("t", "t@example.invalid").setSign(false).call()
    }

    private fun push(note: String) {
        commit(NOTE_PATH, note)
        author.push().setRemote("origin").add("HEAD:refs/heads/main").call()
    }

    private fun sync() = runBlocking {
        val generation = runtime.syncStates.of(
            WorkspacePaths.DEFAULT_RELATIVE_PATH
        ).markGenerationRequested()
        runtime.vaultSyncScheduler.scheduleSync()
        withTimeout(60_000) {
            runtime.syncStates.of(WorkspacePaths.DEFAULT_RELATIVE_PATH).record.first {
                it.completedGeneration >= generation && it.status is DurableSyncStatus.Synced
            }
        }
    }

    // Read through the accessibility tree: the Compose test clock never idles on the sync spinner.
    private fun find(description: String): AccessibilityNodeInfo? {
        fun search(node: AccessibilityNodeInfo): AccessibilityNodeInfo? =
            if (node.contentDescription?.toString() == description) {
                node
            } else {
                (0 until node.childCount).firstNotNullOfOrNull { node.getChild(it)?.let(::search) }
            }
        return InstrumentationRegistry.getInstrumentation().uiAutomation
            .rootInActiveWindow?.let(::search)
    }

    private fun await(condition: () -> Boolean): Boolean {
        repeat(40) {
            if (condition()) return true
            Thread.sleep(500)
        }
        return false
    }

    private fun awaitNode(description: String) =
        assertTrue("missing: $description", await { find(description) != null })

    private fun click(description: String) {
        awaitNode(description)
        var node = find(description)
        while (node != null && !node.isClickable) node = node.parent
        assertTrue(
            "not clickable: $description",
            node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        )
    }

    private companion object {
        const val TESTBED_PACKAGE = "com.eskerra.go.lab.testbed"
        const val NOTE_PATH = "Daily/2026-01-01.md"

        /** The kind icon of the unread note's inbox row. */
        const val UNFINISHED = "Dated note"
        const val MARK_READ = "Mark as read"
        const val SETTLE_MS = 5_000L
    }
}
