package com.eskerra.go.feature.inbox

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.eskerra.go.core.inbox.InboxEntry
import com.eskerra.go.core.inbox.InboxScope
import com.eskerra.go.core.inbox.InboxSnooze
import com.eskerra.go.core.inbox.ProjectInboxEntries
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteSummary
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.ActiveTodayHubStore
import com.eskerra.go.core.todayhub.TodayHubDiscovery
import com.eskerra.go.core.usecase.DeleteInboxNotes
import com.eskerra.go.core.usecase.LoadInboxSummariesCached
import com.eskerra.go.core.usecase.MoveInboxNotes
import com.eskerra.go.core.usecase.SnoozeInboxNotes
import com.eskerra.go.feature.inbox.InboxUiState
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class InboxViewModel(
    private val config: WorkspaceConfig,
    private val filesDir: File,
    private val loadInboxSummaries: LoadInboxSummariesCached,
    private val deleteInboxNotes: DeleteInboxNotes,
    private val activeTodayHubStore: ActiveTodayHubStore? = null
) : ViewModel() {

    /** Paths per delete or snooze. Unlimited: every batch must reach the sync and search index. */
    private val mutationChannel = Channel<List<String>>(Channel.UNLIMITED)
    val mutations: Flow<List<String>> = mutationChannel.receiveAsFlow()

    private val _uiState = MutableStateFlow<InboxUiState>(InboxUiState.Loading)
    val uiState: StateFlow<InboxUiState> = _uiState.asStateFlow()

    private val _selectedNoteIds = MutableStateFlow<Set<NoteId>>(emptySet())
    val selectedNoteIds: StateFlow<Set<NoteId>> = _selectedNoteIds.asStateFlow()

    private val _isDeleting = MutableStateFlow(false)
    val isDeleting: StateFlow<Boolean> = _isDeleting.asStateFlow()

    private val _deleteError = MutableStateFlow<String?>(null)
    val deleteError: StateFlow<String?> = _deleteError.asStateFlow()

    private var snoozeInboxNotes: SnoozeInboxNotes? = null

    fun configureSnooze(usecase: SnoozeInboxNotes) {
        snoozeInboxNotes = usecase
    }

    private var moveInboxNotes: MoveInboxNotes? = null

    fun configureMove(usecase: MoveInboxNotes) {
        moveInboxNotes = usecase
    }

    private var refreshJob: Job? = null
    private var deleteJob: Job? = null
    private var snoozeWakeJob: Job? = null
    private var hubFolderJob: Job? = null
    private var snoozeActive = true

    /**
     * All inbox notes across hubs from the last load; the UI shows only [activeHubFolder]'s slice.
     * Null until something was read: an inbox that is not known yet must not be shown as empty.
     */
    private var rawSummaries: List<NoteSummary>? = null

    /** What the shown hub contributes; folder `""` is the root hub. */
    private var scope = InboxScope()
    private var hubChosen = false

    init {
        viewModelScope.launch {
            val stored = activeTodayHubStore?.read()?.let { TodayHubDiscovery.directoryOf(it) }
            if (!hubChosen) scope = InboxScope(stored.orEmpty())
            val cached = loadInboxSummaries.readCached(config, filesDir)
            if (cached != null) {
                rawSummaries = cached
                scheduleSnoozeWake()
                _uiState.value = visibleEntries().toInboxUiState(isRefreshing = true)
            }
            if (cached == null && loadInboxSummaries.isLaunchDeferred) {
                // Lets launch settle; blank rather than Empty, which would claim there are no notes.
                if (rawSummaries == null) {
                    _uiState.value = InboxUiState.Content(emptyList(), isRefreshing = true)
                }
            }
            refresh(showFullScreenLoading = cached == null && !loadInboxSummaries.isLaunchDeferred)
        }
        // Sync (and any other writer) refreshes NoteRegistryCache directly. Observe that shared
        // registry so a remote delete drops from the list even if the Compose inboxRefreshSignal
        // path is missed — otherwise the row stays until the user taps and gets "note not found".
        viewModelScope.launch {
            loadInboxSummaries.registryUpdates.collect { registry ->
                if (registry != null) {
                    scope = scope.withCommitTimes(registry)
                    applyExternalInboxSummaries(registry.inboxSourceNotes)
                }
            }
        }
    }

    /** Applies inbox summaries published by the shared registry without starting a new scan. */
    private fun applyExternalInboxSummaries(notes: List<NoteSummary>) {
        rawSummaries = notes
        scheduleSnoozeWake()
        val visible = visibleEntries()
        val isRefreshing = (_uiState.value as? InboxUiState.Content)?.isRefreshing ?: false
        if (visible.isNotEmpty() && visible == currentEntries()) {
            return
        }
        _uiState.value = visible.toInboxUiState(isRefreshing = isRefreshing)
    }

    /**
     * Switches the inbox to [hubScope] (driven by the Today Hub). Re-filters the already-loaded notes
     * without rescanning and drops any selection from a previous hub.
     */
    fun setScope(hubScope: InboxScope) {
        hubChosen = true
        val next = hubScope.withCommitTimes(loadInboxSummaries.registryUpdates.value)
        if (next == scope) return
        val switched = next.hubFolder != scope.hubFolder
        scope = next
        if (switched) {
            _selectedNoteIds.value = emptySet()
            _deleteError.value = null
        }
        if (rawSummaries == null) return
        val isRefreshing = (_uiState.value as? InboxUiState.Content)?.isRefreshing ?: false
        _uiState.value = visibleEntries().toInboxUiState(isRefreshing = isRefreshing)
    }

    /**
     * Follows the hub shown on Home from this scope rather than from an effect after composition:
     * both states then change before the next frame, and the inbox never trails the hub.
     */
    fun followHub(scopes: Flow<InboxScope>) {
        hubFolderJob?.cancel()
        hubFolderJob = viewModelScope.launch { scopes.collect(::setScope) }
    }

    private fun visibleEntries(): List<InboxEntry> = ProjectInboxEntries.project(
        notes = rawSummaries.orEmpty(),
        scope = scope,
        nowEpochMillis = System.currentTimeMillis()
    )

    private fun currentEntries(): List<InboxEntry> =
        (_uiState.value as? InboxUiState.Content)?.entries.orEmpty()

    private fun currentNotes(): List<NoteSummary> =
        currentEntries().filterIsInstance<InboxEntry.Note>().map { it.note }

    fun setSnoozeActive(active: Boolean) {
        if (snoozeActive == active) return
        snoozeActive = active
        if (active) {
            rawSummaries?.let(::applyExternalInboxSummaries)
        } else {
            snoozeWakeJob?.cancel()
        }
    }

    private fun scheduleSnoozeWake() {
        snoozeWakeJob?.cancel()
        if (!snoozeActive) return
        val now = System.currentTimeMillis()
        val next = ProjectInboxEntries.nextChange(rawSummaries.orEmpty(), now) ?: return
        snoozeWakeJob = viewModelScope.launch {
            delay((next - now).coerceAtMost(60_000L))
            rawSummaries?.let(::applyExternalInboxSummaries)
        }
    }

    fun refresh() {
        refresh(
            showFullScreenLoading = rawSummaries == null || _uiState.value is InboxUiState.Error
        )
    }

    fun toggleSelection(noteId: NoteId) {
        if (_isDeleting.value) return
        _deleteError.value = null
        _selectedNoteIds.value = _selectedNoteIds.value.toMutableSet().apply {
            if (contains(noteId)) remove(noteId) else add(noteId)
        }
    }

    fun clearSelection() {
        _deleteError.value = null
        _selectedNoteIds.value = emptySet()
    }

    /** A row that left the list is not acted on: the count no longer shows it. */
    private fun dropUnshownSelection() {
        val shown = currentNotes().mapTo(HashSet()) { it.id }
        _selectedNoteIds.update { selected -> selected.filterTo(HashSet()) { it in shown } }
    }

    fun snoozeSelected(date: LocalDate) {
        val usecase = snoozeInboxNotes ?: return
        if (date <= LocalDate.now()) {
            _deleteError.value = "Choose a date from tomorrow onward."
            return
        }
        dropUnshownSelection()
        if (_isDeleting.value || _selectedNoteIds.value.isEmpty()) return
        val selected = _selectedNoteIds.value
        val hubFolder = scope.hubFolder
        val ids = selected.toList()
        val notes = currentNotes()
        viewModelScope.launch {
            _isDeleting.value = true
            _deleteError.value = null
            try {
                val result = withContext(NonCancellable) {
                    val outcome = usecase(
                        config,
                        filesDir,
                        ids,
                        notes,
                        InboxSnooze.until(date, ZoneId.systemDefault())
                    )
                    if (outcome.succeeded.isNotEmpty()) {
                        mutationChannel.trySend(outcome.succeeded.map { it.value })
                    }
                    outcome
                }
                if (scope.hubFolder == hubFolder && _selectedNoteIds.value == selected) {
                    _selectedNoteIds.value = result.failed.toSet()
                }
                if (result.failed.isNotEmpty() || result.refreshFailed) {
                    _deleteError.value = "Could not snooze all selected notes."
                }
                refresh(showFullScreenLoading = false)
            } finally {
                _isDeleting.value = false
            }
        }
    }

    fun moveSelected(targetHubFolder: String) {
        val usecase = moveInboxNotes ?: return
        dropUnshownSelection()
        if (_isDeleting.value || _selectedNoteIds.value.isEmpty()) return
        val selected = _selectedNoteIds.value
        val hubFolder = scope.hubFolder
        val notes = currentNotes()
        viewModelScope.launch {
            _isDeleting.value = true
            _deleteError.value = null
            try {
                val result = withContext(NonCancellable) {
                    val outcome =
                        usecase(config, filesDir, selected.toList(), notes, targetHubFolder)
                    if (outcome.moved.isNotEmpty()) {
                        mutationChannel.trySend(
                            outcome.moved.flatMap { listOf(it.from.value, it.to.value) }
                        )
                    }
                    outcome
                }
                if (scope.hubFolder == hubFolder && _selectedNoteIds.value == selected) {
                    _selectedNoteIds.value = result.failed.toSet()
                }
                if (result.failed.isNotEmpty() || result.refreshFailed) {
                    _deleteError.value = MOVE_ERROR_MESSAGE
                }
                refresh(showFullScreenLoading = false)
            } finally {
                _isDeleting.value = false
            }
        }
    }

    fun deleteSelected() {
        if (_isDeleting.value) return
        val selected = _selectedNoteIds.value
        if (selected.isEmpty()) return

        val availableNotes = currentNotes()
        val resolvedIds = selected.filter { noteId ->
            availableNotes.any { it.id == noteId }
        }
        if (resolvedIds.isEmpty()) return

        deleteJob?.cancel()
        deleteJob = viewModelScope.launch {
            _deleteError.value = null
            _isDeleting.value = true
            deleteInboxNotes(config, filesDir, resolvedIds, availableNotes).fold(
                onSuccess = {
                    _selectedNoteIds.value = emptySet()
                    _isDeleting.value = false
                    mutationChannel.trySend(resolvedIds.map { it.value })
                    refresh(showFullScreenLoading = false)
                },
                onFailure = { error ->
                    _isDeleting.value = false
                    _deleteError.value = mapDeleteFailure(error)
                }
            )
        }
    }

    private fun refresh(showFullScreenLoading: Boolean) {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            if (showFullScreenLoading && _uiState.value !is InboxUiState.Content) {
                _uiState.value = InboxUiState.Loading
            } else if (showFullScreenLoading) {
                markRefreshing()
            } else {
                markRefreshing()
            }

            loadInboxSummaries(config, filesDir).fold(
                onSuccess = { notes ->
                    rawSummaries = notes
                    scheduleSnoozeWake()
                    val visible = visibleEntries()
                    if (visible.isNotEmpty() && visible == currentEntries()) {
                        markRefreshing(isRefreshing = false)
                    } else {
                        _uiState.value = visible.toInboxUiState(isRefreshing = false)
                    }
                },
                onFailure = { error ->
                    if (_uiState.value is InboxUiState.Content) {
                        markRefreshing(false)
                    } else {
                        _uiState.value = InboxUiState.Error(mapScanFailure(error))
                    }
                }
            )
        }
    }

    private fun markRefreshing(isRefreshing: Boolean = true) {
        when (val state = _uiState.value) {
            is InboxUiState.Content -> _uiState.value = state.copy(isRefreshing = isRefreshing)
            else -> Unit
        }
    }

    private fun List<InboxEntry>.toInboxUiState(isRefreshing: Boolean): InboxUiState =
        if (isEmpty()) {
            InboxUiState.Empty
        } else {
            InboxUiState.Content(this, isRefreshing = isRefreshing)
        }

    companion object {
        const val SCAN_ERROR_MESSAGE = "Could not scan workspace notes."
        const val WORKSPACE_UNAVAILABLE_MESSAGE = "Workspace is not available."
        const val WORKSPACE_MISSING_MESSAGE = "Workspace files are missing."
        const val DELETE_ERROR_MESSAGE = "Could not delete selected entries."
        const val MOVE_ERROR_MESSAGE = "Could not move all selected notes."

        fun factory(
            config: WorkspaceConfig,
            filesDir: File,
            loadInboxSummaries: LoadInboxSummariesCached,
            deleteInboxNotes: DeleteInboxNotes,
            activeTodayHubStore: ActiveTodayHubStore? = null
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = InboxViewModel(
                config,
                filesDir,
                loadInboxSummaries,
                deleteInboxNotes,
                activeTodayHubStore
            ) as T
        }
    }
}
