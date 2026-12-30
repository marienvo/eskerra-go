package com.eskerra.go.app

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalFocusManager
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.todayhub.WeekLineAnchor
import com.eskerra.go.core.todayhub.WeekRowTarget
import com.eskerra.go.core.usecase.WarmNote
import com.eskerra.go.data.perf.NoteNavTrace
import com.eskerra.go.feature.todayhub.TodayHubViewModel
import com.eskerra.go.feature.workspace.ActiveWorkspaceViewModel
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The one way the app opens a note. A week row file is never a note: it opens as that week on
 * Home, and Back then returns to where the user came from.
 */
internal class NoteOpener(
    private val gate: NoteOpenGate,
    private val weekTargetOf: suspend (NoteId) -> WeekRowTarget?,
    private val openWeek: (WeekRowTarget, WeekLineAnchor?) -> Unit,
    private val warm: suspend (NoteId) -> Unit,
    private val owningHubOf: suspend (NoteId) -> NoteId?,
    private val selectHub: (NoteId) -> Unit,
    private val navigate: (String) -> Unit,
    private val showHome: () -> Unit,
    private val activateNoteflow: () -> Unit = {},
    private val returnRoute: MutableState<String?> = mutableStateOf(null)
) {
    fun open(scope: CoroutineScope, noteId: NoteId, anchor: WeekLineAnchor? = null) {
        NoteNavTrace.log("tap.start", "noteId=${noteId.value}")
        var week: WeekRowTarget? = null
        gate.open(
            scope = scope,
            resolve = { week = weekTargetOf(noteId) },
            warm = { if (week == null) warm(noteId) }
        ) { warmedInBudget ->
            NoteNavTrace.log(
                "tap.warmed",
                "noteId=${noteId.value} withinBudget=$warmedInBudget"
            )
            val target = week
            if (target == null) {
                navigate(AppRoute.note(noteId))
            } else {
                showWeek(target, anchor)
            }
            NoteNavTrace.log("tap.navigate", "noteId=${noteId.value}")
        }
    }

    /** A notification tap; [destination] is where it leads unless it is about a week. */
    suspend fun openNotification(request: NotificationOpenRequest, destination: String) {
        val noteId = request.noteIds.singleOrNull()
        openNotified(noteId, noteId?.let(request::anchorFor), destination)
    }

    /** One note picked from a grouped notification. */
    fun openListed(scope: CoroutineScope, noteId: String, anchorHash: String?) {
        scope.launch {
            openNotified(noteId, anchorHash, AppRoute.notificationNote(NoteId(noteId)))
        }
    }

    private suspend fun openNotified(noteId: String?, anchorHash: String?, destination: String) {
        val requestId = gate.supersede()
        val id = noteId?.let(::NoteId)
        val week = id?.let { weekTargetOf(it) }
        val hub = if (week == null) id?.let { owningHubOf(it) } else null
        if (!gate.isLatest(requestId)) return
        if (week != null) {
            showWeek(week, anchorHash?.let { WeekLineAnchor.Token(it) })
        } else {
            // Together with the note, so the header never names another workspace.
            hub?.let {
                activateNoteflow()
                selectHub(it)
            }
            navigate(destination)
        }
    }

    private fun showWeek(target: WeekRowTarget, anchor: WeekLineAnchor?) {
        activateNoteflow()
        openWeek(target, anchor)
        showHome()
    }

    /** Placed on Home, so it outranks the NavHost while Home is showing. */
    @Composable
    fun ReturnBackHandler() {
        var route by returnRoute
        BackHandler(enabled = route != null) {
            val origin = route
            route = null
            origin?.let(navigate)
        }
    }
}

/** Where Back should lead after leaving [route] for a week on Home. */
internal fun returnRouteFor(route: String?, noteArg: String?): String? = when {
    route == AppRoute.NOTE_PATTERN ->
        noteArg?.let { AppRoute.note(AppRoute.noteIdOf(it)) }
    AppRoute.isSearchRoute(route) -> AppRoute.SEARCH
    route == AppRoute.INBOX -> route
    route == AppRoute.NOTIFICATION_LIST -> route
    else -> null
}

@Composable
internal fun rememberNoteOpener(
    config: WorkspaceConfig,
    filesDir: File,
    warmNote: WarmNote,
    navController: NavHostController,
    todayHubViewModel: TodayHubViewModel,
    workspace: ActiveWorkspaceViewModel
): NoteOpener {
    val gate = remember { NoteOpenGate() }
    val focusManager = LocalFocusManager.current
    val returnRoute = rememberSaveable { mutableStateOf<String?>(null) }
    DisposableEffect(navController) {
        // Leaving Home any other way than to edit its week ends the way back.
        val listener = NavController.OnDestinationChangedListener { _, destination, _ ->
            val staysAtWeek = destination.route == AppRoute.HOME ||
                destination.route == AppRoute.EDITOR_PATTERN
            if (!staysAtWeek) returnRoute.value = null
        }
        navController.addOnDestinationChangedListener(listener)
        onDispose { navController.removeOnDestinationChangedListener(listener) }
    }
    return remember(config, filesDir, warmNote, navController, todayHubViewModel, workspace) {
        NoteOpener(
            gate = gate,
            weekTargetOf = todayHubViewModel::weekTargetOf,
            openWeek = todayHubViewModel::openWeek,
            warm = { warmNote(config, filesDir, it) },
            owningHubOf = todayHubViewModel::owningHubOf,
            selectHub = todayHubViewModel::selectHubFromNotification,
            navigate = { navController.navigate(it) },
            showHome = {
                // The search field becomes Home's composer: do not take its keyboard along.
                focusManager.clearFocus(force = true)
                val entry = navController.currentBackStackEntry
                val route = entry?.destination?.route
                if (route != AppRoute.HOME) {
                    val origin =
                        returnRouteFor(route, entry?.arguments?.getString(AppRoute.NOTE_ARG))
                    navController.popBackStack(AppRoute.HOME, inclusive = false)
                    returnRoute.value = origin
                }
            },
            activateNoteflow = workspace::showNoteflow,
            returnRoute = returnRoute
        )
    }
}
