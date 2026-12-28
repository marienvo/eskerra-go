package com.eskerra.go.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.eskerra.go.core.model.SyncError
import com.eskerra.go.core.model.SyncSituation
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.model.nextSituationChangeAt
import com.eskerra.go.core.model.syncSituation
import com.eskerra.go.feature.sync.AppSyncViewModel
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay

/** Maps the durable sync record and the network state to the shell's indicator. */
@Composable
internal fun rememberShellSyncIndicator(
    appSyncViewModel: AppSyncViewModel,
    config: WorkspaceConfig,
    filesDir: File
): ShellSyncIndicatorState? {
    val observers = LocalSyncObservers.current
    val record = appSyncViewModel.durableSyncRecord.collectAsState(initial = null).value
    val onlineFlow = remember(observers) { observers.network.online() }
    val online by onlineFlow.collectAsState(initial = true)

    LaunchedEffect(online) {
        if (online) appSyncViewModel.onNetworkAvailable()
    }

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(record) {
        now = System.currentTimeMillis()
        while (record != null) {
            val next = nextSituationChangeAt(record, now) ?: break
            delay(next - System.currentTimeMillis())
            now = maxOf(next, System.currentTimeMillis())
        }
    }

    if (record == null) return null
    val situation = syncSituation(
        record = record,
        online = online,
        remoteConfigured = !config.remoteUri.isNullOrBlank(),
        // The record can be newer than the last tick.
        nowEpochMs = maxOf(now, System.currentTimeMillis())
    )
    return ShellSyncIndicatorState(situation) { observers.unpushed.count(config, filesDir) }
}

/** The sync in one line. [notes] is the number of notes not on the remote, when known. */
internal fun syncLineText(
    situation: SyncSituation,
    notes: Int?,
    formatTime: (Long) -> String = ::formatSyncTime
): String {
    val pending = notes?.takeIf { it > 0 }
    val noun = if (pending == 1) "note" else "notes"
    fun lastSynced(at: Long) = if (at > 0L) " Last synced ${formatTime(at)}" else ""
    return when (situation) {
        SyncSituation.NotSetUp -> "Sync not set up"
        is SyncSituation.ActionRequired -> actionText(situation.reason)
        is SyncSituation.Offline -> if (pending != null) {
            "Offline. $pending $noun not pushed"
        } else {
            "Offline. Could not check GitHub." + lastSynced(situation.lastSyncedAtEpochMs)
        }
        is SyncSituation.Failed -> if (pending != null) {
            "$pending $noun not pushed yet"
        } else {
            "Could not check GitHub." + lastSynced(situation.lastSyncedAtEpochMs)
        }
        is SyncSituation.Overdue -> if (pending != null) {
            "$pending $noun not pushed yet"
        } else {
            "Not checked with GitHub yet." + lastSynced(situation.lastSyncedAtEpochMs)
        }
        SyncSituation.Syncing -> "Syncing…"
        SyncSituation.Waiting -> pending?.let { "$it $noun waiting to push" } ?: "Waiting to push"
        is SyncSituation.Synced -> if (situation.atEpochMs > 0L) {
            "Synced at ${formatTime(situation.atEpochMs)}"
        } else {
            "Not synced yet"
        }
    }
}

private fun actionText(reason: String): String = when (reason) {
    SyncError.AuthenticationFailed.message() -> "Access token rejected. Tap to fix"
    SyncError.MissingCredential.message() -> "No access token. Tap to fix"
    else -> "$reason Tap for details"
}

/** Token problems are fixed in the settings; everything else is explained on the status screen. */
internal fun syncLineRoute(situation: SyncSituation): String {
    val reason = (situation as? SyncSituation.ActionRequired)?.reason
    val needsSettings = situation == SyncSituation.NotSetUp ||
        reason == SyncError.AuthenticationFailed.message() ||
        reason == SyncError.MissingCredential.message()
    return if (needsSettings) AppRoute.SYNC_SETTINGS else AppRoute.SYNC
}

/** Time alone for today, with the date otherwise. */
internal fun formatSyncTime(epochMs: Long): String {
    val day = DateFormat.getDateInstance(DateFormat.SHORT)
    val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(epochMs))
    val then = day.format(Date(epochMs))
    return if (then == day.format(Date())) time else "$then $time"
}
