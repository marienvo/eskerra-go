package com.eskerra.go.core.usecase

import com.eskerra.go.core.inbox.InboxMarkdownFileName
import com.eskerra.go.core.inbox.InboxNotePath
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NotePath
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.NoteContentCachePort
import com.eskerra.go.core.repository.NoteRegistryCachePort
import com.eskerra.go.core.repository.NoteWriteRepository
import java.io.File
import kotlinx.coroutines.CancellationException

/**
 * Moves inbox notes to the inbox of another Noteflow. A taken file name gets a numeric suffix.
 * Reports each completed move, even when another note fails.
 */
class MoveInboxNotes(
    private val writeRepository: NoteWriteRepository,
    private val registry: NoteRegistryCachePort,
    private val contentCache: NoteContentCachePort
) {
    data class Moved(val from: NoteId, val to: NoteId)

    data class Outcome(val moved: List<Moved>, val failed: List<NoteId>, val refreshFailed: Boolean)

    suspend operator fun invoke(
        config: WorkspaceConfig,
        filesDir: File,
        ids: List<NoteId>,
        available: List<NoteSummary>,
        targetHubFolder: String
    ): Outcome {
        val moved = mutableListOf<Moved>()
        val failed = mutableListOf<NoteId>()
        for (id in ids.distinct()) {
            val movable = available.any { it.id == id && it.isInbox } &&
                InboxNotePath.isInboxRelativePath(id.value) &&
                InboxNotePath.inboxHubFolderOf(id.value) != targetHubFolder
            val target = if (movable) move(config, filesDir, id, targetHubFolder) else null
            if (target == null) {
                failed += id
            } else {
                moved += Moved(id, target)
                contentCache.evict(id)
                contentCache.evict(target)
            }
        }
        val refreshFailed = moved.isNotEmpty() &&
            try {
                registry.refresh(config, filesDir).isFailure
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                true
            }
        return Outcome(moved, failed, refreshFailed)
    }

    /** The new id, or null when the note stays where it is. */
    private suspend fun move(
        config: WorkspaceConfig,
        filesDir: File,
        id: NoteId,
        targetHubFolder: String
    ): NoteId? {
        val prefix = InboxNotePath.inboxPrefixFor(targetHubFolder)
        val fileName = id.value.substringAfterLast('/')
        val from = NotePath.fromRelativePath(id.value).getOrNull() ?: return null
        val template = NotePath.fromRelativePath(prefix + fileName).getOrNull() ?: return null
        val occupied = writeRepository.listSiblingNames(config, filesDir, template)
            .getOrNull() ?: return null
        val freeName = InboxMarkdownFileName.pickNextInboxMarkdownFileName(
            fileName.removeSuffix(InboxMarkdownFileName.MARKDOWN_EXTENSION),
            occupied
        )
        val to = NotePath.fromRelativePath(prefix + freeName).getOrNull() ?: return null
        return writeRepository.move(config, filesDir, from, to)
            .fold(onSuccess = { NoteId(to.value) }, onFailure = { null })
    }
}
