package com.eskerra.go.app

import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Badge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import com.eskerra.go.core.model.SyncDot
import com.eskerra.go.core.model.dot
import com.eskerra.go.ui.theme.EskerraChromeTokens

/**
 * The tabs of the active workspace. Inbox carries its number of rows and More the sync dot:
 * none when all is pushed, yellow when that is not certain, red when the user has to act.
 */
@Composable
internal fun ShellTabBar(
    bottom: ShellBottom,
    signals: HomeSignals,
    syncIndicator: ShellSyncIndicatorState?,
    onSelect: (ShellTab) -> Unit,
    modifier: Modifier = Modifier
) {
    ShellBottomBar(modifier.selectableGroup()) {
        bottom.tabs.forEach { tab ->
            val selected = tab == bottom.selected
            ShellBarItem(
                icon = if (selected) tab.selectedIcon else tab.icon,
                label = tab.label,
                selected = selected,
                onClick = { onSelect(tab) },
                badge = {
                    when (tab) {
                        ShellTab.Inbox -> InboxBadge(signals)
                        ShellTab.More ->
                            SyncBadge(syncIndicator?.situation?.dot ?: SyncDot.None)
                        else -> Unit
                    }
                }
            )
        }
    }
}

/** Not red: that means the user has to act on the sync. */
@Composable
private fun InboxBadge(signals: HomeSignals) {
    val inbox = signals.inbox ?: return
    val state by inbox.uiState.collectAsState()
    val count = inboxCountOf(state)
    val text = inboxBadgeText(count) ?: return
    Badge(
        containerColor = MaterialTheme.colorScheme.onSurfaceVariant,
        contentColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.clearAndSetSemantics {
            contentDescription = if (count == 1) "1 item" else "$count items"
        }
    ) { Text(text) }
}

@Composable
private fun SyncBadge(dot: SyncDot) {
    val color = dot.color ?: return
    Badge(
        containerColor = color,
        modifier = Modifier.clearAndSetSemantics {
            contentDescription =
                if (dot == SyncDot.Red) "Sync needs attention" else "Not in sync"
        }
    )
}

/** Null when there is nothing to tell. */
internal val SyncDot.color: Color?
    get() = when (this) {
        SyncDot.None -> null
        SyncDot.Yellow -> EskerraChromeTokens.SyncUncertain
        SyncDot.Red -> EskerraChromeTokens.SyncActionRequired
    }
