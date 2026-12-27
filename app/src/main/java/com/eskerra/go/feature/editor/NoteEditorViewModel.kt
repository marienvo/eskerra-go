package com.eskerra.go.feature.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.eskerra.go.core.model.InboxNoteDraft
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.ActiveTodayHubStore
import com.eskerra.go.core.repository.DraftStore
import com.eskerra.go.core.share.SharePrefill
import com.eskerra.go.core.share.SharePrefillMerge
import com.eskerra.go.core.todayhub.TodayHubDiscovery
import com.eskerra.go.core.usecase.CreateInboxNote
import com.eskerra.go.core.usecase.LoadEditableNote
import com.eskerra.go.core.usecase.LoadGitStatusSummary
import com.eskerra.go.core.usecase.SaveNote
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class NoteEditorViewModel(
    private val config: WorkspaceConfig,
    private val filesDir: File,
    private val noteId: NoteId,
    private val loadEditableNote: LoadEditableNote,
    private val saveNote: SaveNote,
    private val loadGitStatusSummary: LoadGitStatusSummary
) : ViewModel() {

    private val _uiState = MutableStateFlow<NoteEditorUiState>(NoteEditorUiState.Loading)
    val uiState: StateFlow<NoteEditorUiState> = _uiState.asStateFlow()

    private val _noteSavedEvents = Channel<Unit>(Channel.BUFFERED)
    val noteSavedEvents = _noteSavedEvents.receiveAsFlow()

    /** Saves made on leaving the app: they must sync, but not navigate. */
    private val _autoSavedEvents = Channel<Unit>(Channel.BUFFERED)
    val autoSavedEvents = _autoSavedEvents.receiveAsFlow()

    private val _discardedEvents = Channel<Unit>(Channel.BUFFERED)
    val discardedEvents = _discardedEvents.receiveAsFlow()

    private var loadJob: Job? = null
    private var drafts = EditorDrafts(null, noteId)
    private var draftsAttached = false

    init {
        load()
    }

    /** Attaches draft storage; a note that already loaded gets its draft back now. */
    fun useDrafts(store: DraftStore) {
        if (draftsAttached) return
        draftsAttached = true
        drafts = EditorDrafts(store, noteId)
        viewModelScope.launch {
            val loaded = _uiState.value as? NoteEditorUiState.Content ?: return@launch
            val restored = drafts.restore(loaded.note) ?: return@launch
            _uiState.update {
                if (it is NoteEditorUiState.Content && !it.isDirty) {
                    restored.copy(gitStatus = it.gitStatus)
                } else {
                    it
                }
            }
        }
    }

    fun retry() {
        load()
    }

    fun updateDraft(draft: String) {
        val current = _uiState.value
        if (current !is NoteEditorUiState.Content || !current.note.canEdit || current.isSaving) {
            return
        }
        _uiState.value = current.copy(
            draftMarkdown = draft,
            isDirty = draftMarkdownToPersisted(draft, current.note.isInbox) !=
                current.note.markdown,
            saveMessage = null,
            errorMessage = null
        )
    }

    /** Saves, then asks to be closed. Until it is, the state stays put, so that nothing moves. */
    fun save(beforeClosing: suspend () -> Unit = {}) {
        val current = _uiState.value
        if (current !is NoteEditorUiState.Content || !current.note.canEdit || current.isSaving) {
            return
        }

        viewModelScope.launch {
            _uiState.value = current.copy(isSaving = true)
            val markdown = draftMarkdownToPersisted(current.draftMarkdown, current.note.isInbox)
            saveNote(config, filesDir, noteId, markdown).fold(
                onSuccess = {
                    drafts.clear()
                    // A Git status still being read predates this save.
                    loadJob?.cancel()
                    beforeClosing()
                    _noteSavedEvents.trySend(Unit)
                },
                onFailure = { error ->
                    val failed = _uiState.value as? NoteEditorUiState.Content ?: current
                    _uiState.value = failed.copy(
                        isSaving = false,
                        saveMessage = null,
                        errorMessage = mapSaveFailure(error)
                    )
                }
            )
        }
    }

    /** Drops the unsaved text, so that no draft brings it back, and then asks to be closed. */
    fun discard() {
        val current = _uiState.value
        if (current !is NoteEditorUiState.Content || current.isSaving) return
        _uiState.value = unchangedContent(current.note)
        viewModelScope.launch {
            drafts.clear()
            _discardedEvents.trySend(Unit)
        }
    }

    /**
     * Saves the draft when the app is left, without leaving the editor. It never replaces a version
     * of the note the editor has not seen; the text is then kept as a draft instead.
     */
    fun saveOnLeave() {
        val current = _uiState.value
        if (current !is NoteEditorUiState.Content || !current.note.canEdit || current.isSaving) {
            return
        }
        _uiState.value = current.copy(isSaving = true)
        viewModelScope.launch {
            val markdown = draftMarkdownToPersisted(current.draftMarkdown, current.note.isInbox)
            if (!drafts.keep(current) || current.draftMarkdown.isBlank()) {
                _uiState.value = current
                return@launch
            }
            saveNote(config, filesDir, noteId, markdown, current.note.markdown).fold(
                onSuccess = { result ->
                    drafts.clear()
                    loadJob?.cancel()
                    _uiState.value = current.copy(
                        note = result.note,
                        isDirty = false,
                        saveMessage = SAVED_MESSAGE,
                        errorMessage = null,
                        gitStatus = null
                    )
                    _autoSavedEvents.trySend(Unit)
                },
                onFailure = { error ->
                    _uiState.value = current.copy(errorMessage = mapSaveFailure(error))
                }
            )
        }
    }

    private fun load() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.value = NoteEditorUiState.Loading
            loadEditableNote(config, filesDir, noteId).fold(
                onSuccess = { note ->
                    _uiState.value = drafts.restore(note) ?: unchangedContent(note)
                    showGitStatus()
                },
                onFailure = { error ->
                    _uiState.value = mapLoadFailure(error)
                }
            )
        }
    }

    /** Walks the whole working tree, so it follows the note. */
    private suspend fun showGitStatus() {
        val gitStatus = loadGitStatusSummary(config, filesDir)
        _uiState.update {
            if (it is NoteEditorUiState.Content) it.copy(gitStatus = gitStatus) else it
        }
    }

    companion object {
        const val LOAD_ERROR_MESSAGE = "Could not open this note."
        const val SAVE_ERROR_MESSAGE = "Could not save this note."
        const val REGISTRY_REFRESH_ERROR_MESSAGE = "Note saved, but the list could not refresh."
        const val WORKSPACE_UNAVAILABLE_MESSAGE = "Workspace is not available."
        const val WORKSPACE_MISSING_MESSAGE = "Workspace files are missing."
        const val SAVED_MESSAGE = "Saved"
        const val CHANGED_ON_DISK_MESSAGE =
            "This note changed elsewhere. Your text is kept as a draft."
        const val RESTORED_DRAFT_MESSAGE = "Restored your unsaved text."
        const val OUTDATED_DRAFT_MESSAGE =
            "Restored your unsaved text. The note changed since; saving replaces it."

        fun factory(
            config: WorkspaceConfig,
            filesDir: File,
            noteId: NoteId,
            loadEditableNote: LoadEditableNote,
            saveNote: SaveNote,
            loadGitStatusSummary: LoadGitStatusSummary
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = NoteEditorViewModel(
                config,
                filesDir,
                noteId,
                loadEditableNote,
                saveNote,
                loadGitStatusSummary
            ) as T
        }
    }
}

