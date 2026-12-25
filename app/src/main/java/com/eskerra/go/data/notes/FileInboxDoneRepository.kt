package com.eskerra.go.data.notes

import com.eskerra.go.core.inbox.DatedNoteDone
import com.eskerra.go.core.inbox.TokenStrike
import com.eskerra.go.core.model.NotePath
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.NoteToken
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.InboxDoneRepository
import com.eskerra.go.core.repository.NoteDoneRequest
import com.eskerra.go.data.git.GitSyncMutex
import com.eskerra.go.data.workspace.WorkspacePaths
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Replaces a note atomically under the shared sync mutex, and only from its latest bytes. */
class FileInboxDoneRepository(private val syncMutex: GitSyncMutex) : InboxDoneRepository {

    override suspend fun markDone(
        config: WorkspaceConfig,
        filesDir: File,
        request: NoteDoneRequest
    ): Result<List<NoteToken>> {
        var unresolved = emptyList<NoteToken>()
        return rewrite(config, filesDir, request.noteId.value) { target, original ->
            request.dated?.let {
                require(target.isRevision(it)) { "Note changed since it appeared in the inbox" }
            }
            val struck = TokenStrike.apply(
                original,
                request.tokens,
                unchanged = request.listed?.let { target.isRevision(it) } == true
            )
            unresolved = struck.unresolved
            val dated = request.dated ?: return@rewrite struck.markdown
            requireNotNull(
                DatedNoteDone.apply(struck.markdown, dated.fileName.removeSuffix(".md"))
            ) { "Title cannot be marked" }
        }.map { unresolved }
    }

    // Read the time as the scanner does: on Android, File.lastModified() can drop the milliseconds.
    private fun File.isRevision(note: NoteSummary) =
        Files.getLastModifiedTime(toPath()).toMillis() == note.lastModifiedEpochMillis &&
            length() == note.sizeBytes

    private suspend fun rewrite(
        config: WorkspaceConfig,
        filesDir: File,
        relativePath: String,
        edit: (File, String) -> String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        syncMutex.mutex.withLock {
            runCatching {
                val path = NotePath.fromRelativePath(relativePath).getOrThrow().value
                val root = WorkspacePaths.resolve(filesDir, config.relativePath).getOrThrow()
                    .canonicalFile
                val target = File(root, path)
                require(target.absoluteFile == target.canonicalFile) { "Invalid note path" }
                require(Files.isRegularFile(target.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                    "Note missing"
                }
                val originalBytes = target.readBytes()
                val original = originalBytes.toString(Charsets.UTF_8)
                require(original.toByteArray(Charsets.UTF_8).contentEquals(originalBytes)) {
                    "Note is not valid UTF-8"
                }
                val updated = edit(target, original)
                if (updated != original) replace(target, originalBytes, updated)
            }
        }
    }

    private fun replace(target: File, originalBytes: ByteArray, updated: String) {
        val parent = requireNotNull(target.parentFile) { "Missing note directory" }
        val temporary = Files.createTempFile(parent.toPath(), ".done-", ".tmp")
        try {
            Files.write(temporary, updated.toByteArray(Charsets.UTF_8))
            require(target.readBytes().contentEquals(originalBytes)) { "Note changed" }
            Files.move(
                temporary,
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING
            )
        } finally {
            Files.deleteIfExists(temporary)
        }
    }
}
