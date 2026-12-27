package com.eskerra.go.feature.note

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.eskerra.go.core.markdown.PrefetchLinkTargets
import com.eskerra.go.core.markdown.PreparedMarkdown
import com.eskerra.go.core.markdown.PreparedMarkdownLinks
import com.eskerra.go.core.markdown.VaultMarkdownPreprocess
import com.eskerra.go.core.model.NoteContentError
import com.eskerra.go.core.model.NoteContentException
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteReaderDocument
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.ParsedMarkdownCachePort
import com.eskerra.go.core.todayhub.DatedNoteReadStatus
import com.eskerra.go.core.usecase.LoadNoteForReading
import com.eskerra.go.core.usecase.NotePrefetchScheduler
import com.eskerra.go.core.usecase.SetDatedNoteReadStatus
import com.eskerra.go.data.notes.ParsedMarkdownCache
import com.eskerra.go.data.perf.NoteNavTrace
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class NoteReaderViewModel(
    private val config: WorkspaceConfig,
    private val filesDir: File,
    private val noteId: NoteId,
    private val loadNoteForReading: LoadNoteForReading,
    private val parsedMarkdownCache: ParsedMarkdownCachePort = ParsedMarkdownCache(),
    private val notePrefetchScheduler: NotePrefetchScheduler? = null,
    private val setDatedNoteReadStatus: SetDatedNoteReadStatus? = null,
    private val operationScope: CoroutineScope? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(warmContent() ?: NoteReaderUiState.Loading)
    val uiState: StateFlow<NoteReaderUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var prefetchJob: Job? = null

    /** The links of one version of the note; scrolling only changes their order. */
    private var prefetchTargets: Pair<NoteReaderDocument, PreparedMarkdownLinks.Result>? = null
    private var currentDocument: NoteReaderDocument? = null
    private var currentPreparedBody: PreparedMarkdown? = null

    init {
        NoteNavTrace.log(
            "reader.warm",
            "noteId=${noteId.value} hit=${_uiState.value is NoteReaderUiState.Content}"
        )
        load()
    }

    fun retry() {
        _uiState.value = NoteReaderUiState.Loading
        load()
    }

    /** The note was changed in the app: shows the new version without emptying the screen first. */
    fun refresh() {
        warmContent()?.let { _uiState.value = it }
        load()
    }

    fun toggleDatedNoteReadStatus(onPersisted: () -> Unit = {}) {
        val setReadStatus = setDatedNoteReadStatus ?: return
        val content = _uiState.value as? NoteReaderUiState.Content ?: return
        if (content.readStatusMutationInProgress ||
            !DatedNoteReadStatus.hasTitle(content.document.content.markdown)
        ) {
            return
        }
        val read = !DatedNoteReadStatus.isRead(content.document.content.markdown)
        _uiState.update {
            it.asContentFor(noteId)?.copy(
                readStatusMutationInProgress = true,
                readStatusMessage = null
            ) ?: it
        }

        (operationScope ?: viewModelScope).launch {
            setReadStatus(config, filesDir, noteId, read).fold(
                onSuccess = { result ->
                    try {
                        val current = _uiState.value.asContentFor(noteId)
                        if (current != null) {
                            val bodyMarkdown = VaultMarkdownPreprocess.stripTitleHeading(
                                result.markdown
                            )
                            val preparedBody = parsedMarkdownCache.get(bodyMarkdown)
                            val latest = _uiState.value.asContentFor(noteId) ?: return@fold
                            val title = DatedNoteReadStatus.title(result.markdown) ?: latest.title
                            val document = latest.document.copy(
                                note = latest.document.note.copy(title = title),
                                content = latest.document.content.copy(markdown = result.markdown),
                                registry = result.registry
                            )
                            currentDocument = document
                            currentPreparedBody = preparedBody
                            _uiState.update {
                                it.asContentFor(noteId)?.copy(
                                    title = title,
                                    document = document,
                                    bodyMarkdown = bodyMarkdown,
                                    preparedBody = preparedBody,
                                    readStatusMutationInProgress = false,
                                    readStatusMessage = if (result.registryRefreshFailed) {
                                        READ_STATUS_REFRESH_WARNING
                                    } else {
                                        null
                                    }
                                ) ?: it
                            }
                        }
                    } finally {
                        onPersisted()
                    }
                },
                onFailure = {
                    _uiState.update {
                        it.asContentFor(noteId)?.copy(
                            readStatusMutationInProgress = false,
                            readStatusMessage = READ_STATUS_WRITE_ERROR
                        ) ?: it
                    }
                }
            )
        }
    }

    /**
     * A tapped note was warmed just before, so the first frame can show it. Loading checks the
     * note against the workspace on another thread, which would leave that frame empty.
     */
    private fun warmContent(): NoteReaderUiState? {
        val document = loadNoteForReading.peek(config, noteId) ?: return null
        val bodyMarkdown = VaultMarkdownPreprocess.stripTitleHeading(document.content.markdown)
        val preparedBody = parsedMarkdownCache.peek(bodyMarkdown) ?: return null
        return contentOf(document, bodyMarkdown, preparedBody)
    }

    private fun contentOf(
        document: NoteReaderDocument,
        bodyMarkdown: String,
        preparedBody: PreparedMarkdown
    ) = NoteReaderUiState.Content(
        title = document.note.title,
        noteId = document.note.id,
        path = document.content.path.value,
        canEdit = document.note.isInbox,
        document = document,
        bodyMarkdown = bodyMarkdown,
        preparedBody = preparedBody
    )

    private fun load() {
        loadJob?.cancel()
        prefetchJob?.cancel()
        currentDocument = null
        currentPreparedBody = null
        NoteNavTrace.log("reader.load.start", "noteId=${noteId.value}")
        loadJob = viewModelScope.launch {
            val loadStartMs = System.currentTimeMillis()
            loadNoteForReading(config, filesDir, noteId, viewModelScope).fold(
                onSuccess = { document ->
                    NoteNavTrace.log(
                        "reader.content",
                        "noteId=${noteId.value} tookMs=${System.currentTimeMillis() - loadStartMs}"
                    )
                    val bodyMarkdown = VaultMarkdownPreprocess.stripTitleHeading(
                        document.content.markdown
                    )
                    // Prepare the body before publishing Content: on a warm cache hit this does not
                    // suspend, so title and body always reach the screen together (never title-first,
                    // never an empty flash on the frame the reader appears).
                    val prepareStartMs = System.currentTimeMillis()
                    val preparedBody = parsedMarkdownCache.get(bodyMarkdown)
                    NoteNavTrace.log(
                        "reader.prepared",
                        "noteId=${noteId.value} tookMs=${System.currentTimeMillis() - prepareStartMs}"
                    )
                    _uiState.value = contentOf(document, bodyMarkdown, preparedBody)
                    NoteNavTrace.log(
                        "reader.published",
                        "noteId=${noteId.value} totalMs=${System.currentTimeMillis() - loadStartMs}"
                    )
                    currentDocument = document
                    currentPreparedBody = preparedBody
                    schedulePrefetch(
                        document,
                        preparedBody,
                        visibleStartOffset = 0,
                        visibleEndOffset = 0
                    )
                },
                onFailure = { error ->
                    _uiState.value = mapFailure(error)
                }
            )
        }
    }

    /** Reports the original markdown range that is visible, so prefetch follows visible links. */
    fun onViewportChanged(visibleStartOffset: Int, visibleEndOffset: Int) {
        val document = currentDocument ?: return
        val preparedBody = currentPreparedBody ?: return
        schedulePrefetch(document, preparedBody, visibleStartOffset, visibleEndOffset)
    }

    /**
     * (re)submits this note's linked notes to the shared, app-scoped [NotePrefetchScheduler] —
     * ordered by distance to the visible window, closest first — replacing whatever batch was
     * previously submitted (by this note or any other). The scheduler owns its own lifecycle, so
     * this is a fire-and-forget call, not tied to [viewModelScope].
     *
     * Targets come from [PreparedMarkdownLinks], which walks the same parsed AST the reader
     * renders — not a separate regex scan — so a link that is tappable is always prefetched, and
     * vice versa.
     */
    private fun schedulePrefetch(
        document: NoteReaderDocument,
        preparedBody: PreparedMarkdown,
        visibleStartOffset: Int,
        visibleEndOffset: Int
    ) {
        val scheduler = notePrefetchScheduler ?: return
        prefetchJob?.cancel()
        prefetchJob = viewModelScope.launch {
            val known = prefetchTargets?.takeIf { it.first === document }?.second
            // Off the main thread: with hundreds of links this takes longer than many frames, and
            // the note itself is still waiting to be drawn.
            val resolved = known ?: withContext(Dispatchers.Default) {
                PreparedMarkdownLinks.resolve(
                    prepared = preparedBody,
                    sourceNoteId = document.note.id,
                    registry = document.registry
                )
            }.also { prefetchTargets = document to it }
            if (resolved.targets.isEmpty()) return@launch
            val ordered = PrefetchLinkTargets.orderByViewport(
                targets = resolved.targets,
                visibleStartOffset = visibleStartOffset,
                visibleEndOffset = visibleEndOffset
            )
            NoteNavTrace.log(
                "prefetch.submit",
                "source=note:${document.note.id.value} count=${ordered.size} " +
                    "targets=${ordered.map { it.value }}"
            )
            scheduler.submit(config, filesDir, ordered)
        }
    }

    private fun NoteReaderUiState.asContentFor(target: NoteId): NoteReaderUiState.Content? =
        (this as? NoteReaderUiState.Content)?.takeIf { it.noteId == target }

    private fun mapFailure(error: Throwable): NoteReaderUiState {
        val contentError = (error as? NoteContentException)?.error
        return when (contentError) {
            NoteContentError.InvalidNoteId -> NoteReaderUiState.InvalidNoteId
            NoteContentError.NotFound -> NoteReaderUiState.NotFound
            NoteContentError.InvalidWorkspacePath ->
                NoteReaderUiState.Error(WORKSPACE_UNAVAILABLE_MESSAGE)
            NoteContentError.WorkspaceMissing ->
                NoteReaderUiState.Error(WORKSPACE_MISSING_MESSAGE)
            is NoteContentError.ReadFailed,
            null -> NoteReaderUiState.Error(READ_ERROR_MESSAGE)
        }
    }

    companion object {
        const val READ_ERROR_MESSAGE = "Could not open this note."
        const val WORKSPACE_UNAVAILABLE_MESSAGE = "Workspace is not available."
        const val WORKSPACE_MISSING_MESSAGE = "Workspace files are missing."
        const val READ_STATUS_WRITE_ERROR = "Could not update read status."
        const val READ_STATUS_REFRESH_WARNING =
            "Read status saved, but the note list could not be refreshed."

        fun factory(
            config: WorkspaceConfig,
            filesDir: File,
            noteId: NoteId,
            loadNoteForReading: LoadNoteForReading,
            parsedMarkdownCache: ParsedMarkdownCachePort = ParsedMarkdownCache(),
            notePrefetchScheduler: NotePrefetchScheduler? = null,
            setDatedNoteReadStatus: SetDatedNoteReadStatus? = null,
            operationScope: CoroutineScope? = null
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = NoteReaderViewModel(
                config,
                filesDir,
                noteId,
                loadNoteForReading,
                parsedMarkdownCache,
                notePrefetchScheduler,
                setDatedNoteReadStatus,
                operationScope
            ) as T
        }
    }
}
