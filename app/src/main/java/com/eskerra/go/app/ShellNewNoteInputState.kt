package com.eskerra.go.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.eskerra.go.core.board.BoardRef
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.ActiveTodayHubStore
import com.eskerra.go.core.share.SelectionDraft
import com.eskerra.go.core.share.SharePrefill
import com.eskerra.go.core.usecase.CreateInboxNote
import com.eskerra.go.data.notes.FileDraftStore
import com.eskerra.go.feature.editor.ComposerDraft
import com.eskerra.go.feature.editor.CreateInboxNoteViewModel
import com.eskerra.go.feature.editor.CreateInboxUiState
import com.eskerra.go.feature.share.ShareIntakeViewModel
import java.io.File
import kotlinx.coroutines.launch

internal data class ShellNewNoteInputState(
    val draft: String,
    val canSave: Boolean,
    val isSaving: Boolean,
    val errorMessage: String?,
    val onDraftChange: (String) -> Unit,
    val onSave: () -> Unit,
    val fieldSignal: ShellFieldSignal?,
    val onFieldSignalHandled: () -> Unit = {},
    val onTextSelected: (String) -> Unit = {},
    val onMissingLinkTapped: (String) -> Unit = {},
    val placeholder: String = INBOX_NOTE_PLACEHOLDER,
    val canUndoClear: Boolean = false,
    val onClear: () -> Unit = {},
    val onUndoClear: () -> Unit = {}
)

@Composable
internal fun rememberShellNewNoteInputState(
    currentConfig: WorkspaceConfig,
    filesDir: File,
    createInboxNote: CreateInboxNote,
    activeTodayHubStore: ActiveTodayHubStore,
    onSaved: (NoteId) -> Unit,
    shareIntake: ShareIntake,
    onSharePrefillApplied: () -> Unit
): ShellNewNoteInputState {
    val createInboxNoteViewModel: CreateInboxNoteViewModel = viewModel(
        key = currentConfig.createInboxNoteViewModelKey(),
        factory = CreateInboxNoteViewModel.factory {
            CreateInboxNoteViewModel(
                createInboxNote.inActiveNoteflow(currentConfig, filesDir, activeTodayHubStore)
            )
        }
    )
    val shareIntakeViewModel: ShareIntakeViewModel = viewModel(
        key = "share-intake",
        factory = ShareIntakeViewModel.factory(shareIntake.fetchSharedPageTitle)
    )
    val pendingShare = shareIntake.pendingShare
    LaunchedEffect(pendingShare?.id) {
        val share = pendingShare ?: return@LaunchedEffect
        shareIntakeViewModel.offer(share)
        shareIntake.onShareHandled(share.id)
    }
    LaunchedEffect(shareIntakeViewModel, createInboxNoteViewModel) {
        shareIntakeViewModel.prefills.collect(createInboxNoteViewModel::prefillFromShare)
    }
    return rememberComposerState(
        viewModel = createInboxNoteViewModel,
        placeholder = INBOX_NOTE_PLACEHOLDER,
        config = currentConfig,
        filesDir = filesDir,
        onSaved = onSaved,
        onPrefillApplied = onSharePrefillApplied
    )
}

/**
 * The active Board's own composer. A share never comes here: it goes to the inbox, whatever is on
 * screen.
 */
@Composable
internal fun rememberBoardNoteInputState(
    currentConfig: WorkspaceConfig,
    filesDir: File,
    board: BoardRef,
    onSaved: (NoteId) -> Unit
): ShellNewNoteInputState {
    val useCases = LocalBoardUseCases.current
    val viewModel: CreateInboxNoteViewModel = viewModel(
        key = "${currentConfig.createInboxNoteViewModelKey()}:board:${board.directory}",
        factory = CreateInboxNoteViewModel.factory {
            CreateInboxNoteViewModel(
                createNote = { draft ->
                    useCases?.create?.invoke(currentConfig, filesDir, board, draft)
                        ?: Result.failure(IllegalStateException("No Boards"))
                },
                draftKey = ComposerDraft.boardKey(board.directory)
            )
        }
    )
    val scope = rememberCoroutineScope()
    return rememberComposerState(
        viewModel = viewModel,
        placeholder = BOARD_NOTE_PLACEHOLDER,
        config = currentConfig,
        filesDir = filesDir,
        onSaved = { noteId ->
            scope.launch { useCases?.recordOpened?.invoke(currentConfig, filesDir, noteId) }
            onSaved(noteId)
        },
        onPrefillApplied = {}
    )
}

