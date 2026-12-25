package com.eskerra.go.data.git

import java.io.File
import java.util.Date
import java.util.TimeZone
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.lib.PersonIdent
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class JGitNoteCommitTimesTest {
    @get:Rule
    val temp = TemporaryFolder()

    private fun Git.commit(root: File, path: String, text: String, atSeconds: Long) {
        File(root, path).apply { parentFile!!.mkdirs() }.writeText(text)
        add().addFilepattern(path).call()
        val who = PersonIdent("t", "t@t", Date(atSeconds * 1000), TimeZone.getTimeZone("UTC"))
        commit().setMessage(path).setAuthor(who).setCommitter(who).setSign(false).call()
    }

    @Test
    fun datesCommittedContentAndSkipsLocalChanges() {
        val root = temp.newFolder()
        Git.init().setDirectory(root).call().use { git ->
            git.commit(root, "Inbox/old.md", "a", 1_000)
            git.commit(root, "Inbox/dirty.md", "b", 2_000)
            git.commit(root, "Inbox/new.md", "c", 3_000)
        }
        File(root, "Inbox/dirty.md").writeText("edited")
        File(root, "Inbox/untracked.md").writeText("x")
        val paths = setOf("old", "dirty", "new", "untracked").map { "Inbox/$it.md" }.toSet()

        val times = JGitNoteCommitTimes().lastCommitted(root, paths)

        assertEquals(mapOf("Inbox/old.md" to 1_000_000L, "Inbox/new.md" to 3_000_000L), times)
    }

    @Test
    fun datesContentOlderThanTheHistoryLimitAtThatLimit() {
        val root = temp.newFolder()
        Git.init().setDirectory(root).call().use { git ->
            git.commit(root, "Inbox/old.md", "a", 1_000)
            git.commit(root, "Inbox/b.md", "b", 2_000)
            git.commit(root, "Inbox/c.md", "c", 3_000)
        }

        val times = JGitNoteCommitTimes(maxCommits = 2).lastCommitted(root, setOf("Inbox/old.md"))

        assertEquals(mapOf("Inbox/old.md" to 2_000_000L), times)
    }
}
