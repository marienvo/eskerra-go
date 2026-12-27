package com.eskerra.go.feature.todayhub

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.ActiveTodayHubStore
import com.eskerra.go.core.repository.TodayHubSnapshotStore
import com.eskerra.go.core.todayhub.NoteflowDatedNotes
import com.eskerra.go.core.todayhub.TodayHubData
import com.eskerra.go.core.todayhub.TodayHubDiscovery
import com.eskerra.go.core.todayhub.TodayHubNavigation
import com.eskerra.go.core.todayhub.TodayHubSnapshot
import com.eskerra.go.core.todayhub.WeekLineAnchor
import com.eskerra.go.core.todayhub.WeekRowTarget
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
    private val selection = WeekSelection(today)
    val weekReveal: StateFlow<WeekReveal?> = selection.reveal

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

    /** The week [noteId] stands for, or null when it is an ordinary note. */
    suspend fun weekTargetOf(noteId: NoteId): WeekRowTarget? {
        if (!TodayHubDiscovery.hasRowFileName(noteId)) return null
        val markers = loaded?.data?.hubs?.map { it.noteId }
            ?: loadTodayHub.markers(config, filesDir)
        return TodayHubDiscovery.weekRowTarget(markers, noteId)
    }

    /** Shows [target] on Home, switching noteflows when needed. */
    fun openWeek(target: WeekRowTarget, anchor: WeekLineAnchor?) {
        selection.open(target, anchor)
        val current = loaded
        val hubId = target.hubId
        when {
            !deferredRefreshStarted -> selectHubFromNotification(hubId)
            current?.data?.activeHubId == hubId && (requestedHubId ?: hubId) == hubId ->
                showWeek(current, target.weekStartStem)
            else -> load(preferredHubId = hubId, restoreFromStore = false)
        }
    }

    fun onWeekRevealed(requestId: Long) = selection.onRevealed(requestId)

    fun refreshOnDayChange() {
        if (loadedDay != null && loadedDay != today()) retry()
    }

    fun retry() = load(
        preferredHubId = requestedHubId ?: loaded?.data?.activeHubId,
        restoreFromStore = loaded == null
    )

    fun selectHub(noteId: NoteId) {
        if (noteId == (requestedHubId ?: loaded?.data?.activeHubId)) return
        selection.clear()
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
        selection.clear()
        val current = loaded ?: return false
        val currentStem = TodayHubNavigation.currentWeekStem(today(), current.data.settings.start)
        if (current.selectedStem == currentStem) return false
        showWeek(current, currentStem)
        return true
    }

    private fun stepWeek(delta: Int) {
        val current = loaded ?: return
        val target = TodayHubNavigation.adjacentStem(
            current.navigableStems,
            current.selectedStem,
            delta
        ) ?: return
        selection.pick(WeekRowTarget(current.data.activeHubId, target))
        showWeek(current, target)
    }

    private fun showWeek(current: LoadedHub, stem: String) {
        val stems = selection.navigable(current.data.activeHubId, current.navigableStems)
        loaded = current.copy(navigableStems = stems, selectedStem = stem)
        loadRow(current.data, stem)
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
            if (cached != null) showHub(cached)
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
                showHub(data, isFinal = true)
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
            // The reload also cancelled a week step whose row never got here.
            loaded = loaded?.copy(selectedStem = content.selectedWeekStem)
            headerState.show(content.hubs, content.activeHubId)
        }
    }

    /**
     * Shows [data] together with its week row in one state update, so nothing pops in afterwards.
     * The week is the one picked for this hub, else the current one.
     * Only the [isFinal] call ends the pending request: until then a retry must target it again.
     */
    private suspend fun showHub(data: TodayHubData, isFinal: Boolean = false) {
        val currentStem = TodayHubNavigation.currentWeekStem(today(), data.settings.start)
        val onDisk = TodayHubNavigation.navigableWeekStems(data.availableWeekStems, currentStem)
        val intro = HubMarkdown.of(data.introMarkdown, loadTodayHub::parsed)
        fun targetStem() = selection.stemFor(data.activeHubId) ?: currentStem
        var stem = targetStem()
        var result = readRow(data, stem)
        while (targetStem() != stem) {
            stem = targetStem()
            result = readRow(data, stem)
        }
        currentCoroutineContext().ensureActive()
        rowJob?.cancel()
        if (isFinal) requestedHubId = null
        val retained = shownRow(data.activeHubId, stem)
        loadedDay = today()
        loaded = LoadedHub(data, selection.navigable(data.activeHubId, onDisk), stem, intro)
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
    ).map { PreparedRow.of(it, loadTodayHub::parsed) }

    private fun showRow(result: Result<PreparedRow>, fallback: PreparedRow?) = result.fold(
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

    /** The previous week stays until the new row is here; only a slow read shows its spinner. */
    private fun loadRow(data: TodayHubData, stem: String) {
        rowJob?.cancel()
        rowJob = viewModelScope.launch {
            val spinner = launch {
                delay(ROW_NAV_LOADING_DELAY_MS)
                emitContent(rowLoading = true, row = shownRow(data.activeHubId, stem))
            }
            val result = readRow(data, stem)
            spinner.cancel()
            if (loaded?.selectedStem == stem) {
                showRow(result, fallback = shownRow(data.activeHubId, stem))
            }
        }
    }

    /** The row on screen, if it is that of [hubId] and [stem]. */
    private fun shownRow(hubId: NoteId, stem: String): PreparedRow? =
        (_uiState.value as? TodayHubUiState.Content)
            ?.takeIf { it.activeHubId == hubId && it.selectedWeekStem == stem }
            ?.let { content -> content.row?.let { PreparedRow(it, content.columns) } }

    private fun emitContent(rowLoading: Boolean, row: PreparedRow?) {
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

    private suspend fun applySnapshot(snapshot: TodayHubSnapshot, registry: NoteRegistry) {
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
        val intro = HubMarkdown.of(data.introMarkdown, loadTodayHub::parsed)
        val row = snapshot.row?.takeIf { it.weekStartStem == currentStem }
            ?.let { PreparedRow.of(it, loadTodayHub::parsed) }
        loaded = LoadedHub(data, navigable, currentStem, intro)
        emitContent(rowLoading = false, row = row)
    }

    private fun saveSnapshotIfCurrentWeek() {
        val current = loaded ?: return
        val content = _uiState.value as? TodayHubUiState.Content ?: return
        val currentStem = TodayHubNavigation.currentWeekStem(today(), current.data.settings.start)
        if (content.selectedWeekStem != currentStem) {
            return
        }
        viewModelScope.launch {
            todayHubSnapshotStore.save(config, filesDir, current.toSnapshot(content))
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
