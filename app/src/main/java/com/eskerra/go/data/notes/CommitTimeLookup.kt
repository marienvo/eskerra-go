package com.eskerra.go.data.notes

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.NoteCommitTimes
import com.eskerra.go.data.workspace.WorkspacePaths
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Finds commit times for the notes an inbox can date: inbox and dated notes. The scanner keeps a
 * known time while a file is unchanged, so only new and changed ones are looked up. Reading a long
 * history takes seconds: never do it while a reader waits for the registry.
 */
class CommitTimeLookup(private val commitTimes: NoteCommitTimes) {

    fun isNeeded(registry: NoteRegistry): Boolean = registry.notes.any(::isUndated)

    /** [registry]'s undated notes that have a commit time, with that time. */
    suspend fun dated(
        config: WorkspaceConfig,
        filesDir: File,
        registry: NoteRegistry
    ): Map<NoteId, NoteSummary> = withContext(Dispatchers.IO) {
        val undated = registry.notes.filter(::isUndated)
        if (undated.isEmpty()) return@withContext emptyMap()
        // Without history the file times remain.
        val times = runCatching {
            val workspace = WorkspacePaths.resolve(filesDir, config.relativePath).getOrThrow()
            commitTimes.lastCommitted(workspace, undated.mapTo(mutableSetOf()) { it.id.value })
        }.getOrDefault(emptyMap())
        undated.mapNotNull { note ->
            times[note.id.value]?.let { note.id to note.copy(committedAtEpochMillis = it) }
        }.toMap()
    }

    private fun isUndated(note: NoteSummary): Boolean = note.committedAtEpochMillis == 0L &&
        (note.isInbox || datedName.matches(note.fileName))

    private companion object {
        val datedName = Regex("""\d{4}-\d{2}-\d{2}\.md""")
    }
}
