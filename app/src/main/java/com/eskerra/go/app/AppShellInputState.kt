package com.eskerra.go.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.usecase.MaintainVaultSearchIndex
import com.eskerra.go.core.usecase.RepairVaultSearchIndex
import com.eskerra.go.core.usecase.SearchVault
import com.eskerra.go.feature.search.SearchViewModel
import java.io.File

data class ShellInputPresentation(
    val visible: Boolean,
    val searchMode: Boolean,
    val value: String,
    val onSearchModeChange: (Boolean) -> Unit,
    val onValueChange: (String) -> Unit,
    val onSubmit: () -> Unit,
    val submitEnabled: Boolean,
    val isSaving: Boolean,
    val errorMessage: String?,
    val fieldSignal: ShellFieldSignal?
)

internal data class AppShellInputState(
    val presentation: ShellInputPresentation,
    val searchViewModel: SearchViewModel,
    val onTextSelected: (String) -> Unit,
    val onMissingLinkTapped: (String) -> Unit
)

@Composable
internal fun rememberAppShellInputState(
    currentConfig: WorkspaceConfig,
    filesDir: File,
    searchVault: SearchVault,
    maintainVaultSearchIndex: MaintainVaultSearchIndex,
    repairVaultSearchIndex: RepairVaultSearchIndex,
    navController: NavHostController,
    currentRoute: String?,
    newNoteInputState: ShellNewNoteInputState
): AppShellInputState {
    val searchViewModel: SearchViewModel = viewModel(
        key = "search:${currentConfig.remoteUri.orEmpty()}",
        factory = SearchViewModel.factory(
            config = currentConfig,
            filesDir = filesDir,
            searchVault = searchVault,
            maintainVaultSearchIndex = maintainVaultSearchIndex,
            repairVaultSearchIndex = repairVaultSearchIndex
        )
    )
    val searchQuery by searchViewModel.query.collectAsState()
    val searchMode = AppRoute.isSearchRoute(currentRoute)

    val presentation = buildShellInputPresentation(
        searchMode = searchMode,
        searchQuery = searchQuery,
        newNoteInputState = newNoteInputState,
        onSearchModeChange = { enabled ->
            if (enabled) {
                navController.navigate(
                    if (searchQuery.isNotBlank()) AppRoute.search(searchQuery) else AppRoute.SEARCH
                ) { launchSingleTop = true }
            } else if (AppRoute.isSearchRoute(currentRoute)) {
                navController.popBackStack()
            }
        },
        onSearchQueryChange = searchViewModel::onQueryChange,
        onSearchSubmit = {
            navController.navigate(
                if (searchQuery.isNotBlank()) AppRoute.search(searchQuery) else AppRoute.SEARCH
            ) { launchSingleTop = true }
        }
    )
    return AppShellInputState(
        presentation,
        searchViewModel,
        newNoteInputState.onTextSelected,
        newNoteInputState.onMissingLinkTapped
    )
}

internal fun buildShellInputPresentation(
    searchMode: Boolean,
    searchQuery: String,
    newNoteInputState: ShellNewNoteInputState,
    onSearchModeChange: (Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSearchSubmit: () -> Unit
): ShellInputPresentation = if (searchMode) {
    ShellInputPresentation(
        visible = newNoteInputState.visible,
        searchMode = true,
        value = searchQuery,
        onSearchModeChange = onSearchModeChange,
        onValueChange = onSearchQueryChange,
        onSubmit = onSearchSubmit,
        submitEnabled = searchQuery.isNotBlank(),
        isSaving = false,
        errorMessage = null,
        // Search never receives focus/caret instructions: a share must never land in the query.
        fieldSignal = null
    )
} else {
    ShellInputPresentation(
        visible = newNoteInputState.visible,
        searchMode = false,
        value = newNoteInputState.draft,
        onSearchModeChange = onSearchModeChange,
        onValueChange = newNoteInputState.onDraftChange,
        onSubmit = newNoteInputState.onSave,
        submitEnabled = newNoteInputState.canSave && !newNoteInputState.isSaving,
        isSaving = newNoteInputState.isSaving,
        errorMessage = newNoteInputState.errorMessage,
        fieldSignal = newNoteInputState.fieldSignal
    )
}
