package com.eskerra.go.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavHostController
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
 * Assembles the bottom pill's state: the inbox composer, the search input it is multiplexed with,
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
    val newNoteInputState = rememberShellNewNoteInputState(
        currentConfig = currentConfig,
        filesDir = filesDir,
        createInboxNote = createInboxNote,
        activeTodayHubStore = activeTodayHubStore,
        touchVaultSearchPaths = touchVaultSearchPaths,
        appSyncViewModel = appSyncViewModel,
        scope = scope,
        currentRoute = currentRoute,
        markInboxNotesChanged = markInboxNotesChanged,
        shareIntake = shareIntake,
        onSharePrefillApplied = {
            signals.shareArrived++
            when (shareNavAction(currentRoute, active == ActiveWorkspace.Noteflow)) {
                ShareNavAction.NoOp -> Unit
                ShareNavAction.PopSearch -> navController.popBackStack()
                ShareNavAction.ShowNoteflowHome -> {
                    workspace.showNoteflow()
                    navController.popBackStack(AppRoute.HOME, inclusive = false)
                }
            }
        }
    )
    val context = LocalContext.current
    val noteNotFound: (String) -> Unit = remember(context) {
        { showNoteNotFoundToast(context, "Note not found") }
    }
    val shellInput = rememberAppShellInputState(
        currentConfig = currentConfig,
        filesDir = filesDir,
        searchVault = searchVault,
        maintainVaultSearchIndex = maintainVaultSearchIndex,
        repairVaultSearchIndex = repairVaultSearchIndex,
        navController = navController,
        currentRoute = currentRoute,
        newNoteInputState = newNoteInputState
    )
    // A Board has no inbox: nothing there may start a note.
    return if (active is ActiveWorkspace.Board) {
        shellInput.copy(
            presentation = shellInput.presentation.copy(composeEnabled = false),
            onTextSelected = null,
            onMissingLinkTapped = noteNotFound
        )
    } else {
        shellInput.copy(
            presentation = shellInput.presentation.copy(
                visible = shellInput.presentation.visible && active != ActiveWorkspace.Restoring
            )
        )
    }
}
