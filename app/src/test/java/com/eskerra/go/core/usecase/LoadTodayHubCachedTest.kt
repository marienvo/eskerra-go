package com.eskerra.go.core.usecase

import com.eskerra.go.core.model.NoteContent
import com.eskerra.go.core.model.NoteContentError
import com.eskerra.go.core.model.NoteContentException
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NotePath
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.NoteContentRepository
import com.eskerra.go.core.repository.NoteflowRepository
import com.eskerra.go.core.todayhub.NoteflowConfig
import com.eskerra.go.core.todayhub.TodayHubFrontmatter
import com.eskerra.go.data.notes.FakeNoteRegistryRepository
import com.eskerra.go.data.notes.FakeNoteRegistrySnapshotStore
import com.eskerra.go.data.notes.NoteRegistryCache
import java.io.File
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

/** A switch must be answered at once, also before the first scan ends and while a sync writes. */
class LoadTodayHubCachedTest {
    private val config = WorkspaceConfig("Test", "vault", null, "main", 1)
    private val filesDir = File(".")
    private val work = NoteId("Work/.flow")
    private val gone = NoteId("Work/Daily/2026-11-04.md")
    private val present = NoteId("Work/Journal/2026-11-04.md")

    private val content = object : NoteContentRepository {
        override suspend fun load(
            config: WorkspaceConfig,
            filesDir: File,
            noteId: NoteId
        ): Result<NoteContent> = if (noteId == gone) {
            Result.failure(NoteContentException(NoteContentError.NotFound))
        } else {
            val path = NotePath.fromRelativePath(noteId.value).getOrThrow()
            Result.success(NoteContent(noteId, path, "# Open"))
        }
    }

    @Test
    fun answersFromTheSnapshotWithoutAScanAndSkipsANoteTheSyncRemoved() = runTest {
        val scans = FakeNoteRegistryRepository()
        val snapshot = NoteRegistry.fromNotes(
            listOf(gone, present).map { NoteSummary(it, "Open", "", false) }
        )
        val cache = NoteRegistryCache(scans, FakeNoteRegistrySnapshotStore(snapshot))
        cache.current(config, filesDir)
        val flows = NoteflowRepository { _, _ ->
            Result.success(
                listOf(NoteflowConfig(work, "Work", emptyList(), TodayHubFrontmatter.Settings()))
            )
        }
        val load = LoadTodayHub(cache, content, flows, { LocalDate(2026, 11, 4) })

        val hub = load.cached(config, filesDir, work)

        assertEquals(work, hub?.activeHubId)
        assertEquals(listOf(present), hub?.datedLinks?.map { it.noteId })
        assertEquals(0, scans.refreshCount)
    }
}
