package com.eskerra.go.feature.repositories

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.eskerra.go.core.model.WorkspaceConfig
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What removing a repository would lose. */
sealed interface RemovalLoss {
    data object Counting : RemovalLoss

    /** Without a remote there is no other copy of anything. */
    data object Everything : RemovalLoss
    data object Unknown : RemovalLoss
    data class Notes(val count: Int) : RemovalLoss
}

data class RepositoriesUiState(
    /** The repository the user is asked about. */
    val confirming: WorkspaceConfig? = null,
    val loss: RemovalLoss = RemovalLoss.Counting,
    /** Path of the repository that is being removed. */
    val removing: String? = null,
    val errorMessage: String? = null
)

/** Owns the removal of a repository: what it would lose, the question, and the removal itself. */
class RepositoriesViewModel(
    private val countUnpushed: suspend (WorkspaceConfig) -> Int?,
    private val remove: suspend (relativePath: String) -> Result<Unit>
) : ViewModel() {
    private val _uiState = MutableStateFlow(RepositoriesUiState())
    val uiState: StateFlow<RepositoriesUiState> = _uiState.asStateFlow()

    private var counting: Job? = null

    fun askToRemove(config: WorkspaceConfig) {
        if (_uiState.value.removing != null) return
        counting?.cancel()
        val hasRemote = !config.remoteUri.isNullOrBlank()
        _uiState.value = RepositoriesUiState(
            confirming = config,
            loss = if (hasRemote) RemovalLoss.Counting else RemovalLoss.Everything
        )
        if (!hasRemote) return
        counting = viewModelScope.launch {
            val count = countUnpushed(config)
            _uiState.value = _uiState.value.copy(
                loss = count?.let(RemovalLoss::Notes) ?: RemovalLoss.Unknown
            )
        }
    }

    fun dismiss() {
        counting?.cancel()
        _uiState.value = _uiState.value.copy(confirming = null)
    }

    /** Only once the user could read what is lost. */
    fun confirm() {
        val state = _uiState.value
        val config = state.confirming ?: return
        if (state.loss == RemovalLoss.Counting) return
        _uiState.value = RepositoriesUiState(removing = config.relativePath)
        viewModelScope.launch {
            val failed = remove(config.relativePath).isFailure
            _uiState.value = RepositoriesUiState(
                errorMessage = if (failed) "Could not remove \"${config.name}\"." else null
            )
        }
    }

    companion object {
        fun factory(
            countUnpushed: suspend (WorkspaceConfig) -> Int?,
            remove: suspend (relativePath: String) -> Result<Unit>
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                RepositoriesViewModel(countUnpushed, remove) as T
        }
    }
}
