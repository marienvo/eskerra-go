package com.eskerra.go.app

import androidx.compose.runtime.staticCompositionLocalOf
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.SyncStateRepository
import com.eskerra.go.core.usecase.RemoveRepository
import com.eskerra.go.core.usecase.SwitchRepository
import com.eskerra.go.core.usecase.VaultSyncCoordinator
import com.eskerra.go.data.todayhub.DataStoreActiveTodayHubStore
import com.eskerra.go.data.workspace.StoredRepositories
import com.eskerra.go.data.workspace.WorkspaceSetupCompletion
import kotlinx.coroutines.flow.Flow

/** What the app needs to have more than one repository; provided by the activity. */
class RepositoryUseCases(
    val stored: Flow<StoredRepositories>,
    val syncStateOf: (relativePath: String) -> SyncStateRepository,
    /** Which noteflow or Board each repository was left on. */
    val activeHubStoreOf: (relativePath: String) -> DataStoreActiveTodayHubStore,
    /** Requests a sync of every repository. */
    val coordinator: VaultSyncCoordinator,
    /** Sets up the first repository, or the active one again when its files are damaged. */
    val setUp: WorkspaceSetupCompletion,
    val add: WorkspaceSetupCompletion,
    val switch: SwitchRepository,
    val remove: RemoveRepository,
    /** Scans the repository that just became active, and plans its reminders. */
    val refreshNotifications: (WorkspaceConfig) -> Unit
)

val LocalRepositories = staticCompositionLocalOf<RepositoryUseCases> {
    error("No repositories provided")
}

/** Makes another repository the active one. Everything below [App] is rebuilt when it succeeds. */
internal val LocalSwitchRepository = staticCompositionLocalOf<(relativePath: String) -> Unit> { {} }
