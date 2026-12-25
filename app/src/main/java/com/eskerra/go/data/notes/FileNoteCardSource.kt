package com.eskerra.go.data.notes

import com.eskerra.go.core.attachments.AttachmentPaths
import com.eskerra.go.core.markdown.NoteCard
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.NoteCardSource
import com.eskerra.go.core.repository.NoteContentRepository
import com.eskerra.go.data.workspace.WorkspacePaths
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class FileNoteCardSource(
    private val config: WorkspaceConfig,
    private val filesDir: File,
    private val content: NoteContentRepository = FileNoteContentRepository(),
    private val parseDispatcher: CoroutineDispatcher = Dispatchers.Default
) : NoteCardSource {

    private val cards = ConcurrentHashMap<NoteId, NoteCard>()

    override fun cached(noteId: NoteId): NoteCard? = cards[noteId]

    override suspend fun load(noteId: NoteId): NoteCard? {
        val markdown = content.load(config, filesDir, noteId).getOrNull()?.markdown ?: return null
        return withContext(parseDispatcher) {
            val card = NoteCard.derive(markdown)
            card.copy(imageSrc = card.imageSrc?.let { loadableImage(noteId, it) })
        }.also { cards[noteId] = it }
    }

    /** A URL the image loader can open, or `null` for a missing or unsupported file. */
    private fun loadableImage(noteId: NoteId, src: String): String? =
        when (val target = AttachmentPaths.resolveVaultImageLoadTarget(noteId, src)) {
            is AttachmentPaths.ResolvedImageSrc.Remote -> target.url
            is AttachmentPaths.ResolvedImageSrc.Local ->
                WorkspacePaths.resolve(filesDir, config.relativePath).getOrNull()
                    ?.let { File(it, target.vaultRelativePath) }
                    ?.takeIf { it.isFile && !AttachmentPaths.isSvgPath(it.name) }
                    ?.toURI()?.toString()
            is AttachmentPaths.ResolvedImageSrc.Unresolvable -> null
        }
}