class CreateInboxNoteViewModel(
    private val config: WorkspaceConfig,
    private val filesDir: File,
    private val createInboxNote: CreateInboxNote,
    private val activeTodayHubStore: ActiveTodayHubStore? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow<CreateInboxUiState>(
        CreateInboxUiState.Content(
            draft = "",
            isSaving = false,
            canSave = false,
            errorMessage = null
        )
    )
    val uiState: StateFlow<CreateInboxUiState> = _uiState.asStateFlow()

    private val _savedNoteEvents = Channel<NoteId>(Channel.BUFFERED)
    val savedNoteEvents = _savedNoteEvents.receiveAsFlow()

    /** Caret offset of a prefill that actually landed. Nothing is emitted for a dropped one. */
    private val _prefillAppliedEvents = Channel<Int>(Channel.BUFFERED)
    val prefillAppliedEvents = _prefillAppliedEvents.receiveAsFlow()

    private var saveJob: Job? = null

    /** A share that arrived mid-save; replayed once the save settles, either way. */
    private var pendingPrefill: SharePrefill? = null

    /** Token and exact text of the last share prefill that took the draft over. */
    private var lastShareImmediate: Pair<Long, String>? = null

    /**
     * Seeds the draft from a share. A share never destroys what the user typed: it takes a blank
     * draft, or appends below existing text. A late [SharePrefill.Stage.TitleUpgrade] is applied
     * only while the draft is still exactly the text this ViewModel wrote for that same share —
     * one keystroke, one save, or a newer share drops it silently.
     */
    fun prefillFromShare(prefill: SharePrefill) {
        val current = _uiState.value as? CreateInboxUiState.Content ?: return
        if (current.isSaving) {
            pendingPrefill = prefill
            return
        }
        when (prefill.stage) {
            SharePrefill.Stage.Immediate -> applyImmediatePrefill(current, prefill)
            SharePrefill.Stage.TitleUpgrade -> applyTitleUpgrade(current, prefill)
        }
    }

    private fun applyImmediatePrefill(current: CreateInboxUiState.Content, prefill: SharePrefill) {
        // Another tapped link takes the place of a link title nobody typed in.
        val untouchedLink = prefill.token == SharePrefill.LINK_TOKEN &&
            lastShareImmediate == SharePrefill.LINK_TOKEN to current.draft
        val kept = if (untouchedLink) "" else current.draft
        val merged = SharePrefillMerge.mergeImmediate(kept, prefill)
        _uiState.value = current.copy(
            draft = merged.text,
            canSave = InboxNoteDraft.hasNonBlankTitle(merged.text),
            errorMessage = null
        )
        lastShareImmediate = if (merged.replacedDraft) prefill.token to merged.text else null
        _prefillAppliedEvents.trySend(merged.caretOffset)
    }

    private fun applyTitleUpgrade(current: CreateInboxUiState.Content, prefill: SharePrefill) {
        val applied = lastShareImmediate ?: return
        if (applied.first != prefill.token || applied.second != current.draft) {
            return
        }
        _uiState.value = current.copy(
            draft = prefill.text,
            canSave = InboxNoteDraft.hasNonBlankTitle(prefill.text),
            errorMessage = null
        )
        lastShareImmediate = prefill.token to prefill.text
        _prefillAppliedEvents.trySend(prefill.caretOffset)
    }

    private fun replayPendingPrefill() {
        val pending = pendingPrefill ?: return
        pendingPrefill = null
        prefillFromShare(pending)
    }

    private var composerDraft: ComposerDraft? = null

    /** Attaches draft storage; call once per instance, repeats are ignored. */
    fun useDrafts(store: DraftStore) {
        if (composerDraft != null) return
        val draft = ComposerDraft(store, _uiState)
        composerDraft = draft
        viewModelScope.launch { draft.keep() }
    }

    /** Writes the draft without waiting for typing to pause: the app is being left. */
    fun persistDraft() {
        composerDraft?.let { viewModelScope.launch { it.persistNow() } }
    }

    fun updateDraft(draft: String) {
        val current = _uiState.value
        if (current !is CreateInboxUiState.Content || current.isSaving) {
            return
        }
        _uiState.value = current.copy(
            draft = draft,
            canSave = InboxNoteDraft.hasNonBlankTitle(draft),
            errorMessage = null
        )
        // Line 1 is the user's now; a pending title upgrade for this share no longer applies.
        lastShareImmediate = null
    }

    fun save() {
        val current = _uiState.value
        if (current !is CreateInboxUiState.Content || !current.canSave || current.isSaving) {
            return
        }

        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            _uiState.value = current.copy(isSaving = true, errorMessage = null)
            val hubFolder = activeTodayHubStore?.read()
                ?.let { TodayHubDiscovery.directoryOf(it) }
                ?: ""
            createInboxNote(config, filesDir, current.draft, hubFolder).fold(
                onSuccess = { result ->
                    _uiState.value = CreateInboxUiState.Content(
                        draft = "",
                        isSaving = false,
                        canSave = false,
                        errorMessage = null
                    )
                    lastShareImmediate = null
                    _savedNoteEvents.trySend(result.note.id)
                    replayPendingPrefill()
                },
                onFailure = { error ->
                    val failed = _uiState.value as? CreateInboxUiState.Content ?: current
                    _uiState.value = failed.copy(
                        isSaving = false,
                        errorMessage = mapCreateFailure(error)
                    )
                    replayPendingPrefill()
                }
            )
        }
    }

    companion object {
        const val CREATE_ERROR_MESSAGE = "Could not create inbox note."

        fun factory(
            config: WorkspaceConfig,
            filesDir: File,
            createInboxNote: CreateInboxNote,
            activeTodayHubStore: ActiveTodayHubStore? = null
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = CreateInboxNoteViewModel(
                config,
                filesDir,
                createInboxNote,
                activeTodayHubStore
            ) as T
        }
    }
}
