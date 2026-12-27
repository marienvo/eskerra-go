package com.eskerra.go.feature.todayhub

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.todayhub.TodayHubWeeks
import com.eskerra.go.ui.DateNavigationBar
import com.eskerra.go.ui.DelayedProgressIndicator
import com.eskerra.go.ui.markdown.VaultLinkActions
import com.eskerra.go.ui.markdown.VaultMarkdownRenderer
import com.eskerra.go.ui.markdown.rememberVaultMarkdownRenderer
import com.eskerra.go.ui.theme.EskerraHeadingH1
import java.io.File

/**
 * Scrollable hub folder title. Tapping it returns to the active hub's home.
 */
@Composable
fun TodayHubHeader(
    header: WorkspaceHeader?,
    onSelectHub: ((NoteId) -> Unit)?,
    modifier: Modifier = Modifier
) {
    val hubId = header?.hubId
    HubHeader(
        folderLabel = header?.label.orEmpty(),
        onClick = if (hubId != null && onSelectHub != null) {
            { onSelectHub(hubId) }
        } else {
            null
        },
        modifier = modifier
    )
}

/** What the hub part of Home can ask for. */
@Immutable
data class TodayHubActions(
    val onPreviousWeek: () -> Unit,
    val onNextWeek: () -> Unit,
    val onRetry: () -> Unit
)

/** Draws the hub's texts: the intro belongs to the hub's marker, the columns to the week note. */
@Immutable
class TodayHubRenderers internal constructor(
    internal val intro: VaultMarkdownRenderer,
    internal val columns: VaultMarkdownRenderer
)

/** The renderers for [state], or null while there is no hub to draw. */
@Composable
fun rememberTodayHubRenderers(
    state: TodayHubUiState,
    workspaceRoot: File?,
    links: VaultLinkActions
): TodayHubRenderers? {
    val content = state as? TodayHubUiState.Content ?: return null
    val intro = rememberVaultMarkdownRenderer(
        registry = content.registry,
        sourceNoteId = content.activeHubId,
        workspaceRoot = workspaceRoot,
        actions = links
    )
    val columns = rememberVaultMarkdownRenderer(
        registry = content.registry,
        sourceNoteId = content.row?.rowNoteId,
        workspaceRoot = workspaceRoot,
        actions = links,
        preserveLineBreaks = true
    )
    return remember(intro, columns) { TodayHubRenderers(intro, columns) }
}

/** Home's scroll position. It belongs to one hub: another hub starts at the top, in one frame. */
@Composable
fun rememberHomeListState(state: TodayHubUiState): LazyListState {
    val hubId = (state as? TodayHubUiState.Content)?.activeHubId?.value
    return rememberSaveable(hubId, saver = LazyListState.Saver) { LazyListState() }
}

/**
 * Home below the inbox list (spec §11): hub intro, week selector, and week columns, or an inline
 * loading/empty/error state when the hub isn't ready. Top chrome lives in [TodayHubHeader].
 *
 * Every block of text is an item of its own, so opening Home costs what is on screen and not what
 * the noteflow holds. All of it is parsed already ([HubMarkdown]), so nothing pops in.
 */
fun LazyListScope.todayHubItems(
    state: TodayHubUiState,
    renderers: TodayHubRenderers?,
    actions: TodayHubActions,
    highlight: HubHighlight? = null
) {
    when (state) {
        TodayHubUiState.Loading -> item(key = "hub-status") {
            InlineStatusMessage(spinner = true, body = "Loading vault…")
        }
        TodayHubUiState.Empty -> item(key = "hub-status") {
            InlineStatusMessage(
                spinner = false,
                body = "Open search to browse notes in this vault."
            )
        }
        is TodayHubUiState.Error -> item(key = "hub-status") {
            InlineStatusMessage(
                spinner = false,
                body = state.message,
                onRetry = actions.onRetry
            )
        }
        is TodayHubUiState.Content -> if (renderers != null) {
            hubContentItems(state, renderers, actions, highlight)
        }
    }
}

private fun LazyListScope.hubContentItems(
    state: TodayHubUiState.Content,
    renderers: TodayHubRenderers,
    actions: TodayHubActions,
    highlight: HubHighlight?
) {
    item(key = "hub-top") { Spacer(Modifier.height(8.dp)) }
    markdownItems("intro", state.intro, renderers.intro)
    item(key = HUB_WEEK_KEY) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            DisableSelection {
                DateNavigationBar(
                    previousDescription = "Previous week",
                    nextDescription = "Next week",
                    label = state.weekRangeLabel,
                    canGoPrev = state.canGoPrev,
                    canGoNext = state.canGoNext,
                    onPrevious = actions.onPreviousWeek,
                    onNext = actions.onNextWeek
                )
            }
            if (state.rowLoading) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator()
                }
            }
        }
    }
    state.columnHeaders.forEachIndexed { index, header ->
        val body = state.columns.getOrNull(index) ?: HubMarkdown.EMPTY
        item(key = "hub-column-$index", contentType = "hub-column") {
            DisableSelection {
                HubColumnHeader(
                    header = header,
                    progressSegments = if (index == 0) state.progressSegments else emptyList(),
                    empty = body.source.isBlank()
                )
            }
        }
        val name = columnTextName(state.selectedWeekStem, index)
        markdownItems(name, body, renderers.columns, highlight)
    }
    item(key = "hub-bottom") { Spacer(Modifier.height(8.dp)) }
}

private fun LazyListScope.markdownItems(
    name: String,
    markdown: HubMarkdown,
    renderer: VaultMarkdownRenderer,
    highlight: HubHighlight? = null
) = itemsIndexed(
    items = markdown.blocks,
    key = { index, _ -> hubTextKey(name, index) },
    contentType = { _, _ -> "hub-text" }
) { index, block ->
    val marked = highlight?.let { Modifier.hubHighlight(it, hubTextKey(name, index)) }
    Box(
        Modifier
            .padding(horizontal = 16.dp)
            .padding(top = if (index == 0) 8.dp else 0.dp)
            .then(marked ?: Modifier)
    ) {
        renderer.Block(block)
    }
}

@Composable
private fun InlineStatusMessage(spinner: Boolean, body: String, onRetry: (() -> Unit)? = null) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (spinner) {
            DelayedProgressIndicator(Modifier.padding(bottom = 12.dp))
        }
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (onRetry != null) {
            Button(onClick = onRetry, modifier = Modifier.padding(top = 12.dp)) {
                Text("Retry")
            }
        }
    }
}

@Composable
private fun HubHeader(folderLabel: String, onClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clickable(enabled = onClick != null) { onClick?.invoke() },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = folderLabel,
                style = EskerraHeadingH1,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(top = 2.dp)
            )
        }
    }
}

@Composable
private fun HubColumnHeader(
    header: String,
    progressSegments: List<TodayHubWeeks.ProgressSegment>,
    empty: Boolean
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 20.dp)) {
        Text(
            text = header,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (progressSegments.isNotEmpty()) {
            TodayHubWeekProgressStrip(
                segments = progressSegments,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
        if (empty) {
            Text(
                text = "—",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}
