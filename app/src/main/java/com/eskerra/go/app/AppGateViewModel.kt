package com.eskerra.go.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.BootCacheStore
import com.eskerra.go.data.perf.ColdStartTrace
import com.eskerra.go.data.workspace.GateFingerprintComputer
import com.eskerra.go.data.workspace.WorkspaceStore
import com.eskerra.go.data.workspace.resolveAppGateState
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Stable app-start gate state, independent of Compose recomposition. */
class AppGateViewModel(
    private val workspaceStore: WorkspaceStore,
    private val bootCacheStore: BootCacheStore,
    private val filesDir: File,
    private val switchRepository: suspend (relativePath: String) -> Result<WorkspaceConfig> =
        { Result.failure(IllegalStateException("No repositories")) },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ViewModel() {

    private val _gateState = MutableStateFlow<AppGateState>(AppGateState.Loading)
    val gateState: StateFlow<AppGateState> = _gateState.asStateFlow()

    private val _switchError = MutableStateFlow<String?>(null)
    val switchError: StateFlow<String?> = _switchError.asStateFlow()

    private var switching: Job? = null

    /** Path of a repository that became active in this run, until its launch has settled. */
    private var switchedTo: String? = null

    private var backgroundValidationJob: Job? = null

    init {
        viewModelScope.launch {
            resolveGate()
        }
    }

    override fun onCleared() {
        backgroundValidationJob?.cancel()
        super.onCleared()
    }

    private suspend fun resolveGate() {
        ColdStartTrace.markGateStart()
        val stored = workspaceStore.read().also { ColdStartTrace.log("gate.storeRead") } ?: run {
            _gateState.value = withContext(ioDispatcher) {
                resolveAppGateState(null, filesDir)
            }
            return
        }

        val computedFingerprint = withContext(ioDispatcher) {
            GateFingerprintComputer.compute(stored, filesDir)
        }
        ColdStartTrace.log("gate.fingerprintComputed")
        val cachedFingerprint = bootCacheStore.readFingerprint()

        if (cachedFingerprint != null && cachedFingerprint == computedFingerprint) {
            _gateState.value = AppGateState.Ready(stored)
            ColdStartTrace.markGateReady(fingerprintHit = true, path = "fingerprintHit")
            startBackgroundValidation(stored)
            return
        }

        val localState = withContext(ioDispatcher) {
            resolveAppGateState(stored, filesDir)
        }
        _gateState.value = localState
        ColdStartTrace.markGateReady(
            fingerprintHit = false,
            path = "fullResolve/${localState::class.simpleName}"
        )
        if (localState is AppGateState.Ready) {
            bootCacheStore.saveFingerprint(computedFingerprint)
            startBackgroundValidation(stored)
        } else {
            bootCacheStore.clearFingerprint()
        }
    }

    private fun startBackgroundValidation(stored: WorkspaceConfig) {
        backgroundValidationJob?.cancel()
        backgroundValidationJob = viewModelScope.launch {
            val validated = withContext(ioDispatcher) {
                resolveAppGateState(stored, filesDir)
            }
            when (validated) {
                is AppGateState.Ready -> {
                    val fingerprint = withContext(ioDispatcher) {
                        GateFingerprintComputer.compute(stored, filesDir)
                    }
                    bootCacheStore.saveFingerprint(fingerprint)
                }
                is AppGateState.NeedsSetup -> {
                    bootCacheStore.clearFingerprint()
                    if (_gateState.value is AppGateState.Ready) {
                        _gateState.value = validated
                    }
                }
                AppGateState.Loading -> Unit
            }
        }
    }

    /** Called only after workspace metadata has already been persisted. */
    fun markReady(config: WorkspaceConfig) {
        backgroundValidationJob?.cancel()
        _gateState.value = AppGateState.Ready(config)
        viewModelScope.launch {
            val fingerprint = withContext(ioDispatcher) {
                GateFingerprintComputer.compute(config, filesDir)
            }
            bootCacheStore.saveFingerprint(fingerprint)
        }
    }

    /**
     * Makes another repository the active one. Runs here, as this outlives every screen: what is
     * stored and what is on display must not end up being two different repositories.
     */
    fun switchTo(relativePath: String) {
        if (switching?.isActive == true) return
        _switchError.value = null
        switching = viewModelScope.launch {
            switchRepository(relativePath).fold(
                onSuccess = {
                    switchedTo = it.relativePath
                    markReady(it)
                },
                onFailure = { _switchError.value = it.message ?: "Could not switch repository." }
            )
        }
    }

    fun onSwitchErrorShown() {
        _switchError.value = null
    }

    /** True once after a switch to [relativePath]. */
    fun consumeSwitch(relativePath: String): Boolean =
        (switchedTo == relativePath).also { if (it) switchedTo = null }

    /**
     * Updates in-memory config after remote sync settings or branch reconciliation. One that comes
     * from a repository that was active before is too late.
     */
    fun updateReadyConfig(config: WorkspaceConfig) {
        val shown = (_gateState.value as? AppGateState.Ready)?.config
        if (shown?.relativePath == config.relativePath) {
            _gateState.value = AppGateState.Ready(config)
            viewModelScope.launch {
                val fingerprint = withContext(ioDispatcher) {
                    GateFingerprintComputer.compute(config, filesDir)
                }
                bootCacheStore.saveFingerprint(fingerprint)
            }
        }
    }

    companion object {
        fun factory(
            workspaceStore: WorkspaceStore,
            bootCacheStore: BootCacheStore,
            filesDir: File,
            switchRepository: suspend (relativePath: String) -> Result<WorkspaceConfig>
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = AppGateViewModel(
                workspaceStore = workspaceStore,
                bootCacheStore = bootCacheStore,
                filesDir = filesDir,
                switchRepository = switchRepository
            ) as T
        }
    }
}
