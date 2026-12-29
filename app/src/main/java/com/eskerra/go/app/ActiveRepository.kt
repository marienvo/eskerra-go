package com.eskerra.go.app

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.ActiveTodayHubStore
import com.eskerra.go.core.repository.LinkPreviewRepository
import com.eskerra.go.core.repository.MarkdownRenderSettingsRepository
import com.eskerra.go.core.repository.SyncStateRepository
import com.eskerra.go.data.workspace.StoredRepositories
import com.eskerra.go.feature.setup.WorkspaceSetupScreen
import com.eskerra.go.feature.setup.WorkspaceSetupViewModel
import java.io.File

/** Provides [content] with what belongs to the active repository, and rebuilds it for another. */
@Composable
internal fun ActiveRepository(
    repositories: RepositoryUseCases,
    config: WorkspaceConfig,
    filesDir: File,
    renderSettingsRepository: MarkdownRenderSettingsRepository,
    linkPreviewRepository: LinkPreviewRepository?,
    onSwitch: (relativePath: String) -> Unit,
    onLeft: () -> Unit,
    content: @Composable (ActiveTodayHubStore, SyncStateRepository) -> Unit
) {
    RepositoryScope(config.relativePath) {
        val hubStore = remember { repositories.activeHubStoreOf(config.relativePath) }
        val syncState = remember { repositories.syncStateOf(config.relativePath) }
        DisposableEffect(Unit) { onDispose(onLeft) }
        CompositionLocalProvider(
            LocalRepositories provides repositories,
            LocalSwitchRepository provides onSwitch,
            LocalBoardUseCases provides LocalBoardUseCases.current?.copy(activeStore = hubStore)
        ) {
            ProvideMarkdownRenderSettings(
                renderSettingsRepository,
                config,
                filesDir,
                linkPreviewRepository
            ) {
                content(hubStore, syncState)
            }
        }
    }
}

@Composable
internal fun AfterSwitchEffects(
    gateViewModel: AppGateViewModel,
    launchSettled: Boolean,
    config: WorkspaceConfig?,
    refreshNotifications: (WorkspaceConfig) -> Unit
) {
    val context = LocalContext.current
    val error by gateViewModel.switchError.collectAsState()
    LaunchedEffect(error) {
        val message = error ?: return@LaunchedEffect
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        gateViewModel.onSwitchErrorShown()
    }
    LaunchedEffect(launchSettled, config?.relativePath) {
        if (launchSettled && config != null && gateViewModel.consumeSwitch(config.relativePath)) {
            refreshNotifications(config)
        }
    }
}

/** Shown while there is no repository to open, or when the files of the active one are damaged. */
@Composable
internal fun AppSetupRoute(
    repositories: RepositoryUseCases,
    gateViewModel: AppGateViewModel,
    filesDir: File,
    recoveryMessage: String?
) {
    val setupViewModel: WorkspaceSetupViewModel = viewModel(
        factory = WorkspaceSetupViewModel.factory(repositories.setUp, filesDir, recoveryMessage)
    )
    val stored by repositories.stored.collectAsState(initial = StoredRepositories())
    WorkspaceSetupScreen(
        state = setupViewModel.uiState,
        onNameChange = setupViewModel::onNameChange,
        onBranchChange = setupViewModel::onBranchChange,
        onRemoteUriChange = setupViewModel::onRemoteUriChange,
        onCredentialChange = setupViewModel::onCredentialChange,
        onModeChange = setupViewModel::onModeChange,
        onSubmit = { setupViewModel.submit(gateViewModel::markReady) },
        otherRepositories = {
            OtherRepositories(
                stored.all.filter { it.relativePath != stored.activePath },
                gateViewModel::switchTo
            )
        }
    )
}

@Composable
private fun OtherRepositories(
    repositories: List<WorkspaceConfig>,
    onOpen: (relativePath: String) -> Unit
) {
    if (repositories.isEmpty()) return
    Column(modifier = Modifier.padding(bottom = 16.dp)) {
        Text("Open another repository", style = MaterialTheme.typography.titleSmall)
        repositories.forEach { config ->
            OutlinedButton(onClick = { onOpen(config.relativePath) }) { Text(config.name) }
        }
    }
}