/** What the pill shows and does for one draft. */
@Composable
private fun rememberComposerState(
    viewModel: CreateInboxNoteViewModel,
    placeholder: String,
    config: WorkspaceConfig,
    filesDir: File,
    onSaved: (NoteId) -> Unit,
    onPrefillApplied: () -> Unit
): ShellNewNoteInputState {
    LaunchedEffect(viewModel) { viewModel.useDrafts(FileDraftStore(filesDir, config)) }
    AppLeftEffect(viewModel, viewModel::persistDraft)
    val uiState by viewModel.uiState.collectAsState()
    val content = uiState as? CreateInboxUiState.Content
    var fieldSignal by remember { mutableStateOf<ShellFieldSignal?>(null) }
    var fieldSignalToken by remember { mutableLongStateOf(0L) }
    val saved by rememberUpdatedState(onSaved)
    val prefillApplied by rememberUpdatedState(onPrefillApplied)

    LaunchedEffect(viewModel) {
        viewModel.savedNoteEvents.collect { noteId ->
            // The note is written: let go of the field so the keyboard drops out of the way
            // instead of hanging over the list you just added to.
            fieldSignalToken += 1
            fieldSignal = ShellFieldSignal.ReleaseFocus(fieldSignalToken)
            saved(noteId)
        }
    }
    LaunchedEffect(viewModel) {
        // Only a prefill the composer actually accepted moves the caret or the user: a deferred
        // or dropped one must not steal focus or navigate.
        viewModel.prefillAppliedEvents.collect { caretOffset ->
            fieldSignalToken += 1
            fieldSignal = ShellFieldSignal.PlaceCaret(fieldSignalToken, caretOffset)
            prefillApplied()
        }
    }
    val onTextSelected: (String) -> Unit = remember(viewModel) {
        { text -> viewModel.prefillFromSelection(text) }
    }
    val onMissingLinkTapped: (String) -> Unit = remember(viewModel) {
        { title -> viewModel.prefillFromLink(title) }
    }
    return ShellNewNoteInputState(
        placeholder = placeholder,
        draft = content?.draft.orEmpty(),
        canSave = content?.canSave == true,
        isSaving = content?.isSaving == true,
        errorMessage = content?.errorMessage,
        onDraftChange = viewModel::updateDraft,
        onSave = viewModel::save,
        fieldSignal = fieldSignal,
        onFieldSignalHandled = { fieldSignal = null },
        onTextSelected = onTextSelected,
        onMissingLinkTapped = onMissingLinkTapped,
        canUndoClear = content?.clearedDraft != null,
        onClear = viewModel::clearDraft,
        onUndoClear = viewModel::undoClear
    )
}

/** Share ids start at 1, so no late title upgrade of a share can match a selection. */
private const val SELECTION_PREFILL_TOKEN = 0L

private fun CreateInboxNoteViewModel.prefillFromSelection(selected: String) {
    val draft = SelectionDraft.build(selected) ?: return
    prefillFromShare(
        SharePrefill(
            token = SELECTION_PREFILL_TOKEN,
            stage = SharePrefill.Stage.Immediate,
            text = draft.text,
            caretOffset = draft.caretOffset
        )
    )
}

private fun CreateInboxNoteViewModel.prefillFromLink(title: String) {
    prefillFromShare(
        SharePrefill(
            token = SharePrefill.LINK_TOKEN,
            stage = SharePrefill.Stage.Immediate,
            text = title,
            caretOffset = title.length
        )
    )
}

private fun WorkspaceConfig.createInboxNoteViewModelKey(): String =
    "create-inbox:$relativePath:${remoteUri.orEmpty()}:$branch"
