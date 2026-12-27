package com.eskerra.go.data.board

import com.eskerra.go.core.board.BoardConfig
import com.eskerra.go.core.board.BoardNoteColor
import com.eskerra.go.core.board.BoardOrder
import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.BoardFiles
import com.eskerra.go.core.repository.BoardRepository
import com.eskerra.go.core.repository.NoteCommitTimes
import com.eskerra.go.core.vault.VaultVisibility
import com.eskerra.go.data.workspace.WorkspacePaths
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Reads Boards from the working tree. Colors and commit times are kept in memory per file
 * revision, so opening a Board again reads only what changed.
 */
class FileBoardRepository(private val history: NoteCommitTimes) : BoardRepository {

    private data class Revision(val modifiedAt: Long, val size: Long)
    private class Cached<T>(val revision: Revision, val value: T)

    private val colors = ConcurrentHashMap<NoteId, Cached<BoardNoteColor?>>()
    private val times = ConcurrentHashMap<NoteId, Cached<Long>>()
    private val historyMutex = Mutex()

    override suspend fun boardsIn(
        config: WorkspaceConfig,
        filesDir: File,
        directories: Set<String>
    ): List<BoardRef> = withContext(Dispatchers.IO) {
        val root = rootOf(config, filesDir)
        directories.filter { markerOf(root, it) != null }.map(::BoardRef)
    }

    override suspend fun read(
        config: WorkspaceConfig,
        filesDir: File,
        board: BoardRef,
        notes: List<NoteSummary>
    ): BoardFiles? = withContext(Dispatchers.IO) {
        val root = rootOf(config, filesDir)
        val marker = markerOf(root, board.directory) ?: return@withContext null
        BoardFiles(
            order = runCatching { BoardConfig.parse(marker.readText()) }
                .getOrDefault(BoardOrder(isUnreadable = true)),
            colors = notes.mapNotNull { note ->
                colorOf(root, note)?.let { note.id to it }
            }.toMap(),
            knownCommitTimes = notes.mapNotNull { note ->
                times.at(note)?.let { note.id to it.value }
            }.toMap()
        )
    }

    override suspend fun commitTimes(
        config: WorkspaceConfig,
        filesDir: File,
        notes: List<NoteSummary>
    ): Map<NoteId, Long> = withContext(Dispatchers.IO) {
        // One at a time: a reload during a lookup then finds the answers of the first.
        historyMutex.withLock {
            val open = notes.filter { (times.at(it)?.value ?: 0L) == 0L }
            if (open.isNotEmpty()) {
                // Without history the file times remain.
                val found = runCatching {
                    history.lastCommitted(
                        rootOf(config, filesDir),
                        open.mapTo(mutableSetOf()) { it.id.value }
                    )
                }.getOrDefault(emptyMap())
                open.forEach { times[it.id] = Cached(it.revision(), found[it.id.value] ?: 0L) }
            }
            notes.associate { it.id to (times.at(it)?.value ?: 0L) }
        }
    }

    private fun rootOf(config: WorkspaceConfig, filesDir: File): File =
        WorkspacePaths.resolve(filesDir, config.relativePath).getOrThrow()

    private fun markerOf(root: File, directory: String): File? {
        val segments = directory.split('/')
        if (segments.any { it.isEmpty() || VaultVisibility.isExcludedDirectorySegment(it) }) {
            return null
        }
        val folder = File(root, directory)
        if (isPlainFile(File(folder, NOTEFLOW_MARKER))) return null
        return BoardConfig.MARKER_NAMES.map { File(folder, it) }.firstOrNull(::isPlainFile)
    }

    private fun isPlainFile(file: File): Boolean =
        Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS)

    private fun colorOf(root: File, note: NoteSummary): BoardNoteColor? {
        colors.at(note)?.let { return it.value }
        // An unreadable file is a plain card, and is tried again next time.
        val head = runCatching { headOf(File(root, note.id.value)) }.getOrElse { return null }
        return BoardNoteColor.parse(head).also { colors[note.id] = Cached(note.revision(), it) }
    }

    private fun headOf(file: File): String = file.bufferedReader().use { reader ->
        val buffer = CharArray(HEAD_CHARS)
        var length = 0
        while (length < HEAD_CHARS) {
            val read = reader.read(buffer, length, HEAD_CHARS - length)
            if (read < 0) break
            length += read
        }
        String(buffer, 0, length)
    }

    private fun NoteSummary.revision() = Revision(lastModifiedEpochMillis, sizeBytes)

    private fun <T> Map<NoteId, Cached<T>>.at(note: NoteSummary): Cached<T>? =
        this[note.id]?.takeIf { it.revision == note.revision() }

    private companion object {
        const val NOTEFLOW_MARKER = ".flow"
        const val HEAD_CHARS = 16_384
    }
}
