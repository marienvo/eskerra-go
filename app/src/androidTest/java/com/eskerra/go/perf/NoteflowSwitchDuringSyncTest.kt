package com.eskerra.go.perf

import android.os.Bundle
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.data.workspace.WorkspacePaths
import com.eskerra.go.feature.todayhub.TodayHubUiState
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.lib.CommitBuilder
import org.eclipse.jgit.lib.Constants
import org.eclipse.jgit.lib.PersonIdent
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Switches noteflows while a sync rescans a vault with a long history. */
@RunWith(AndroidJUnit4::class)
class NoteflowSwitchDuringSyncTest : NoteflowPerfTest() {
    @Test
    fun switchDoesNotWaitForTheRescan() {
        commitVaultUnderALongHistory()
        withApp { activity ->
            val hub = hubViewModel(activity)
            val cache = app.syncRuntime.noteRegistryCache
            val config = SyntheticNoteflowVault.config
            runBlocking { cache.refresh(config, app.filesDir).getOrThrow() }
            val slowest = SyntheticNoteflowVault.hubs.drop(1).maxOf { name ->
                val target = NoteId(SyntheticNoteflowVault.flowPath(name))
                runBlocking {
                    val rescan = async(Dispatchers.IO) {
                        val startedAt = SystemClock.uptimeMillis()
                        app.syncRuntime.noteContentCache.evictAll() // What a sync ends with.
                        cache.refresh(config, app.filesDir).getOrThrow()
                        SystemClock.uptimeMillis() - startedAt
                    }
                    Thread.sleep(SCAN_HEAD_START_MS)
                    val startedAt = SystemClock.uptimeMillis()
                    instrumentation.runOnMainSync { hub.selectHub(target) }
                    hub.uiState.first {
                        (it as? TodayHubUiState.Content)?.activeHubId == target
                    }
                    val switchMs = SystemClock.uptimeMillis() - startedAt
                    val status = Bundle()
                    status.putString("sync", "$name switch=$switchMs rescan=${rescan.await()}")
                    instrumentation.sendStatus(0, status)
                    switchMs
                }
            }
            assertTrue("A switch took $slowest ms", slowest <= MAX_SWITCH_MS)
        }
    }

    /** One commit with the vault, then [COMMITS] that touch none of its notes. */
    private fun commitVaultUnderALongHistory() {
        val root = WorkspacePaths.resolve(app.filesDir, SyntheticNoteflowVault.config.relativePath)
            .getOrThrow()
        Git.open(root).use { git ->
            git.add().addFilepattern(".").call()
            val who = PersonIdent("lab", "lab@example.invalid")
            git.commit().setMessage("vault").setAuthor(who).setCommitter(who).setSign(false).call()
            val repository = git.repository
            var tip = repository.resolve(Constants.HEAD)
            val tree = repository.parseCommit(tip).tree.id
            repository.newObjectInserter().use { inserter ->
                repeat(COMMITS) {
                    tip = inserter.insert(
                        CommitBuilder().apply {
                            setTreeId(tree)
                            setParentId(tip)
                            author = who
                            committer = who
                            message = "sync $it"
                        }
                    )
                }
                inserter.flush()
            }
            File(root, ".git/${repository.fullBranch}").writeText("${tip.name}\n")
        }
    }

    private companion object {
        const val COMMITS = 3_000
        const val SCAN_HEAD_START_MS = 20L
        const val MAX_SWITCH_MS = 500L
    }
}
