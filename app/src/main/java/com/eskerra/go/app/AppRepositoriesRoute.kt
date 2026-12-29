package com.eskerra.go.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.eskerra.go.feature.repositories.RepositoriesScreen
import com.eskerra.go.feature.repositories.RepositoriesViewModel
import com.eskerra.go.feature.setup.WorkspaceSetupPurpose
import com.eskerra.go.feature.setup.WorkspaceSetupScreen
import com.eskerra.go.feature.setup.WorkspaceSetupViewModel
import java.io.File

@Composable
internal fun AppRepositoriesRoute(
    syncIndicator: ShellSyncIndicatorState?,
    filesDir: File,
    onAdd: () -> Unit
) {
    val useCases = LocalRepositories.current
    val observers = LocalSyncObservers.current
    val switch = LocalSwitchRepository.current
    val repositoriesViewModel: RepositoriesViewModel = viewModel(
        factory = RepositoriesViewModel.factory(
            countUnpushed = { observers.unpushed.count(it, filesDir) },
            remove = { useCases.remove(it, filesDir) }
        )
    )
    val state by repositoriesViewModel.uiState.collectAsState()
    RepositoriesScreen(
        repositories = syncIndicator?.repositories.orEmpty(),
        state = state,
        syncLine = { syncLineText(it, notes = null, hint = false) },
        onSwitch = { switch(it.relativePath) },
        onAdd = onAdd,
        onAskToRemove = repositoriesViewModel::askToRemove,
        onConfirmRemove = repositoriesViewModel::confirm,
        onDismissRemove = repositoriesViewModel::dismiss
    )
}

/** The new repository does not become the active one: that is a choice of its own. */
@Composable
internal fun AppAddRepositoryRoute(filesDir: File, requestSync: () -> Unit, onAdded: () -> Unit) {
    val setUp = LocalRepositories.current.add
    val setupViewModel: WorkspaceSetupViewModel = viewModel(
        factory = WorkspaceSetupViewModel.factory(setUp, filesDir, recoveryMessage = null)
    )
    WorkspaceSetupScreen(
        state = setupViewModel.uiState,
        purpose = WorkspaceSetupPurpose.Add,
        contentPadding = shellScrollContentPadding(),
        onNameChange = setupViewModel::onNameChange,
        onBranchChange = setupViewModel::onBranchChange,
        onRemoteUriChange = setupViewModel::onRemoteUriChange,
        onCredentialChange = setupViewModel::onCredentialChange,
        onModeChange = setupViewModel::onModeChange,
        onSubmit = {
            setupViewModel.submit {
                requestSync()
                onAdded()
            }
        }
    )
}
