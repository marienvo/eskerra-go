package com.eskerra.go.data.notes

import com.eskerra.go.core.inbox.InboxNotePath
import com.eskerra.go.core.inbox.InboxNotePreview
import com.eskerra.go.core.inbox.NoteTokens
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteIndexError
import com.eskerra.go.core.model.NoteIndexException
import com.eskerra.go.core.model.NotePath
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.vault.VaultVisibility
import com.eskerra.go.data.perf.ColdStartTrace
import java.io.File
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

/** Scans a workspace directory and returns indexed note summaries. */
interface NoteWorkspaceScanner {
    fun scan(workspaceDir: File, previousRegistry: NoteRegistry?): Result<NoteRegistry>
    fun scan(workspaceDir: File): Result<NoteRegistry> = scan(workspaceDir, null)
}

/**
 * Scans a workspace directory for markdown notes and builds a [NoteRegistry].
 * A changed file is read once for its title, snippet and inbox tokens.
 */
class MarkdownNoteScanner : NoteWorkspaceScanner {

    override fun scan(workspaceDir: File, previousRegistry: NoteRegistry?): Result<NoteRegistry> {
        val root = workspaceDir.canonicalFile
        val summaries = mutableListOf<NoteSummary>()
        val previousByPath = previousRegistry?.notes?.associateBy { it.id.value } ?: emptyMap()
        val scanStartedAtMs = ColdStartTrace.sinceStartMs()
        var reReadCount = 0

        try {
            Files.walkFileTree(
                root.toPath(),
                object : SimpleFileVisitor<Path>() {
                    override fun preVisitDirectory(
                        dir: Path,
                        attrs: BasicFileAttributes
                    ): FileVisitResult {
                        val name = dir.fileName.toString()
                        if (VaultVisibility.isExcludedDirectorySegment(name)) {
                            return FileVisitResult.SKIP_SUBTREE
                        }
                        return FileVisitResult.CONTINUE
                    }

                    override fun visitFile(
                        path: Path,
                        attrs: BasicFileAttributes
                    ): FileVisitResult {
                        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                            return FileVisitResult.CONTINUE
                        }

                        val file = path.toFile()
                        if (!isMarkdownFile(file)) return FileVisitResult.CONTINUE
                        if (!VaultVisibility.isEligibleMarkdownFileName(file.name)) {
                            return FileVisitResult.CONTINUE
                        }

                        val relativePath = root.toPath()
                            .relativize(path)
                            .toString()
                            .replace('\\', '/')
                        val notePath = NotePath.fromRelativePath(relativePath).getOrElse { error ->
                            throw NoteIndexException(NoteIndexError.ScanFailed(error.message))
                        }
                        val isInbox = isInboxNote(notePath.value)
                        val mtime = attrs.lastModifiedTime().toMillis()
                        val size = attrs.size()
                        val previous = previousByPath[relativePath]
                        val derived = previous?.takeIf {
                            it.lastModifiedEpochMillis == mtime &&
                                it.sizeBytes == size &&
                                it.derivedVersion == DERIVED_VERSION
                        } ?: derive(file, isInbox).also { reReadCount++ }

                        val snoozedUntil = if (!isInbox) {
                            0L
                        } else if (previous != null &&
                            previous.lastModifiedEpochMillis == mtime &&
                            previous.sizeBytes == size &&
                            previous.snoozedUntilEpochMillis != Long.MIN_VALUE
                        ) {
                            previous.snoozedUntilEpochMillis
                        } else {
                            InboxSnoozeMetadataReader.read(file)
                        }

                        val contentHash = if (!isInbox) {
                            null
                        } else if (previous != null &&
                            previous.lastModifiedEpochMillis == mtime &&
                            previous.sizeBytes == size &&
                            previous.inboxContentSha256 != null
                        ) {
                            previous.inboxContentSha256
                        } else {
                            InboxContentHash.of(file)
                        }

                        summaries += NoteSummary(
                            id = NoteId(notePath.value),
                            title = derived.title,
                            snippet = derived.snippet,
                            isInbox = isInbox,
                            lastModifiedEpochMillis = mtime,
                            sizeBytes = size,
                            snoozedUntilEpochMillis = snoozedUntil,
                            inboxContentSha256 = contentHash,
                            tokens = derived.tokens,
                            derivedVersion = DERIVED_VERSION,
                            committedAtEpochMillis = previous?.takeIf {
                                it.lastModifiedEpochMillis == mtime && it.sizeBytes == size
                            }?.committedAtEpochMillis ?: 0L
                        )
                        return FileVisitResult.CONTINUE
                    }
                }
            )
        } catch (error: NoteIndexException) {
            return Result.failure(error)
        } catch (error: Exception) {
            return Result.failure(
                NoteIndexException(NoteIndexError.ScanFailed(error.message))
            )
        }

        ColdStartTrace.markScan(
            tookMs = ColdStartTrace.sinceStartMs() - scanStartedAtMs,
            visited = summaries.size,
            reRead = reReadCount
        )
        return Result.success(NoteRegistry.fromNotes(summaries))
    }

    private fun isMarkdownFile(file: File): Boolean {
        val name = file.name
        val dotIndex = name.lastIndexOf('.')
        if (dotIndex < 0) return false
        val extension = name.substring(dotIndex + 1)
        return extension.equals(MARKDOWN_EXTENSION, ignoreCase = true) ||
            extension.equals(MARKDOWN_ALT_EXTENSION, ignoreCase = true)
    }

    private fun isInboxNote(relativePath: String): Boolean {
        val parts = relativePath.split('/')
        return when (parts.size) {
            2 -> parts[0] == InboxNotePath.INBOX_DIRECTORY
            3 -> parts[1] == InboxNotePath.INBOX_DIRECTORY
            else -> false
        }
    }

    /** What is read from the file's content. An inbox row takes its title from the preview. */
    private fun derive(file: File, isInbox: Boolean): NoteSummary {
        val markdown = file.readText()
        val preview = InboxNotePreview.derive(markdown.take(PREVIEW_HEAD_CHARS))
        val title = if (isInbox) preview.title else firstH1Line(markdown)
        return NoteSummary(
            id = NoteId(file.name),
            title = title ?: file.nameWithoutExtension,
            snippet = preview.snippet,
            isInbox = isInbox,
            tokens = NoteTokens.scan(markdown)
        )
    }

    private fun firstH1Line(markdown: String): String? = markdown.lineSequence()
        .map { it.trim() }
        .firstOrNull { it.startsWith(H1_PREFIX) && it.length > H1_PREFIX.length }
        ?.removePrefix(H1_PREFIX)
        ?.trim()

    companion object {
        private const val MARKDOWN_EXTENSION = "md"
        private const val MARKDOWN_ALT_EXTENSION = "markdown"
        private const val H1_PREFIX = "# "
        private const val DERIVED_VERSION = 2
        private const val PREVIEW_HEAD_CHARS = 16_384
    }
}
