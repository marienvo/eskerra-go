package com.eskerra.go.feature.todayhub

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.eskerra.go.core.model.NoteContentError
import com.eskerra.go.core.model.NoteContentException
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.ActiveTodayHubStore
import com.eskerra.go.core.repository.TodayHubSnapshotStore
import com.eskerra.go.core.todayhub.NoteflowDatedNotes
import com.eskerra.go.core.todayhub.TodayHubData
import com.eskerra.go.core.todayhub.TodayHubFrontmatter
import com.eskerra.go.core.todayhub.TodayHubNavigation
import com.eskerra.go.core.todayhub.TodayHubRow
import com.eskerra.go.core.todayhub.TodayHubSnapshot
import com.eskerra.go.core.usecase.LoadTodayHub
import com.eskerra.go.core.usecase.LoadTodayHubRow
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn

/**
 * Drives the Today Hub screen (spec §11): discovers hubs, loads the active hub intro + settings,
 * tracks the selected week, and fetches week rows. Week math and navigation live in `core/todayhub`;
 * this view model only orchestrates and persists the active hub id.
 */
class TodayHubViewModel(
    private val config: WorkspaceConfig,
    private val filesDir: File,
    private val loadTodayHub: LoadTodayHub,
    private val loadTodayHubRow: LoadTodayHubRow,
    private val activeTodayHubStore: ActiveTodayHubStore,
    private val todayHubSnapshotStore: TodayHubSnapshotStore,
    private val today: () -> LocalDate = { Clock.System.todayIn(TimeZone.currentSystemDefault()) }
) : ViewModel() {

    private val _uiState = MutableStateFlow<TodayHubUiState>(TodayHubUiState.Loading)
    val uiState: StateFlow<TodayHubUiState> = _uiState.asStateFlow()

    private val headerState = WorkspaceHeaderState(config.name)
    val header: StateFlow<WorkspaceHeader?> = headerState.flow

    private var requestedHubId: NoteId? = null
    private var loaded: LoadedHub? = null
    private var loadJob: Job? = null
    private var rowJob: Job? = null
    private var warmJob: Job? = null
    private var loadedDay: LocalDate? = null
    private var rowShown = false
    private var pendingNotificationHub: NoteId? = null
    private var deferredRefreshStarted = false

    init {
        loadJob = viewModelScope.launch {
            restoreSnapshot()
            if (_uiState.value is TodayHubUiState.Loading) {
                _uiState.value = TodayHubUiState.Empty
            }
        }
    }

    fun startDeferredRefresh() {
        deferredRefreshStarted = true
        val preferred = pendingNotificationHub
        pendingNotificationHub = null
        load(
            preferredHubId = preferred,
            restoreFromStore = preferred == null,
            restoreSnapshotFirst = _uiState.value is TodayHubUiState.Loading
        )
    }

    fun selectHubFromNotification(noteId: NoteId) {
        if (deferredRefreshStarted) return selectHub(noteId)
        pendingNotificationHub = noteId
        headerState.show(loaded?.data?.hubs.orEmpty(), noteId)
    }

    /** Switches to the hub owning a dated note as it opens, so header and note change together. */
    fun onNotificationNote(noteId: NoteId) {
        val markers = loaded?.data?.hubs.orEmpty().map { it.noteId }
        NoteflowDatedNotes.owningMarker(markers, noteId)?.let(::selectHubFromNotification)
    }

    fun refreshOnDayChange() {
        if (loadedDay != null && loadedDay != today()) retry()
    }

    fun retry() = load(
        preferredHubId = requestedHubId ?: loaded?.data?.activeHubId,
        restoreFromStore = loaded == null
    )

    fun selectHub(noteId: NoteId) {
        if (noteId == (requestedHubId ?: loaded?.data?.activeHubId)) return
        load(preferredHubId = noteId, restoreFromStore = false)
    }

    fun previousWeek() = stepWeek(-1)

    fun nextWeek() = stepWeek(1)

    /**
     * Resets the selected week back to the current week. Used when the user re-taps Home while
     * already on the inbox. Returns `true` when it actually changed the week, so the caller can
     * scroll the list to top only then; `false` when no hub is loaded or already on this week.
     */
    fun resetToCurrentWeek(): Boolean {
        val current = loaded ?: return false
        val currentStem = TodayHubNavigation.currentWeekStem(today(), current.data.settings.start)
        if (current.selectedStem == currentStem) return false
        loaded = current.copy(selectedStem = currentStem)
        emitContent(rowLoading = false, row = null)
        loadRow(current.data, currentStem)
        return true
    }

    private fun stepWeek(delta: Int) {
        val current = loaded ?: return
        val target = TodayHubNavigation.adjacentStem(
            current.navigableStems,
            current.selectedStem,
            delta
        ) ?: return
        loaded = current.copy(selectedStem = target)
        emitContent(rowLoading = false, row = null)
        loadRow(current.data, target)
    }

    private fun load(
        preferredHubId: NoteId?,
        restoreFromStore: Boolean,
        restoreSnapshotFirst: Boolean = false
    ) {
        loadJob?.cancel()
        rowJob?.cancel()
        warmJob?.cancel()
        requestedHubId = preferredHubId
        headerState.show(loaded?.data?.hubs.orEmpty(), preferredHubId)
        loadJob = viewModelScope.launch {
            if (restoreSnapshotFirst) {
                restoreSnapshot()
            }
            if (_uiState.value !is TodayHubUiState.Content &&
                _uiState.value !is TodayHubUiState.Empty
            ) {
                _uiState.value = TodayHubUiState.Loading
            }
            // A switch paints from memory at once; the full load below then only corrects it.
            val cached = preferredHubId?.takeIf { it != loaded?.data?.activeHubId }
                ?.let { loadTodayHub.cached(config, filesDir, it) }
            if (cached != null) showHub(cached, keepSelectedWeek = false)
            val preferred = preferredHubId
                ?: if (restoreFromStore) activeTodayHubStore.read()?.let { NoteId(it) } else null

            val result = loadTodayHub(config, filesDir, preferred)
            ensureActive() // A superseded load must not clear the newer request.
            val data = result.getOrElse { error ->
                requestedHubId = null
                return@launch onLoadFailed(error)
            }
            if (data == null) {
                requestedHubId = null
                loaded = null
                _uiState.value = TodayHubUiState.Empty
                headerState.showWorkspace()
            } else {
                showHub(data, keepSelectedWeek = cached != null, isFinal = true)
                warmOtherHubs(data)
            }
        }
    }

    /** A failed reload keeps what is on screen; only an empty screen shows the error. */
    private fun onLoadFailed(error: Throwable) {
        val content = _uiState.value as? TodayHubUiState.Content
        if (content == null) {
            _uiState.value = TodayHubUiState.Error(messageFor(error))
        } else {
            headerState.show(content.hubs, content.activeHubId)
        }
    }

    /**
     * Shows [data] together with its week row in one state update, so nothing pops in afterwards.
     * [keepSelectedWeek] respects a week the user stepped to since this load first showed the hub.
     * Only the [isFinal] call ends the pending request: until then a retry must target it again.
     */
    private suspend fun showHub(
        data: TodayHubData,
        keepSelectedWeek: Boolean,
        isFinal: Boolean = false
    ) {
        val currentStem = TodayHubNavigation.currentWeekStem(today(), data.settings.start)
        val navigable = TodayHubNavigation.navigableWeekStems(data.availableWeekStems, currentStem)
        fun targetStem() = loaded?.selectedStem
            ?.takeIf { keepSelectedWeek && it in navigable } ?: currentStem
        var stem = targetStem()
        var result = readRow(data, stem)
        while (targetStem() != stem) {
            stem = targetStem()
            result = readRow(data, stem)
        }
        currentCoroutineContext().ensureActive()
        rowJob?.cancel()
        if (isFinal) requestedHubId = null
        val retained = (_uiState.value as? TodayHubUiState.Content)
            ?.takeIf { it.activeHubId == data.activeHubId && it.selectedWeekStem == stem }?.row
        loadedDay = today()
        loaded = LoadedHub(data, navigable, stem)
        activeTodayHubStore.persist(data.activeHubId)
        showRow(result, fallback = retained)
    }

    /** Parses the other hubs' content ahead of a switch; the caches keep it in memory. */
    private fun warmOtherHubs(data: TodayHubData) {
        warmJob = viewModelScope.launch {
            data.hubs.filter { it.noteId != data.activeHubId }.take(MAX_WARM_HUBS).forEach { hub ->
                loadTodayHub.cached(config, filesDir, hub.noteId)?.let {
                    readRow(it, TodayHubNavigation.currentWeekStem(today(), it.settings.start))
                }
            }
        }
    }

    private suspend fun readRow(data: TodayHubData, stem: String) = loadTodayHubRow(
        config = config,
        filesDir = filesDir,
        todayNoteId = data.activeHubId,
        weekStartStem = stem,
        columnCount = data.columnCount
    )

    private fun showRow(result: Result<TodayHubRow>, fallback: TodayHubRow?) = result.fold(
        onSuccess = { row ->
            emitContent(rowLoading = false, row = row)
            saveSnapshotIfCurrentWeek()
        },
        onFailure = { error ->
            if (rowShown) {
                emitContent(rowLoading = false, row = fallback)
            } else {
                _uiState.value = TodayHubUiState.Error(messageFor(error))
            }
        }
    )

    private fun ActiveTodayHubStore.persist(noteId: NoteId) {
        viewModelScope.launch { save(noteId.value) }
    }

    private fun loadRow(data: TodayHubData, stem: String) {
        rowJob?.cancel()
        rowJob = viewModelScope.launch {
            val spinner = launch {
                delay(ROW_NAV_LOADING_DELAY_MS)
                emitContent(rowLoading = true, row = currentRow())
            }
            val result = readRow(data, stem)
            spinner.cancel()
            if (loaded?.selectedStem == stem) showRow(result, fallback = currentRow())
        }
    }

    private fun currentRow(): TodayHubRow? = (_uiState.value as? TodayHubUiState.Content)?.row

    private fun emitContent(rowLoading: Boolean, row: TodayHubRow?) {
        val content = loaded?.toContent(today(), rowLoading, row) ?: return
        if (row != null) rowShown = true
        if (_uiState.value != content) {
            _uiState.value = content
        }
        val shown = requestedHubId ?: pendingNotificationHub ?: content.activeHubId
        headerState.show(content.hubs, shown)
    }

    private suspend fun restoreSnapshot() {
        val snapshot = todayHubSnapshotStore.read(config, filesDir) ?: return
        // A Today Hub snapshot contains all display data needed for its first paint. Wiki-link
        // resolution can use an empty registry until the asynchronous registry refresh arrives.
        val registry = coroutineScope {
            launch { loadTodayHub.prepare(snapshot) }
            loadTodayHub.currentRegistry(config, filesDir)
        } ?: NoteRegistry.fromNotes(emptyList())
        applySnapshot(snapshot, registry)
    }

    private fun applySnapshot(snapshot: TodayHubSnapshot, registry: NoteRegistry) {
        val data = TodayHubData(
            hubs = snapshot.hubs,
            activeHubId = snapshot.activeHubId,
            settings = snapshot.settings,
            introMarkdown = snapshot.introMarkdown,
            availableWeekStems = snapshot.availableWeekStems,
            registry = registry,
            datedLinks = snapshot.datedLinks
        )
        val currentStem = TodayHubNavigation.currentWeekStem(today(), snapshot.settings.start)
        val navigable = TodayHubNavigation.navigableWeekStems(
            snapshot.availableWeekStems,
            currentStem
        )
        loaded = LoadedHub(data, navigable, currentStem)
        emitContent(
            rowLoading = false,
            row = snapshot.row?.takeIf { it.weekStartStem == currentStem }
        )
    }

    private fun saveSnapshotIfCurrentWeek() {
        val current = loaded ?: return
        val content = _uiState.value as? TodayHubUiState.Content ?: return
        val currentStem = TodayHubNavigation.currentWeekStem(today(), current.data.settings.start)
        if (content.selectedWeekStem != currentStem) {
            return
        }
        viewModelScope.launch {
            todayHubSnapshotStore.save(
                config = config,
                filesDir = filesDir,
                snapshot = TodayHubSnapshot(
                    hubs = content.hubs,
                    activeHubId = content.activeHubId,
                    settings = TodayHubFrontmatter.Settings(
                        perpetualType = current.data.settings.perpetualType,
                        columns = current.data.settings.columns,
                        start = current.data.settings.start
                    ),
                    introMarkdown = content.introMarkdown,
                    availableWeekStems = current.data.availableWeekStems,
                    selectedWeekStem = content.selectedWeekStem,
                    row = content.row,
                    datedLinks = content.datedLinks
                )
            )
        }
    }

    private fun messageFor(error: Throwable): String {
        val contentError = (error as? NoteContentException)?.error
        return when (contentError) {
            NoteContentError.InvalidWorkspacePath -> WORKSPACE_UNAVAILABLE_MESSAGE
            NoteContentError.WorkspaceMissing -> WORKSPACE_MISSING_MESSAGE
            NoteContentError.NotFound,
            NoteContentError.InvalidNoteId,
            is NoteContentError.ReadFailed,
            null -> READ_ERROR_MESSAGE
        }
    }

    companion object {
        const val ROW_NAV_LOADING_DELAY_MS = 200L
        const val READ_ERROR_MESSAGE = "Could not open this hub."
        const val WORKSPACE_UNAVAILABLE_MESSAGE = "Workspace is not available."
        const val WORKSPACE_MISSING_MESSAGE = "Workspace files are missing."

        /** Bounds the warm-up well inside the shared 64-entry content and parse caches. */
        private const val MAX_WARM_HUBS = 8

        fun factory(
            config: WorkspaceConfig,
            filesDir: File,
            loadTodayHub: LoadTodayHub,
            loadTodayHubRow: LoadTodayHubRow,
            activeTodayHubStore: ActiveTodayHubStore,
            todayHubSnapshotStore: TodayHubSnapshotStore
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = TodayHubViewModel(
                config = config,
                filesDir = filesDir,
                loadTodayHub = loadTodayHub,
                loadTodayHubRow = loadTodayHubRow,
                activeTodayHubStore = activeTodayHubStore,
                todayHubSnapshotStore = todayHubSnapshotStore
            ) as T
        }
    }
}
