package com.eskerra.go.app

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.eskerra.go.core.model.SyncDot
import com.eskerra.go.core.model.SyncSituation
import com.eskerra.go.core.model.dot
import com.eskerra.go.feature.menu.MoreScreen
import com.eskerra.go.feature.menu.MoreTile
import com.eskerra.go.feature.repositories.RepositoryStatus

/** The More tab: how the sync stands, and the way to every settings screen. */
@Composable
internal fun AppMoreRoute(syncIndicator: ShellSyncIndicatorState?, navigate: (String) -> Unit) {
    var notes by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(syncIndicator?.situation) {
        notes = syncIndicator?.countNotes?.invoke()
    }
    val tiles = moreTiles(
        situation = syncIndicator?.situation,
        notes = notes,
        othersWithProblem = syncIndicator?.repositories.orEmpty().othersWithProblem()
    )
    MoreScreen(tiles = tiles, onOpen = navigate)
}

/**
 * The first tile tells how the sync stands, and leads to where that can be solved. It keeps its
 * place while that is not known yet. It is about the active repository; the second one speaks for
 * the others.
 */
internal fun moreTiles(
    situation: SyncSituation?,
    notes: Int?,
    othersWithProblem: List<RepositoryStatus> = emptyList(),
    formatTime: (Long) -> String = ::formatSyncTime
): List<MoreTile> = listOf(
    situation?.let {
        val confirmed = it.dot == SyncDot.None && it != SyncSituation.NotSetUp
        MoreTile(
            route = syncLineRoute(it),
            title = syncLineText(it, notes, formatTime),
            icon = if (confirmed) Icons.Outlined.CloudDone else Icons.Outlined.CloudOff,
            tint = it.dot.color
        )
    } ?: MoreTile(AppRoute.SYNC, "Sync status", Icons.Outlined.Cloud),
    MoreTile(
        route = AppRoute.REPOSITORIES,
        title = when (othersWithProblem.size) {
            0 -> "Repositories"
            else -> "Repositories. ${othersWithProblem.size} not synced"
        },
        icon = Icons.Outlined.Folder,
        tint = othersWithProblem.maxOfOrNull { it.situation.dot }?.color
    ),
    MoreTile(AppRoute.SYNC_SETTINGS, "Sync settings", Icons.Outlined.Settings),
    MoreTile(AppRoute.REMINDER_SETTINGS, "Reminder settings", Icons.Outlined.Notifications)
)
