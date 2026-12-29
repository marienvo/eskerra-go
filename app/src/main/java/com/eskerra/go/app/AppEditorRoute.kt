package com.eskerra.go.app

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.eskerra.go.data.notes.FileDraftStore
import com.eskerra.go.feature.editor.EditorExit
import com.eskerra.go.feature.editor.NoteEditorScreen
import com.eskerra.go.feature.editor.NoteEditorUiState
import com.eskerra.go.feature.editor.NoteEditorViewModel

internal fun NavGraphBuilder.editorGraph(ctx: AppNavGraphContext) {
    opaqueComposable(
        route = AppRoute.EDITOR_PATTERN,
        arguments = listOf(
            navArgument(AppRoute.EDITOR_ARG) { type = NavType.StringType }
        )
    ) { entry ->
        val raw = entry.arguments?.getString(AppRoute.EDITOR_ARG).orEmpty()
        val noteId = AppRoute.noteIdOf(raw)
        val editorViewModel: NoteEditorViewModel = viewModel(
            factory = NoteEditorViewModel.factory(
                config = ctx.currentConfig,
                filesDir = ctx.filesDir,
                noteId = noteId,
                loadEditableNote = ctx.loadEditableNote,
                saveNote = ctx.saveNote,
                loadGitStatusSummary = ctx.loadGitStatusSummary
            )
        )
        LaunchedEffect(editorViewModel) {
            editorViewModel.useDrafts(FileDraftStore(ctx.filesDir, ctx.currentConfig))
        }
        val exit = remember(editorViewModel) { EditorExit() }
        AppLeftEffect(editorViewModel, editorViewModel::saveOnLeave)
        CollectEvents(editorViewModel.autoSavedEvents) {
            ctx.markInboxNotesChanged()
            ctx.appSyncViewModel.requestSyncAfterWrite()
            ctx.navController.markNoteReaderChanged(noteId)
            ctx.scope.touchVaultSearchPathsAsync(
                ctx.touchVaultSearchPaths,
                ctx.currentConfig,
                ctx.filesDir,
                listOf(noteId.value)
            )
        }
        val editorState by editorViewModel.uiState.collectAsState()
        StartSurfaceReadyEffect(editorState !is NoteEditorUiState.Loading, ctx.onStartSurfaceReady)

        LaunchedEffect(editorViewModel) {
            editorViewModel.noteSavedEvents.collect {
                ctx.markInboxNotesChanged()
                ctx.appSyncViewModel.requestSyncAfterWrite()
                ctx.scope.touchVaultSearchPathsAsync(
                    ctx.touchVaultSearchPaths,
                    ctx.currentConfig,
                    ctx.filesDir,
                    listOf(noteId.value)
                )
                ctx.navController.markNoteReaderChanged(noteId)
                if (exit.proceed()) return@collect
                ctx.navController.navigate(AppRoute.note(noteId)) {
                    popUpTo(AppRoute.editor(noteId)) { inclusive = true }
                    launchSingleTop = true
                }
            }
        }

        CollectEvents(editorViewModel.discardedEvents) {
            if (!exit.proceed()) ctx.navController.popBackStack()
        }

        NoteEditorScreen(
            state = editorState,
            exit = exit,
            onBack = { ctx.navController.popBackStack() },
            onDraftChange = editorViewModel::updateDraft,
            onSave = {
                editorViewModel.save(
                    warmWithinBudget(ctx.warmNote, ctx.currentConfig, ctx.filesDir, noteId)
                )
            },
            onRetry = editorViewModel::retry,
            onDiscard = editorViewModel::discard
        )
    }
}
