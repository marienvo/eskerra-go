package com.eskerra.go.feature.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.eskerra.go.core.model.CreateInboxNoteResult
import com.eskerra.go.core.model.InboxNoteDraft
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.repository.DraftStore
import com.eskerra.go.core.share.SharePrefill
import com.eskerra.go.core.share.SharePrefillMerge
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** The compose pill: one draft that becomes a new note, in an inbox or on a Board. */
class CreateInboxNoteViewModel(
    private val createNote: suspend (draft: String) -> Result<CreateInboxNoteResult>,
    private val draftKey: String = ComposerDraft.INBOX_KEY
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
            errorMessage = null,
            clearedDraft = null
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
            errorMessage = null,
            clearedDraft = null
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
        val draft = ComposerDraft(store, _uiState, draftKey)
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
            errorMessage = null,
            clearedDraft = null
        )
        // Line 1 is the user's now; a pending title upgrade for this share no longer applies.
        lastShareImmediate = null
    }

    /** Empties the draft; [undoClear] brings it back until other text takes its place. */
    fun clearDraft() {
        val current = _uiState.value as? CreateInboxUiState.Content ?: return
        if (current.isSaving || current.draft.isEmpty()) return
        _uiState.value = current.copy(
            draft = "",
            canSave = false,
            errorMessage = null,
            clearedDraft = current.draft
        )
        lastShareImmediate = null
    }

    fun undoClear() {
        val current = _uiState.value as? CreateInboxUiState.Content ?: return
        val cleared = current.clearedDraft ?: return
        if (current.isSaving || current.draft.isNotEmpty()) return
        _uiState.value = current.copy(
            draft = cleared,
            canSave = InboxNoteDraft.hasNonBlankTitle(cleared),
            clearedDraft = null
        )
    }

    fun save() {
        val current = _uiState.value
        if (current !is CreateInboxUiState.Content || !current.canSave || current.isSaving) {
            return
        }

        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            _uiState.value = current.copy(isSaving = true, errorMessage = null)
            createNote(current.draft).fold(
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
        const val CREATE_ERROR_MESSAGE = "Could not create the note."

        fun factory(create: () -> CreateInboxNoteViewModel): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
            }
    }
}
