package com.eskerra.go.feature.inbox

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.eskerra.go.app.LocalShellChromeInsets
import com.eskerra.go.app.ShellChromeButtonSize
import com.eskerra.go.app.ShellChromeCenterFromStatusBar
import com.eskerra.go.app.ShellTopScrimReveal
import com.eskerra.go.app.scrolledFromTopPx
import com.eskerra.go.core.inbox.InboxEntry
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.feature.todayhub.TodayHubUiState
import com.eskerra.go.feature.todayhub.WorkspaceHeaderBar
import com.eskerra.go.feature.todayhub.rememberHomeListState
import com.eskerra.go.ui.DatedFolderLinks
import com.eskerra.go.ui.theme.EskerraHeadingH1
import java.time.LocalDate
import kotlinx.coroutines.delay

private const val MAX_BLANK_HOME_MS = 400L

/** Fixed height for the shared top row so switching in/out of selection never shifts the list. */
private val InboxTopBarHeight = 56.dp

/**
 * Keeps the selection row's trailing content clear of the floating hamburger, which shares its
 * vertical center line.
 */
private val InboxTopRowEndPadding = 16.dp + ShellChromeButtonSize

/**
 * Stateless home screen: inbox list (or empty/error) with Today Hub below.
 * Receives UI state and callbacks only; it knows nothing about where data comes from.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxScreen(
    state: InboxUiState,
    todayHubState: TodayHubUiState,
    selectedNoteIds: Set<NoteId>,
    isDeleting: Boolean,
    deleteError: String?,
    isSyncing: Boolean = false,
    onPullToRefreshSync: () -> Unit = {},
    onRetry: () -> Unit,
    onNoteClick: (NoteId) -> Unit,
    onAvatarClick: (NoteId) -> Unit,
    onClearSelection: () -> Unit,
    onDeleteSelected: () -> Unit,
    onSnoozeSelected: (LocalDate) -> Unit = {},
    scrollToTopSignal: Int = 0,
    modifier: Modifier = Modifier,
    todayHubItems: LazyListScope.() -> Unit = {}
) {
    val hasSelection = selectedNoteIds.isNotEmpty()
    val listState = rememberHomeListState(todayHubState)
    val pullRefreshState = rememberPullToRefreshState()
    val chrome = LocalShellChromeInsets.current
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // Aligns the hub header's vertical center with the floating hamburger's center line.
    val headerTopPadding = statusBarTop + ShellChromeCenterFromStatusBar - InboxTopBarHeight / 2

    val revealed = homeRevealed(
        ready = state !is InboxUiState.Loading && todayHubState !is TodayHubUiState.Loading
    )

    // Home re-selection from a drill-down bumps the signal; jump the list back to the top.
    LaunchedEffect(scrollToTopSignal) {
        if (scrollToTopSignal > 0) {
            listState.animateScrollToItem(0)
        }
    }

    ShellTopScrimReveal { listState.scrolledFromTopPx() }

    PullToRefreshBox(
        isRefreshing = isSyncing,
        onRefresh = onPullToRefreshSync,
        state = pullRefreshState,
        modifier = modifier.fillMaxSize(),
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = pullRefreshState,
                isRefreshing = isSyncing,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = chrome.top)
            )
        }
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = headerTopPadding,
                end = 16.dp,
                bottom = chrome.bottom
            )
        ) {
            if (!revealed) return@LazyColumn
            item {
                if (hasSelection) {
                    InboxSelectionBar(
                        selectedCount = selectedNoteIds.size,
                        isDeleting = isDeleting,
                        onClearSelection = onClearSelection,
                        onDeleteSelected = onDeleteSelected,
                        onSnoozeSelected = onSnoozeSelected
                    )
                } else {
                    WorkspaceHeaderBar()
                }
            }

            val datedLinks = (todayHubState as? TodayHubUiState.Content)?.datedLinks.orEmpty()
            if (!hasSelection && datedLinks.isNotEmpty()) {
                item {
                    Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        DatedFolderLinks(datedLinks, current = null, onOpen = onNoteClick)
                    }
                }
            }

            deleteError?.let { message ->
                item {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }

            when (state) {
                InboxUiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }
                is InboxUiState.Error -> {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 16.dp, horizontal = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Button(
                                onClick = onRetry,
                                modifier = Modifier.padding(top = 12.dp)
                            ) {
                                Text("Retry")
                            }
                        }
                    }
                }
                InboxUiState.Empty -> {
                    item {
                        Text(
                            text = "No inbox notes yet. Tap + to add one.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp, bottom = 12.dp, start = 16.dp, end = 16.dp)
                        )
                    }
                }
                is InboxUiState.Content -> {
                    items(state.entries) { entry ->
                        val id = entry.noteId
                        InboxRow(
                            entry = entry,
                            isSelected = entry is InboxEntry.Note && id in selectedNoteIds,
                            enabled = !isDeleting,
                            onTileClick = { onAvatarClick(id) }
                                .takeIf { entry is InboxEntry.Note },
                            onClick = { onNoteClick(id) }
                        )
                    }
                }
            }

            if (state !is InboxUiState.Loading || todayHubState is TodayHubUiState.Content) {
                todayHubItems()
            }
        }
    }
}

/**
 * On launch the inbox and the hub are read separately. Showing each as it arrives makes Home jump
 * around, so it stays blank until both are [ready], but never longer than [MAX_BLANK_HOME_MS].
 */
@Composable
private fun homeRevealed(ready: Boolean): Boolean {
    var revealed by remember { mutableStateOf(ready) }
    LaunchedEffect(ready) {
        if (!ready) delay(MAX_BLANK_HOME_MS)
        revealed = true
    }
    return revealed || ready
}

@Composable
private fun InboxSelectionBar(
    selectedCount: Int,
    isDeleting: Boolean,
    onClearSelection: () -> Unit,
    onDeleteSelected: () -> Unit,
    onSnoozeSelected: (LocalDate) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(InboxTopBarHeight)
            .padding(start = 8.dp, end = InboxTopRowEndPadding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onClearSelection, enabled = !isDeleting) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Clear selection",
                tint = Color.White
            )
        }
        Text(
            text = "$selectedCount selected",
            style = EskerraHeadingH1,
            color = Color.White,
            modifier = Modifier.weight(1f)
        )
        InboxSnoozeButton(enabled = !isDeleting, onDateSelected = onSnoozeSelected)
        IconButton(onClick = onDeleteSelected, enabled = !isDeleting) {
            if (isDeleting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    strokeWidth = 2.dp
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.DeleteOutline,
                    contentDescription = "Delete selected",
                    tint = Color.White
                )
            }
        }
    }
}
