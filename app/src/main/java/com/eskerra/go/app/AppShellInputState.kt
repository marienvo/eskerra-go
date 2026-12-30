package com.eskerra.go.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.usecase.MaintainVaultSearchIndex
import com.eskerra.go.core.usecase.RepairVaultSearchIndex
import com.eskerra.go.core.usecase.SearchVault
import com.eskerra.go.feature.search.SearchViewModel
import java.io.File

data class ShellInputPresentation(
    val searchMode: Boolean,
    val value: String,
    val onSearchModeChange: (Boolean) -> Unit,
    val onValueChange: (String) -> Unit,
    val onSubmit: () -> Unit,
    val submitEnabled: Boolean,
    val isSaving: Boolean,
    val errorMessage: String?,
    val fieldSignal: ShellFieldSignal?,
    val onFieldSignalHandled: () -> Unit,
    val notePlaceholder: String = INBOX_NOTE_PLACEHOLDER,
    val canUndoClear: Boolean = false,
    val onClear: () -> Unit = {},
    val onUndoClear: () -> Unit = {}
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
    // Raised by the search button only, so coming back from a result leaves the keyboard down.
    var searchSignal by remember { mutableStateOf<ShellFieldSignal?>(null) }
    var searchSignalToken by remember { mutableLongStateOf(0L) }

    val presentation = buildShellInputPresentation(
        searchMode = searchMode,
        searchQuery = searchQuery,
        newNoteInputState = newNoteInputState,
        onSearchModeChange = { enabled ->
            if (enabled) {
                searchSignalToken += 1
                searchSignal = ShellFieldSignal.FocusAndSelectAll(searchSignalToken)
                navController.navigate(AppRoute.SEARCH) { launchSingleTop = true }
            } else if (AppRoute.isSearchRoute(currentRoute)) {
                navController.popBackStack()
            }
        },
        onSearchQueryChange = searchViewModel::onQueryChange,
        searchSignal = searchSignal,
        onSearchSignalHandled = { searchSignal = null }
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
    searchSignal: ShellFieldSignal? = null,
    onSearchSignalHandled: () -> Unit = {}
): ShellInputPresentation = if (searchMode) {
    ShellInputPresentation(
        searchMode = true,
        value = searchQuery,
        onSearchModeChange = onSearchModeChange,
        onValueChange = onSearchQueryChange,
        // Results are live: search has nothing to submit.
        onSubmit = {},
        submitEnabled = false,
        isSaving = false,
        errorMessage = null,
        // Search never receives the draft's instructions: a share must never land in the query.
        fieldSignal = searchSignal,
        onFieldSignalHandled = onSearchSignalHandled,
        notePlaceholder = newNoteInputState.placeholder
    )
} else {
    ShellInputPresentation(
        searchMode = false,
        value = newNoteInputState.draft,
        onSearchModeChange = onSearchModeChange,
        onValueChange = newNoteInputState.onDraftChange,
        onSubmit = newNoteInputState.onSave,
        submitEnabled = newNoteInputState.canSave && !newNoteInputState.isSaving,
        isSaving = newNoteInputState.isSaving,
        errorMessage = newNoteInputState.errorMessage,
        fieldSignal = newNoteInputState.fieldSignal,
        onFieldSignalHandled = newNoteInputState.onFieldSignalHandled,
        notePlaceholder = newNoteInputState.placeholder,
        canUndoClear = newNoteInputState.canUndoClear,
        onClear = newNoteInputState.onClear,
        onUndoClear = newNoteInputState.onUndoClear
    )
}
