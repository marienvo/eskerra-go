package com.eskerra.go.feature.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.eskerra.go.core.model.CreateNoteError
import com.eskerra.go.core.model.CreateNoteException
import com.eskerra.go.core.model.InboxNoteDraft
import com.eskerra.go.core.model.NoteContentError
import com.eskerra.go.core.model.NoteContentException
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.SaveNoteError
import com.eskerra.go.core.model.SaveNoteException
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.ActiveTodayHubStore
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

    private var loadJob: Job? = null

    init {
        load()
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

    fun save() {
        val current = _uiState.value
        if (current !is NoteEditorUiState.Content || !current.note.canEdit || current.isSaving) {
            return
        }

        viewModelScope.launch {
            _uiState.value = current.copy(isSaving = true, errorMessage = null, saveMessage = null)
            val markdown = draftMarkdownToPersisted(current.draftMarkdown, current.note.isInbox)
            saveNote(config, filesDir, noteId, markdown).fold(
                onSuccess = { result ->
                    _uiState.value = NoteEditorUiState.Content(
                        note = result.note,
                        draftMarkdown = persistedMarkdownToDraft(
                            result.note.markdown,
                            result.note.isInbox
                        ),
                        isDirty = false,
                        isSaving = false,
                        saveMessage = SAVED_MESSAGE,
                        errorMessage = null,
                        gitStatus = result.gitStatus
                    )
                    _noteSavedEvents.trySend(Unit)
                },
                onFailure = { error ->
                    val failed = _uiState.value as? NoteEditorUiState.Content ?: current
                    _uiState.value = failed.copy(
                        isSaving = false,
                        errorMessage = mapSaveFailure(error)
                    )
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
                    _uiState.value = NoteEditorUiState.Content(
                        note = note,
                        draftMarkdown = persistedMarkdownToDraft(note.markdown, note.isInbox),
                        isDirty = false,
                        isSaving = false,
                        saveMessage = null,
                        errorMessage = null,
                        gitStatus = null
                    )
                    showGitStatus()
                },
                onFailure = { error ->
                    _uiState.value = mapLoadFailure(error)
                }
            )
        }
    }

    /** Walks the whole working tree, so it follows the note. Never replaces a save's own status. */
    private suspend fun showGitStatus() {
        val gitStatus = loadGitStatusSummary(config, filesDir)
        _uiState.update {
            if (it is NoteEditorUiState.Content && it.gitStatus == null) {
                it.copy(gitStatus = gitStatus)
            } else {
                it
            }
        }
    }

    private fun mapLoadFailure(error: Throwable): NoteEditorUiState {
        val contentError = (error as? NoteContentException)?.error
        return when (contentError) {
            NoteContentError.InvalidNoteId -> NoteEditorUiState.InvalidNoteId
            NoteContentError.NotFound -> NoteEditorUiState.NotFound
            NoteContentError.InvalidWorkspacePath ->
                NoteEditorUiState.Error(WORKSPACE_UNAVAILABLE_MESSAGE)
            NoteContentError.WorkspaceMissing ->
                NoteEditorUiState.Error(WORKSPACE_MISSING_MESSAGE)
            is NoteContentError.ReadFailed,
            null -> NoteEditorUiState.Error(LOAD_ERROR_MESSAGE)
        }
    }

    private fun mapSaveFailure(error: Throwable): String {
        val saveError = (error as? SaveNoteException)?.error
        return when (saveError) {
            SaveNoteError.ReadOnlyNote -> "This note is read-only."
            SaveNoteError.NotFound -> "This note is no longer in the workspace."
            SaveNoteError.InvalidNoteId -> "This note path is not valid."
            SaveNoteError.InvalidWorkspacePath -> WORKSPACE_UNAVAILABLE_MESSAGE
            SaveNoteError.WorkspaceMissing -> WORKSPACE_MISSING_MESSAGE
            is SaveNoteError.RegistryRefreshFailed -> REGISTRY_REFRESH_ERROR_MESSAGE
            is SaveNoteError.WriteFailed, null -> SAVE_ERROR_MESSAGE
        }
    }

    private fun persistedMarkdownToDraft(markdown: String, isInbox: Boolean): String =
        if (isInbox) InboxNoteDraft.fromMarkdownToComposeInput(markdown) else markdown

    private fun draftMarkdownToPersisted(draft: String, isInbox: Boolean): String =
        if (isInbox) InboxNoteDraft.toMarkdown(draft) else draft

    companion object {
        const val LOAD_ERROR_MESSAGE = "Could not open this note."
        const val SAVE_ERROR_MESSAGE = "Could not save this note."
        const val REGISTRY_REFRESH_ERROR_MESSAGE = "Note saved, but the list could not refresh."
        const val WORKSPACE_UNAVAILABLE_MESSAGE = "Workspace is not available."
        const val WORKSPACE_MISSING_MESSAGE = "Workspace files are missing."
        const val SAVED_MESSAGE = "Saved"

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
        val merged = SharePrefillMerge.mergeImmediate(current.draft, prefill)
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

    private fun mapCreateFailure(error: Throwable): String {
        val createError = (error as? CreateNoteException)?.error
        return when (createError) {
            CreateNoteError.InvalidWorkspacePath,
            CreateNoteError.WorkspaceMissing,
            is CreateNoteError.WriteFailed,
            is CreateNoteError.RegistryRefreshFailed,
            is CreateNoteError.VerificationFailed,
            null -> CREATE_ERROR_MESSAGE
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
