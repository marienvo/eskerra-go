package com.eskerra.go.app

import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.usecase.WarmNote
import com.eskerra.go.feature.todayhub.TodayHubViewModel
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** How long a note tap waits for the target to warm before navigating regardless. */
internal const val NOTE_OPEN_WARM_BUDGET_MS = 150L

/**
 * Waits up to [NOTE_OPEN_WARM_BUDGET_MS] for [noteId]'s content and parsed body to warm — the same
 * [WarmNote] step the background prefetch scheduler uses — before navigating to it. A target that
 * is already warm (from prefetch, or a prior visit still in cache) returns immediately, so this
 * budget is only ever spent on a genuine miss; a note that is still cold once the budget elapses
 * still navigates, and the reader's own `Loading` state covers the remainder.
 *
 * Every note-opening tap in the app routes through this so the wait is consistent whether the tap
 * lands on a link inside a note, an ambiguous-link pick, an inbox tile, a Today Hub cell link, or a
 * search result.
 */
/** Coordinates pending note opens so a newer tap always wins over an older warming request. */
internal class NoteOpenGate {
    private var pendingOpen: Job? = null
    private var latestRequestId = 0L

    /** Drops a pending open in favour of a newer request, whose id this returns. */
    fun supersede(): Long {
        pendingOpen?.cancel()
        return ++latestRequestId
    }

    fun isLatest(requestId: Long): Boolean = requestId == latestRequestId

    fun open(
        scope: CoroutineScope,
        resolve: suspend () -> Unit = {},
        warm: suspend () -> Unit,
        onReadyToNavigate: (warmedInBudget: Boolean) -> Unit
    ) {
        val requestId = supersede()
        pendingOpen = scope.launch {
            // Outside the budget: it decides where to go, so it may not be cut off.
            resolve()
            val warmedInBudget = withTimeoutOrNull(NOTE_OPEN_WARM_BUDGET_MS) { warm() } != null
            if (requestId == latestRequestId) {
                onReadyToNavigate(warmedInBudget)
            }
        }
    }
}

/** Warms a note that was just saved, so that its reader, too, opens on the new text at once. */
internal fun warmWithinBudget(
    warmNote: WarmNote,
    config: WorkspaceConfig,
    filesDir: File,
    noteId: NoteId
): suspend () -> Unit = {
    withTimeoutOrNull(NOTE_OPEN_WARM_BUDGET_MS) { warmNote(config, filesDir, noteId) }
}

/** Lets Home show a week that was just saved, so that its old text does not flash. */
internal fun reloadWithinBudget(todayHub: TodayHubViewModel): suspend () -> Unit = {
    withTimeoutOrNull(NOTE_OPEN_WARM_BUDGET_MS) { todayHub.reloadWeek() }
}
