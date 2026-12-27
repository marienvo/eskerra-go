package com.eskerra.go.data.git

import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.UnpushedNotes
import com.eskerra.go.data.workspace.WorkspacePaths
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.diff.DiffEntry
import org.eclipse.jgit.lib.Repository
import org.eclipse.jgit.revwalk.RevWalk
import org.eclipse.jgit.revwalk.filter.RevFilter
import org.eclipse.jgit.treewalk.TreeWalk
import org.eclipse.jgit.treewalk.filter.TreeFilter

/** Counts markdown files that are uncommitted or committed but not on the remote. Read-only. */
class UnpushedNoteCounter : UnpushedNotes {

    override suspend fun count(config: WorkspaceConfig, filesDir: File): Int? =
        withContext(Dispatchers.IO) {
            runCatching {
                val dir = WorkspacePaths.resolve(filesDir, config.relativePath).getOrThrow()
                Git.open(dir).use { git ->
                    val status = git.status().call()
                    val paths = status.uncommittedChanges + status.untracked +
                        committedSinceRemote(git.repository, config.branch.trim())
                    paths.count { it.endsWith(".md") }
                }
            }.getOrNull()
        }

    private fun committedSinceRemote(repository: Repository, branch: String): Set<String> {
        val head = repository.resolve("HEAD") ?: return emptySet()
        val remote = repository.resolve("refs/remotes/origin/$branch") ?: return emptySet()
        RevWalk(repository).use { walk ->
            val local = walk.parseCommit(head)
            walk.revFilter = RevFilter.MERGE_BASE
            walk.markStart(local)
            walk.markStart(walk.parseCommit(remote))
            // Since the common ancestor, so changes that only the remote has do not count.
            val base = walk.next() ?: return emptySet()
            walk.reset()
            walk.revFilter = RevFilter.ALL
            TreeWalk(repository).use { trees ->
                trees.addTree(walk.parseCommit(base).tree)
                trees.addTree(walk.parseCommit(local).tree)
                trees.isRecursive = true
                trees.filter = TreeFilter.ANY_DIFF
                return DiffEntry.scan(trees).mapTo(mutableSetOf()) {
                    if (it.changeType == DiffEntry.ChangeType.DELETE) it.oldPath else it.newPath
                }
            }
        }
    }
}
