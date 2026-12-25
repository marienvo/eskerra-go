package com.eskerra.go.data.notes

import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.NoteCommitTimes
import com.eskerra.go.core.repository.NoteRegistryRepository
import com.eskerra.go.data.workspace.WorkspacePaths
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Adds commit times to the notes an inbox can date: inbox and dated notes. The scanner keeps a
 * known time while a file is unchanged, so history is read only for new and changed ones.
 */
class CommitTimeNoteRegistryRepository(
    private val delegate: NoteRegistryRepository,
    private val commitTimes: NoteCommitTimes
) : NoteRegistryRepository {

    override suspend fun refresh(
        config: WorkspaceConfig,
        filesDir: File,
        previousRegistry: NoteRegistry?
    ): Result<NoteRegistry> = delegate.refresh(config, filesDir, previousRegistry)
        .map { dated(config, filesDir, it) }

    override suspend fun refreshFresh(
        config: WorkspaceConfig,
        filesDir: File,
        previousRegistry: NoteRegistry?
    ): Result<NoteRegistry> = delegate.refreshFresh(config, filesDir, previousRegistry)
        .map { dated(config, filesDir, it) }

    private suspend fun dated(
        config: WorkspaceConfig,
        filesDir: File,
        registry: NoteRegistry
    ): NoteRegistry = withContext(Dispatchers.IO) {
        val wanted = registry.notes.filter { it.committedAtEpochMillis == 0L && canBeDated(it) }
        if (wanted.isEmpty()) return@withContext registry
        // Without history the file times remain.
        val times = runCatching {
            val workspace = WorkspacePaths.resolve(filesDir, config.relativePath).getOrThrow()
            commitTimes.lastCommitted(workspace, wanted.mapTo(mutableSetOf()) { it.id.value })
        }.getOrDefault(emptyMap())
        if (times.isEmpty()) return@withContext registry
        NoteRegistry(
            registry.notes.map { note ->
                times[note.id.value]?.let { note.copy(committedAtEpochMillis = it) } ?: note
            }
        )
    }

    private fun canBeDated(note: NoteSummary): Boolean =
        note.isInbox || datedName.matches(note.fileName)

    private companion object {
        val datedName = Regex("""\d{4}-\d{2}-\d{2}\.md""")
    }
}
