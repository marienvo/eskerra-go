package com.eskerra.go

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.notifications.NotificationEvent
import com.eskerra.go.core.notifications.NotificationEventType
import com.eskerra.go.data.notifications.NotificationDelivery
import com.eskerra.go.data.sync.SyncRuntimeProvider
import com.eskerra.go.data.workspace.WorkspacePaths
import java.io.File
import kotlinx.coroutines.runBlocking
import org.eclipse.jgit.api.Git
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Switching and removing through the UI, with real remotes, WorkManager and notifications.
 *
 * Replaces the repositories of the installed app, so it only runs in the lab testbed package.
 */
@RunWith(AndroidJUnit4::class)
class SeveralRepositoriesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val runtime by lazy { (context as SyncRuntimeProvider).syncRuntime }
    private val base = File(context.cacheDir, "several-${System.nanoTime()}")
    private val notifications by lazy {
        context.getSystemService(NotificationManager::class.java)
    }
    private lateinit var first: WorkspaceConfig
    private lateinit var second: WorkspaceConfig

    @Before
    fun seedTwoRepositories() {
        assumeTrue(context.packageName == TESTBED_PACKAGE)
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        leaveOnlyTheFirst()
        first = seed("Alpha", WorkspacePaths.DEFAULT_RELATIVE_PATH)
        second = seed("Beta", WorkspacePaths.newRelativePath())
    }

    @After
    fun leaveOnlyTheFirst() {
        if (context.packageName != TESTBED_PACKAGE) return
        runBlocking {
            val store = runtime.workspaceStore
            val stored = store.readAll()
            if (stored.find(WorkspacePaths.DEFAULT_RELATIVE_PATH) == null) return@runBlocking
            store.setActive(WorkspacePaths.DEFAULT_RELATIVE_PATH)
            stored.all.filter { WorkspacePaths.isAdded(it.relativePath) }.forEach {
                store.remove(it.relativePath)
                directoryOf(it).deleteRecursively()
            }
        }
    }

    @Test
    fun aNoteWrittenJustBeforeASwitchIsStillPushed() {
        ActivityScenario.launch(MainActivity::class.java).use {
            click("More")
            File(directoryOf(first), "Inbox/late.md").writeText("# Late\n")
            deliver(first)
            assertTrue("no notification to withdraw", await { shown().isNotEmpty() })

            click("Repositories")
            click(second.name)

            assertTrue("not switched", await { active() == second })
            assertTrue("notification stayed", await { shown().isEmpty() })
            assertTrue("not pushed", await { "Inbox/late.md" in pathsOnRemote(first) })
            assertFalse("Inbox/late.md" in pathsOnRemote(second))
        }
    }

    @Test
    fun aRemovedRepositoryLeavesTheDeviceButNotItsRemote() {
        ActivityScenario.launch(MainActivity::class.java).use {
            click("More")
            click("Repositories")
            click("Remove ${second.name}")
            assertTrue("no question", await { find("Every note is pushed", prefix = true) != null })
            click("Remove")

            assertTrue("files stayed", await { !directoryOf(second).exists() })
            assertEquals(listOf(first), runBlocking { runtime.workspaceStore.readAll().all })
            assertTrue(directoryOf(first).isDirectory)
            assertTrue("Inbox/seed.md" in pathsOnRemote(second))
        }
    }

    private fun seed(name: String, relativePath: String): WorkspaceConfig {
        val remote = File(base, "$name.git")
        Git.init().setBare(true).setInitialBranch("main").setDirectory(remote).call().close()
        val uri = "file://${remote.absolutePath}"
        val author = File(base, "$name-author")
        Git.cloneRepository().setURI(uri).setDirectory(author).call().use { git ->
            File(author, "Inbox").mkdirs()
            File(author, "Inbox/seed.md").writeText("# Seed of $name\n")
            git.add().addFilepattern(".").call()
            git.commit().setMessage("seed").setAuthor("t", "t@example.invalid")
                .setCommitter("t", "t@example.invalid").setSign(false).call()
            git.push().setRemote("origin").add("HEAD:refs/heads/main").call()
        }
        val config = WorkspaceConfig(name, relativePath, uri, "main", System.currentTimeMillis())
        directoryOf(config).deleteRecursively()
        Git.cloneRepository().setURI(uri).setDirectory(directoryOf(config)).call().close()
        runBlocking { runtime.workspaceStore.save(config) }
        return config
    }

    private fun directoryOf(config: WorkspaceConfig) = File(context.filesDir, config.relativePath)

    private fun active() = runBlocking { runtime.workspaceStore.read() }

    private fun pathsOnRemote(config: WorkspaceConfig): List<String> {
        val check = File(base, "check-${System.nanoTime()}")
        Git.cloneRepository().setURI(config.remoteUri).setDirectory(check).call().close()
        return check.walk().filter { it.isFile }.map { it.relativeTo(check).path }.toList()
    }

    private fun deliver(config: WorkspaceConfig) = assertTrue(
        NotificationDelivery(context).deliver(
            listOf(
                NotificationEvent("k", "Inbox/seed.md", NotificationEventType.INBOX, 0, "Seed")
            ),
            config.relativePath
        )
    )

    private fun shown() = notifications.activeNotifications.filter {
        it.notification.channelId == NotificationDelivery.CHANNEL_ID
    }

    private fun find(label: String, prefix: Boolean = false): AccessibilityNodeInfo? {
        fun matches(text: CharSequence?) = when {
            text == null -> false
            prefix -> text.startsWith(label)
            else -> text.toString() == label
        }
        fun search(node: AccessibilityNodeInfo): AccessibilityNodeInfo? =
            if (matches(node.contentDescription) || matches(node.text)) {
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

    private fun click(label: String) {
        assertTrue("missing: $label", await { find(label) != null })
        val clicked = await {
            var node = find(label)
            while (node != null && !node.isClickable) node = node.parent
            node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        }
        assertTrue("not clickable: $label", clicked)
    }

    private companion object {
        const val TESTBED_PACKAGE = "com.eskerra.go.lab.testbed"
    }
}
