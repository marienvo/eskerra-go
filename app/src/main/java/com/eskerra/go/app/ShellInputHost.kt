package com.eskerra.go.app

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavHostController
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.ActiveTodayHubStore
import com.eskerra.go.core.usecase.CreateInboxNote
import com.eskerra.go.core.usecase.MaintainVaultSearchIndex
import com.eskerra.go.core.usecase.RepairVaultSearchIndex
import com.eskerra.go.core.usecase.SearchVault
import com.eskerra.go.core.usecase.TouchVaultSearchPaths
import com.eskerra.go.feature.sync.AppSyncViewModel
import com.eskerra.go.feature.workspace.ActiveWorkspace
import com.eskerra.go.feature.workspace.ActiveWorkspaceViewModel
import java.io.File
import kotlinx.coroutines.CoroutineScope

/**
 * Assembles the bottom pill's state: the composer of the active workspace, the search input it is multiplexed with,
 * and the share intake that can seed the draft from another app.
 *
 * Owning all three here keeps navigation in one place — a share must land where the pill is
 * actually visible, and only this layer knows both the current route and the nav controller.
 */
@Composable
internal fun rememberShellInput(
    currentConfig: WorkspaceConfig,
    filesDir: File,
    createInboxNote: CreateInboxNote,
    activeTodayHubStore: ActiveTodayHubStore,
    touchVaultSearchPaths: TouchVaultSearchPaths,
    appSyncViewModel: AppSyncViewModel,
    scope: CoroutineScope,
    currentRoute: String?,
    markInboxNotesChanged: () -> Unit,
    searchVault: SearchVault,
    maintainVaultSearchIndex: MaintainVaultSearchIndex,
    repairVaultSearchIndex: RepairVaultSearchIndex,
    navController: NavHostController,
    shareIntake: ShareIntake,
    workspace: ActiveWorkspaceViewModel,
    active: ActiveWorkspace,
    signals: HomeSignals
): AppShellInputState {
    val context = LocalContext.current
    val onSaved: (NoteId) -> Unit = { noteId ->
        markInboxNotesChanged()
        appSyncViewModel.requestSyncAfterWrite()
        scope.touchVaultSearchPathsAsync(
            touchVaultSearchPaths,
            currentConfig,
            filesDir,
            listOf(noteId.value)
        )
        Toast.makeText(context, "Saved", Toast.LENGTH_SHORT).show()
    }
    // Always there, also on a Board: it is where a share lands.
    val inboxInputState = rememberShellNewNoteInputState(
        currentConfig = currentConfig,
        filesDir = filesDir,
        createInboxNote = createInboxNote,
        activeTodayHubStore = activeTodayHubStore,
        onSaved = onSaved,
        shareIntake = shareIntake,
        onSharePrefillApplied = {
            signals.shareArrived++
            when (shareNavAction(currentRoute, active == ActiveWorkspace.Noteflow)) {
                ShareNavAction.NoOp -> Unit
                ShareNavAction.ShowHome ->
                    navController.popBackStack(AppRoute.HOME, inclusive = false)
                ShareNavAction.ShowNoteflowHome -> {
                    workspace.showNoteflow()
                    navController.popBackStack(AppRoute.HOME, inclusive = false)
                }
            }
        }
    )
    val newNoteInputState = if (active is ActiveWorkspace.Board) {
        key(active.ref) {
            rememberBoardNoteInputState(currentConfig, filesDir, active.ref) { noteId ->
                // The new note is on top of whichever list is on screen.
                signals.boardToTop++
                signals.recentToTop++
                onSaved(noteId)
            }
        }
    } else {
        inboxInputState
    }
    return rememberAppShellInputState(
        currentConfig = currentConfig,
        filesDir = filesDir,
        searchVault = searchVault,
        maintainVaultSearchIndex = maintainVaultSearchIndex,
        repairVaultSearchIndex = repairVaultSearchIndex,
        navController = navController,
        currentRoute = currentRoute,
        newNoteInputState = newNoteInputState
    )
}
