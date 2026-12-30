package com.eskerra.go.app

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.eskerra.go.core.model.NoteId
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
                loadEditableNote = ctx.noteEditing.load,
                saveNote = ctx.noteEditing.save,
                loadGitStatusSummary = ctx.loadGitStatusSummary
            )
        )
        LaunchedEffect(editorViewModel) {
            editorViewModel.useDrafts(FileDraftStore(ctx.filesDir, ctx.currentConfig))
        }
        val exit = remember(editorViewModel) { EditorExit() }
        AppLeftEffect(editorViewModel, editorViewModel::saveOnLeave)
        CollectEvents(editorViewModel.autoSavedEvents) {
            ctx.noteWritten(noteId)
            ctx.navController.markNoteReaderChanged(noteId)
        }
        val editorState by editorViewModel.uiState.collectAsState()
        StartSurfaceReadyEffect(editorState !is NoteEditorUiState.Loading, ctx.onStartSurfaceReady)

        LaunchedEffect(editorViewModel) {
            editorViewModel.noteSavedEvents.collect {
                ctx.noteWritten(noteId)
                ctx.navController.markNoteReaderChanged(noteId)
                if (exit.proceed()) return@collect
                if (editorViewModel.editsWeek) {
                    // A week is never a note of its own: it is read on Home.
                    ctx.navController.popBackStack()
                    return@collect
                }
                ctx.navController.navigate(AppRoute.note(noteId)) {
                    popUpTo(AppRoute.editor(noteId)) { inclusive = true }
                    launchSingleTop = true
                }
            }
        }

        CollectEvents(editorViewModel.discardedEvents) {
            if (!exit.proceed()) ctx.navController.popBackStack()
        }

        CollectEvents(editorViewModel.deletedEvents) {
            ctx.noteWritten(noteId)
            ctx.searchViewModel.onNoteDeleted(noteId)
            ctx.navController.leaveDeletedNote()
        }

        NoteEditorScreen(
            state = editorState,
            exit = exit,
            onBack = { ctx.navController.popBackStack() },
            onSectionChange = editorViewModel::updateSection,
            onSave = {
                editorViewModel.save(
                    if (editorViewModel.editsWeek) {
                        reloadWithinBudget(ctx.todayHubViewModel)
                    } else {
                        warmWithinBudget(ctx.warmNote, ctx.currentConfig, ctx.filesDir, noteId)
                    }
                )
            },
            onRetry = editorViewModel::retry,
            onDiscard = editorViewModel::discard,
            onDelete = {
                editorViewModel.delete {
                    val isWeek = editorViewModel.editsWeek
                    ctx.noteEditing.delete(ctx.currentConfig, ctx.filesDir, noteId).onSuccess {
                        if (isWeek) reloadWithinBudget(ctx.todayHubViewModel)()
                    }
                }
            }
        )
    }
}

/** The note's file changed or went: the lists, the search index and the remote must follow. */
private fun AppNavGraphContext.noteWritten(noteId: NoteId) {
    markInboxNotesChanged()
    appSyncViewModel.requestSyncAfterWrite()
    scope.touchVaultSearchPathsAsync(
        touchVaultSearchPaths,
        currentConfig,
        filesDir,
        listOf(noteId.value)
    )
}

/** Closes the editor and the reader it was opened from, in one step. */
private fun NavHostController.leaveDeletedNote() {
    val below = previousBackStackEntry?.destination
    if (below?.route == AppRoute.NOTE_PATTERN) {
        // The topmost one, however it was opened: a notification's reader has another route.
        popBackStack(below.id, inclusive = true)
    } else {
        popBackStack()
    }
}
