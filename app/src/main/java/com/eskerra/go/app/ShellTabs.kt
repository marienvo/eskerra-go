package com.eskerra.go.app

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavHostController
import com.eskerra.go.feature.workspace.ActiveWorkspace

internal enum class ShellTab(
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector
) {
    Home("Home", Icons.Outlined.Home, Icons.Filled.Home),
    Inbox("Inbox", Icons.Outlined.Inbox, Icons.Filled.Inbox),
    Recent("Recent", Icons.Outlined.History, Icons.Filled.History),
    More("More", Icons.Filled.MoreHoriz, Icons.Filled.MoreHoriz)
}

/** What stands above the tabs. */
internal enum class ShellPillKind {
    None,

    /** The text field: a new note, or on the search page the search term. */
    Field,

    /** Looks like that field and leads to the search page. */
    SearchEntry
}

/** What a screen has at the bottom. */
internal data class ShellBottom(
    val hasBar: Boolean,
    val tabs: List<ShellTab>,
    val selected: ShellTab?,
    val pill: ShellPillKind
)

/** [isInStack] tells whether a route is the current one or somewhere below it. */
internal fun shellBottomOf(
    route: String?,
    active: ActiveWorkspace,
    isInStack: (String) -> Boolean
): ShellBottom = ShellBottom(
    // The editor is left by saving or discarding, and needs the room.
    hasBar = route != AppRoute.EDITOR_PATTERN,
    tabs = shellTabsOf(active),
    selected = activeTabOf(route, active, isInStack),
    pill = when {
        active == ActiveWorkspace.Restoring -> ShellPillKind.None
        route == AppRoute.MORE -> ShellPillKind.SearchEntry
        AppRoute.isSearchRoute(route) -> ShellPillKind.Field
        shouldShowNewNoteInput(route) -> ShellPillKind.Field
        else -> ShellPillKind.None
    }
)

private fun shellTabsOf(active: ActiveWorkspace): List<ShellTab> = when (active) {
    ActiveWorkspace.Restoring -> emptyList()
    ActiveWorkspace.Noteflow -> listOf(ShellTab.Home, ShellTab.Inbox, ShellTab.More)
    // Home and More keep their places when the workspace changes.
    is ActiveWorkspace.Board -> listOf(ShellTab.Home, ShellTab.Recent, ShellTab.More)
}

/** A note belongs to the tab it was opened from; search and the settings are part of More. */
private fun activeTabOf(
    route: String?,
    active: ActiveWorkspace,
    isInStack: (String) -> Boolean
): ShellTab? = when {
    active == ActiveWorkspace.Restoring || route == null -> null
    route == AppRoute.HOME -> ShellTab.Home
    AppRoute.isBelowMore(route) ||
        isInStack(AppRoute.MORE) ||
        isInStack(AppRoute.SEARCH) -> ShellTab.More
    active == ActiveWorkspace.Noteflow && isInStack(AppRoute.INBOX) -> ShellTab.Inbox
    active is ActiveWorkspace.Board && isInStack(AppRoute.RECENT) -> ShellTab.Recent
    else -> ShellTab.Home
}

private const val MAX_BADGE_COUNT = 99

/** The number on the Inbox tab; null when there is nothing to tell. */
internal fun inboxBadgeText(count: Int?): String? = when {
    count == null || count <= 0 -> null
    count > MAX_BADGE_COUNT -> "$MAX_BADGE_COUNT+"
    else -> count.toString()
}

internal fun NavHostController.isInStack(route: String): Boolean =
    runCatching { getBackStackEntry(route) }.isSuccess

/**
 * Where a tab leads. Tabs never pile up: below each of them there is only Home. More is the
 * exception: it lies over what was being read, so that Home can first lead back there.
 */
internal class ShellTabActions(
    private val navController: NavHostController,
    private val signals: HomeSignals,
    private val isBoard: Boolean,
    private val resetToCurrentWeek: () -> Boolean
) {
    fun select(tab: ShellTab) {
        val route = navController.currentDestination?.route
        when (tab) {
            ShellTab.Home -> selectHome(route)
            ShellTab.Inbox -> when {
                route == AppRoute.INBOX -> signals.inboxToTop++
                else -> open(AppRoute.INBOX)
            }
            ShellTab.Recent -> when {
                route == AppRoute.RECENT -> signals.recentToTop++
                else -> open(AppRoute.RECENT)
            }
            ShellTab.More -> if (route != AppRoute.MORE) open(AppRoute.MORE)
        }
    }

    private fun selectHome(route: String?) {
        if (route == AppRoute.HOME) {
            if (isBoard) signals.boardToTop++ else signals.noteflowReselect++
            return
        }
        if (leaveMorePages()) {
            if (navController.currentDestination?.route == AppRoute.HOME) showCurrentWeek()
            return
        }
        showCurrentWeek()
        returnTo(AppRoute.HOME)
    }

    /** Another week starts at its top; the current one is found as it was left. */
    private fun showCurrentWeek() {
        if (!isBoard && resetToCurrentWeek()) signals.homeListEpoch++
    }

    /** Leaves More, search and the settings for the screen they were opened over. */
    private fun leaveMorePages(): Boolean {
        var left = false
        while (isMorePage(navController.currentDestination?.route)) {
            if (!navController.popBackStack()) break
            left = true
        }
        return left
    }

    private fun isMorePage(route: String?): Boolean = route == AppRoute.MORE ||
        AppRoute.isSearchRoute(route) ||
        AppRoute.isBelowMore(route)

    private fun open(route: String) {
        if (returnTo(route)) return
        navController.navigate(route) {
            if (route != AppRoute.MORE) popUpTo(AppRoute.HOME)
            launchSingleTop = true
        }
    }

    private fun returnTo(route: String): Boolean =
        navController.popBackStack(route, inclusive = false)
}
