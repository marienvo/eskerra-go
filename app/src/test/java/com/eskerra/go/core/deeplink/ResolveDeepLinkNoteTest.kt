package com.eskerra.go.core.deeplink

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NotePath
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.WorkspaceConfig
import org.junit.Assert.assertEquals
import org.junit.Test

class ResolveDeepLinkNoteTest {

    private val resolveNote = ResolveDeepLinkNote()
    private val resolveRepo = ResolveDeepLinkRepository()

    @Test
    fun `opens exact note path match`() {
        val target = summary("General/Plan.md")
        val registry = NoteRegistry.fromNotes(listOf(target, summary("Inbox/Plan.md")))

        val result = resolveNote(registry, NotePath("General/Plan.md"))

        assertEquals(DeepLinkNoteMatch.Found(target), result)
    }

    @Test
    fun `does not fall back to another note with the same filename`() {
        val movedElsewhere = summary("Projects/Plan.md")
        val registry = NoteRegistry.fromNotes(listOf(movedElsewhere))

        val result = resolveNote(registry, NotePath("Inbox/Plan.md"))

        assertEquals(DeepLinkNoteMatch.NotFound, result)
    }

    @Test
    fun `matches repository by both remote URL and branch`() {
        val mainRepo = WorkspaceConfig(
            name = "Notes",
            relativePath = "workspace",
            remoteUri = "https://github.com/Marien/Notes.git",
            branch = "main",
            setupCompletedAtEpochMs = 1L
        )
        val workBranchRepo = WorkspaceConfig(
            name = "Notes Work",
            relativePath = "workspaces/2",
            remoteUri = "https://github.com/Marien/Notes.git",
            branch = "work/2026",
            setupCompletedAtEpochMs = 2L
        )

        val mainHash = DeepLinkContract.computeVaultLinkId(mainRepo.remoteUri, mainRepo.branch)!!
        val workHash = DeepLinkContract.computeVaultLinkId(
            workBranchRepo.remoteUri,
            workBranchRepo.branch
        )!!

        assertEquals(
            DeepLinkRepositoryMatch.Matched(mainRepo),
            resolveRepo(listOf(mainRepo, workBranchRepo), mainHash)
        )
        assertEquals(
            DeepLinkRepositoryMatch.Matched(workBranchRepo),
            resolveRepo(listOf(mainRepo, workBranchRepo), workHash)
        )
        assertEquals(
            DeepLinkRepositoryMatch.NotFound,
            resolveRepo(listOf(mainRepo, workBranchRepo), "0000000000000000")
        )
    }

    private fun summary(path: String) = NoteSummary(
        id = NoteId(path),
        title = path.substringAfterLast('/').removeSuffix(".md"),
        snippet = "",
        isInbox = path.startsWith("Inbox/")
    )
}
