package com.eskerra.go.feature.sync

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.eskerra.go.core.model.DurableSyncRecord
import com.eskerra.go.core.model.DurableSyncStatus
import com.eskerra.go.core.model.SafeSyncDiagnostic
import com.eskerra.go.core.model.SyncPreflightSummary
import com.eskerra.go.core.model.SyncProgressStep
import com.eskerra.go.core.model.SyncRecoveryAction
import com.eskerra.go.core.model.SyncStatusSummary
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.SyncStateRepository
import com.eskerra.go.core.repository.VaultSyncScheduler
import com.eskerra.go.core.usecase.VaultSyncCoordinator
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** App-scoped sync state for the shell indicator and sync screen. */
class AppSyncViewModel(
    private var config: WorkspaceConfig,
    private val loadSyncStatus: suspend (WorkspaceConfig) -> SyncStatusSummary,
    private val refreshRemoteSyncStatus: suspend (WorkspaceConfig) -> SyncStatusSummary,
    private val buildSyncPreflight: suspend (WorkspaceConfig) -> SyncPreflightSummary,
    private val buildSafeSyncDiagnostic: suspend (WorkspaceConfig) -> SafeSyncDiagnostic,
    private val syncStateRepository: SyncStateRepository,
    private val vaultSyncScheduler: VaultSyncScheduler,
    private val readConfig: suspend () -> WorkspaceConfig? = { null },
    private val refreshDebounceMs: Long = DEFAULT_REFRESH_DEBOUNCE_MS,
    private val clock: () -> Long = System::currentTimeMillis,
    private val coordinator: VaultSyncCoordinator =
        VaultSyncCoordinator(syncStateRepository, vaultSyncScheduler, clock)
) : ViewModel() {

    private val _uiState = MutableStateFlow<SyncUiState>(SyncUiState.Loading)
    val uiState: StateFlow<SyncUiState> = _uiState.asStateFlow()
    val durableSyncRecord: Flow<DurableSyncRecord> = syncStateRepository.record

    /**
     * One event per finished sync, carrying the config as it is afterwards. A flow rather than a
     * callback: this ViewModel outlives the composition, so it must not hold on to its state.
     */
    private val completionChannel = Channel<WorkspaceConfig>(Channel.CONFLATED)
    val syncCompletions: Flow<WorkspaceConfig> = completionChannel.receiveAsFlow()

    /** Shell-only spinner intent. */
    private val syncSpinnerRequested = MutableStateFlow(false)

    /** Held true for [SYNC_SPINNER_HOLD_MS] after requested work ends to avoid a shell flash. */
    private val _syncSpinnerVisible = MutableStateFlow(false)
    val syncSpinnerVisible: StateFlow<Boolean> = _syncSpinnerVisible.asStateFlow()

    /**
     * True only while a manual pull-to-refresh is the reason a sync is in flight, so the home
     * screen's pull indicator never appears for boot/foreground/write-triggered auto syncs (those
     * show only the hamburger badge spinner). Cleared on the same falling edge as
     * [syncSpinnerVisible], so it never outlives the sync it was requested for.
     */
    private val _pullRefreshing = MutableStateFlow(false)
    val pullRefreshing: StateFlow<Boolean> = _pullRefreshing.asStateFlow()

    private var loadJob: Job? = null
    private var lastRemoteRefreshAtMs: Long = -1L
    private var lastStatusSummary: SyncStatusSummary? = null
    private var previousRecord: DurableSyncRecord? = null
    private var observeJob: Job? = null

    init {
        viewModelScope.launch {
            syncSpinnerRequested
                .holdTrueAtLeast(SYNC_SPINNER_HOLD_MS)
                .collect { visible ->
                    _syncSpinnerVisible.value = visible
                    if (!visible) {
                        _pullRefreshing.value = false
                    }
                }
        }
    }

    private fun ensureObservingDurableState() {
        if (observeJob == null) {
            observeJob = viewModelScope.launch {
                syncStateRepository.record.collect { record ->
                    handleDurableSyncRecord(record)
                }
            }
        }
    }

    private suspend fun handleDurableSyncRecord(record: DurableSyncRecord) {
        val previous = previousRecord
        previousRecord = record
        // DataStore conflates, so judge by what changed, not by which states were seen in between.
        val finished = previous != null && record.finishedSince(previous)
        if (finished) {
            readConfig()?.let { config = it }
            completionChannel.trySend(config)
        }

        when (val status = record.status) {
            is DurableSyncStatus.Running -> {
                syncSpinnerRequested.value = true
                val currentSummary = currentOrLoadedSummary()
                val step = SyncProgressStep.entries.find { it.name == status.step }
                    ?: SyncProgressStep.ValidatingWorkspace
                _uiState.value = SyncUiState.Syncing(
                    status = currentSummary,
                    step = step
                )
            }

            is DurableSyncStatus.Pending -> if (record.pushDueAtEpochMs > clock()) {
                // Bundling saves: nothing is running yet.
                syncSpinnerRequested.value = false
                emitReadyStateNow(loadSyncStatus(config).also { lastStatusSummary = it })
            } else {
                syncSpinnerRequested.value = true
                val currentSummary = currentOrLoadedSummary()
                if (_uiState.value !is SyncUiState.Syncing) {
                    _uiState.value = SyncUiState.Syncing(
                        status = currentSummary,
                        step = SyncProgressStep.ValidatingWorkspace
                    )
                }
            }

            is DurableSyncStatus.Synced -> {
                syncSpinnerRequested.value = false
                val freshSummary = loadSyncStatus(config).also {
                    lastStatusSummary = it
                }
                if (finished) {
                    _uiState.value = SyncUiState.Success(
                        status = freshSummary,
                        committed = true,
                        pushed = true,
                        pulled = true
                    )
                } else if (_uiState.value is SyncUiState.Loading ||
                    _uiState.value is SyncUiState.Syncing
                ) {
                    emitReadyStateNow(freshSummary)
                }
            }

            is DurableSyncStatus.Retrying -> {
                syncSpinnerRequested.value = false
                val currentSummary = currentOrLoadedSummary()
                _uiState.value = SyncUiState.Error(
                    status = currentSummary,
                    message = status.reason,
                    recoveryAction = SyncRecoveryAction(
                        hint = status.reason,
                        suggestOpenSettings = false
                    )
                )
            }

            is DurableSyncStatus.Blocked -> {
                syncSpinnerRequested.value = false
                val currentSummary = currentOrLoadedSummary()
                _uiState.value = SyncUiState.Error(
                    status = currentSummary,
                    message = status.reason,
                    recoveryAction = SyncRecoveryAction(
                        hint = status.reason,
                        suggestOpenSettings = true
                    )
                )
            }
        }
    }

    private fun DurableSyncRecord.finishedSince(previous: DurableSyncRecord): Boolean =
        completedGeneration > previous.completedGeneration ||
            (status is DurableSyncStatus.Synced && status != previous.status)

    private suspend fun currentOrLoadedSummary(): SyncStatusSummary =
        lastStatusSummary ?: loadSyncStatus(config).also { lastStatusSummary = it }

    fun refreshRemoteStatus(force: Boolean = false) {
        ensureObservingDurableState()
        if (_uiState.value is SyncUiState.Syncing) {
            return
        }

        val now = clock()
        if (!force &&
            lastRemoteRefreshAtMs >= 0L &&
            now - lastRemoteRefreshAtMs < refreshDebounceMs
        ) {
            return
        }

        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            // Keep showing what is known while GitHub is asked.
            if (_uiState.value !is SyncUiState.Ready) _uiState.value = SyncUiState.Loading
            val summary = refreshRemoteSyncStatus(config)
            lastStatusSummary = summary
            emitReadyState(summary)
            lastRemoteRefreshAtMs = clock()
        }
    }

    fun refreshLocalStatus() {
        ensureObservingDurableState()
        if (_uiState.value is SyncUiState.Syncing) {
            return
        }

        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.value = SyncUiState.Loading
            val summary = loadSyncStatus(config)
            lastStatusSummary = summary
            emitReadyState(summary)
        }
    }

    fun refreshLocalStatusQuietly() {
        ensureObservingDurableState()
        if (_uiState.value is SyncUiState.Syncing) {
            return
        }

        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val summary = loadSyncStatus(config)
            lastStatusSummary = summary
            emitReadyState(summary)
        }
    }

    fun reconcileOnBoot() {
        ensureObservingDurableState()
        viewModelScope.launch {
            vaultSyncScheduler.reconcile()
        }
    }

    fun syncNow() {
        ensureObservingDurableState()
        viewModelScope.launch {
            if (config.remoteUri.isNullOrBlank()) {
                refreshLocalStatusQuietly()
                return@launch
            }
            coordinator.requestNow()
        }
    }

    /**
     * Manual pull-to-refresh entry point. Identical to [syncNow], but also drives
     * [pullRefreshing] so the home screen's own refresh indicator shows for this sync — and only
     * this kind of sync, never an automatic one. If an automatic sync is already in flight, the
     * coalesced sync this joins is the one the pull indicator waits on.
     */
    fun syncFromPull() {
        ensureObservingDurableState()
        _pullRefreshing.value = true
        viewModelScope.launch {
            if (config.remoteUri.isNullOrBlank()) {
                _pullRefreshing.value = false
                refreshLocalStatusQuietly()
                return@launch
            }
            coordinator.requestNow()
        }
    }

    /** Sole entry point for automatic syncs that should run at once: app start and return. */
    fun requestAutoSync() {
        request(onUnavailable = {}) { coordinator.requestNow() }
    }

    /** A note was written; its push is bundled with the ones that follow shortly. */
    fun requestSyncAfterWrite(
        onGenerationRequested: (Long) -> Unit = {},
        onUnavailable: () -> Unit = {}
    ) {
        request(onUnavailable) { coordinator.requestAfterWrite(onGenerationRequested) }
    }

    fun onEnteredApp() = coordinator.onEnteredApp()

    /** A retry waiting on its backoff need not wait once the network is back. */
    fun onNetworkAvailable() {
        viewModelScope.launch { coordinator.onNetworkRestored() }
    }

    fun onLeftApp() {
        viewModelScope.launch { coordinator.onLeftApp() }
    }

    private fun request(onUnavailable: () -> Unit, record: suspend () -> Unit) {
        ensureObservingDurableState()
        viewModelScope.launch {
            if (config.remoteUri.isNullOrBlank()) {
                refreshLocalStatusQuietly()
                return@launch
            }
            // Recorded first: a blocked sync stays pending and the worker reports why.
            record()
            if (!buildSyncPreflight(config).canSync) {
                onUnavailable()
                refreshLocalStatusQuietly()
            }
        }
    }

    private suspend fun emitReadyState(status: SyncStatusSummary) {
        if (_uiState.value is SyncUiState.Syncing) {
            return
        }
        emitReadyStateNow(status)
    }

    /** Emits Ready state with fresh preflight and diagnostic summaries. */
    private suspend fun emitReadyStateNow(status: SyncStatusSummary) {
        val preflight = buildSyncPreflight(config)
        val diagnostic = buildSafeSyncDiagnostic(config)
        _uiState.value = SyncUiState.Ready(
            status = status,
            remoteUri = config.remoteUri,
            branch = config.branch,
            preflight = preflight,
            diagnostic = diagnostic
        )
    }

    companion object {
        const val DEFAULT_REFRESH_DEBOUNCE_MS = 30_000L
        const val SYNC_SPINNER_HOLD_MS = 450L

        fun factory(
            config: WorkspaceConfig,
            loadSyncStatus: suspend (WorkspaceConfig) -> SyncStatusSummary,
            refreshRemoteSyncStatus: suspend (WorkspaceConfig) -> SyncStatusSummary,
            buildSyncPreflight: suspend (WorkspaceConfig) -> SyncPreflightSummary,
            buildSafeSyncDiagnostic: suspend (WorkspaceConfig) -> SafeSyncDiagnostic,
            syncStateRepository: SyncStateRepository,
            vaultSyncScheduler: VaultSyncScheduler,
            readConfig: suspend () -> WorkspaceConfig? = { null }
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = AppSyncViewModel(
                config = config,
                loadSyncStatus = loadSyncStatus,
                refreshRemoteSyncStatus = refreshRemoteSyncStatus,
                buildSyncPreflight = buildSyncPreflight,
                buildSafeSyncDiagnostic = buildSafeSyncDiagnostic,
                syncStateRepository = syncStateRepository,
                vaultSyncScheduler = vaultSyncScheduler,
                readConfig = readConfig
            ) as T
        }
    }
}
