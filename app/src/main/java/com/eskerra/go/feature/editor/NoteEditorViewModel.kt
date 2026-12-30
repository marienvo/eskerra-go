package com.eskerra.go.feature.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.eskerra.go.core.model.EditableNote
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.DraftStore
import com.eskerra.go.core.todayhub.TodayHubRowColumns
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

    private val _deletedEvents = Channel<Unit>(Channel.BUFFERED)
    val deletedEvents = _deletedEvents.receiveAsFlow()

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

    val editsWeek: Boolean
        get() = (_uiState.value as? NoteEditorUiState.Content)?.note?.isWeek == true

    /** Replaces one section of a week, or the whole text of any other note. */
    fun updateSection(index: Int, text: String) {
        val current = _uiState.value as? NoteEditorUiState.Content ?: return
        val sections = current.note.columnHeaders.size
        updateDraft(
            if (sections == 0) {
                text
            } else {
                TodayHubRowColumns.replaceSection(current.draftMarkdown, sections, index, text)
            }
        )
    }

    fun updateDraft(draft: String) {
        val current = _uiState.value
        if (current !is NoteEditorUiState.Content || current.isBusy) {
            return
        }
        _uiState.value = current.copy(
            draftMarkdown = draft,
            isDirty = current.note.persisted(draft) != current.note.markdown,
            saveMessage = null,
            errorMessage = null
        )
    }

    /** Saves, then asks to be closed. Until it is, the state stays put, so that nothing moves. */
    fun save(beforeClosing: suspend () -> Unit = {}) {
        val current = _uiState.value
        if (current !is NoteEditorUiState.Content || current.isBusy) {
            return
        }

        viewModelScope.launch {
            _uiState.value = current.copy(isSaving = true)
            val markdown = current.note.persisted(current.draftMarkdown)
            // Studio may well be editing a note outside the inbox too, so there a save looks first.
            val expected = current.note.markdown.takeUnless { current.note.isInbox }
            saveNote(config, filesDir, noteId, markdown, expected).fold(
                onSuccess = {
                    drafts.clear()
                    // A Git status still being read predates this save.
                    loadJob?.cancel()
                    beforeClosing()
                    _noteSavedEvents.trySend(Unit)
                },
                onFailure = { error ->
                    val newer = if (error.isChangedOnDisk) newerVersion(current) else null
                    val failed = _uiState.value as? NoteEditorUiState.Content ?: current
                    _uiState.value = failed.copy(
                        note = newer?.withSectionsOf(failed.draftMarkdown) ?: failed.note,
                        isSaving = false,
                        saveMessage = null,
                        errorMessage = if (newer == null) {
                            mapSaveFailure(error)
                        } else {
                            CHANGED_WHILE_EDITING_MESSAGE
                        }
                    )
                }
            )
        }
    }

    /** The version that got in between. The typed text stays, and saving again replaces it. */
    private suspend fun newerVersion(current: NoteEditorUiState.Content): EditableNote? {
        drafts.keepOutdated(current)
        return loadEditableNote(config, filesDir, noteId).getOrNull()
    }

    /** Drops the unsaved text, so that no draft brings it back, and then asks to be closed. */
    fun discard() {
        val current = _uiState.value
        if (current !is NoteEditorUiState.Content || current.isBusy) return
        _uiState.value = unchangedContent(current.note)
        viewModelScope.launch {
            drafts.clear()
            _discardedEvents.trySend(Unit)
        }
    }

    /**
     * Deletes the note with [deleteNote], unsaved text included, and then asks to be closed. The state stays busy
     * until then, so that no save brings the note back.
     */
    fun delete(deleteNote: suspend () -> Result<Unit>) {
        val current = _uiState.value
        if (current !is NoteEditorUiState.Content || current.isBusy) return
        _uiState.value = current.copy(isDeleting = true, saveMessage = null, errorMessage = null)
        viewModelScope.launch {
            deleteNote().fold(
                onSuccess = {
                    drafts.clear()
                    loadJob?.cancel()
                    _deletedEvents.trySend(Unit)
                },
                onFailure = { error ->
                    val failed = _uiState.value as? NoteEditorUiState.Content ?: current
                    _uiState.value = failed.copy(
                        isDeleting = false,
                        errorMessage = mapDeleteFailure(error)
                    )
                }
            )
        }
    }

    /**
     * Saves the draft when the app is left, without leaving the editor. It never replaces a version
     * of the note the editor has not seen; the text is then kept as a draft instead.
     */
    fun saveOnLeave() {
        val current = _uiState.value
        if (current !is NoteEditorUiState.Content || current.isBusy) {
            return
        }
        _uiState.value = current.copy(isSaving = true)
        viewModelScope.launch {
            val markdown = current.note.persisted(current.draftMarkdown)
            // An emptied week would lose its file: only the user may do that.
            val blank = markdown.isBlank() || current.draftMarkdown.isBlank()
            if (!drafts.keep(current) || blank) {
                _uiState.value = current
                return@launch
            }
            saveNote(config, filesDir, noteId, markdown, current.note.markdown).fold(
                onSuccess = { result ->
                    drafts.clear()
                    loadJob?.cancel()
                    _uiState.value = current.copy(
                        note = result.note.copy(columnHeaders = current.note.columnHeaders),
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
        const val DELETE_ERROR_MESSAGE = "Could not delete this note."
        const val REGISTRY_REFRESH_ERROR_MESSAGE = "Note saved, but the list could not refresh."
        const val WORKSPACE_UNAVAILABLE_MESSAGE = "Workspace is not available."
        const val WORKSPACE_MISSING_MESSAGE = "Workspace files are missing."
        const val SAVED_MESSAGE = "Saved"
        const val CHANGED_ON_DISK_MESSAGE =
            "This note changed elsewhere. Your text is kept as a draft."
        const val CHANGED_WHILE_EDITING_MESSAGE =
            "This note changed elsewhere. Saving again replaces that version."
        const val NOT_UTF8_MESSAGE =
            "This note is not plain UTF-8 text. Saving would damage it, so it was left as it is."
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
