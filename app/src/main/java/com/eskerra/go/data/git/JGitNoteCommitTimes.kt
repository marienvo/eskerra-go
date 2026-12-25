package com.eskerra.go.data.git

import com.eskerra.go.core.repository.NoteCommitTimes
import java.io.File
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.lib.Constants
import org.eclipse.jgit.lib.ObjectInserter
import org.eclipse.jgit.lib.Repository
import org.eclipse.jgit.revwalk.RevCommit
import org.eclipse.jgit.revwalk.RevSort
import org.eclipse.jgit.revwalk.RevWalk
import org.eclipse.jgit.treewalk.EmptyTreeIterator
import org.eclipse.jgit.treewalk.TreeWalk
import org.eclipse.jgit.treewalk.filter.AndTreeFilter
import org.eclipse.jgit.treewalk.filter.PathFilterGroup
import org.eclipse.jgit.treewalk.filter.TreeFilter

/** Read-only history lookup; it changes neither the repository nor the working tree. */
class JGitNoteCommitTimes(private val maxCommits: Int = MAX_COMMITS) : NoteCommitTimes {

    override fun lastCommitted(workspaceDir: File, paths: Set<String>): Map<String, Long> =
        Git.open(workspaceDir).use { git ->
            val repository = git.repository
            val head = repository.resolve(Constants.HEAD) ?: return emptyMap()
            RevWalk(repository).use { walk ->
                walk.sort(RevSort.COMMIT_TIME_DESC)
                val tip = walk.parseCommit(head)
                val pending = paths.filterTo(mutableSetOf()) {
                    isCommitted(repository, tip, workspaceDir, it)
                }
                walk.markStart(tip)
                val times = mutableMapOf<String, Long>()
                var seen = 0
                var oldest = tip.commitTime
                while (pending.isNotEmpty() && seen++ < maxCommits) {
                    val commit = walk.next() ?: break
                    oldest = commit.commitTime
                    for (path in changedBy(repository, commit, pending)) {
                        times[path] = commit.commitTime * MILLIS_PER_SECOND
                        pending -= path
                    }
                }
                // Older than the history read: date it at the limit, so it is not looked up again.
                if (seen > maxCommits) {
                    pending.forEach { times[it] = oldest * MILLIS_PER_SECOND }
                }
                times
            }
        }

    private fun isCommitted(
        repository: Repository,
        tip: RevCommit,
        workspaceDir: File,
        path: String
    ): Boolean {
        val committed = TreeWalk.forPath(repository, path, tip.tree)?.use { it.getObjectId(0) }
            ?: return false
        val onDisk = ObjectInserter.Formatter()
            .idFor(Constants.OBJ_BLOB, File(workspaceDir, path).readBytes())
        return committed == onDisk
    }

    /** Those of [paths] whose content in [commit] differs from every parent. */
    private fun changedBy(
        repository: Repository,
        commit: RevCommit,
        paths: Set<String>
    ): List<String> = TreeWalk(repository).use { tree ->
        tree.addTree(commit.tree)
        if (commit.parentCount == 0) tree.addTree(EmptyTreeIterator())
        for (parent in commit.parents) {
            // Parsed on a separate walk: parsing here would disturb the history traversal.
            tree.addTree(RevWalk(repository).use { it.parseCommit(parent).tree })
        }
        tree.isRecursive = true
        tree.filter = AndTreeFilter.create(
            PathFilterGroup.createFromStrings(paths),
            TreeFilter.ANY_DIFF
        )
        buildList {
            while (tree.next()) {
                if ((1 until tree.treeCount).none { tree.idEqual(0, it) }) add(tree.pathString)
            }
        }
    }

    private companion object {
        const val MAX_COMMITS = 5_000
        const val MILLIS_PER_SECOND = 1_000L
    }
}
