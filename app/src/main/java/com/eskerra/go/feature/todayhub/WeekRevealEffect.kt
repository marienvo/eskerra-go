package com.eskerra.go.feature.todayhub

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.eskerra.go.core.todayhub.WeekLineLocator
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

private const val HIGHLIGHT_ALPHA = 0.28f
private const val HIGHLIGHT_HOLD_MS = 1_500L
private const val HIGHLIGHT_FADE_MS = 700

/** Room above a revealed block, so the text before it gives context. */
private val BLOCK_CONTEXT = 48.dp

/** The hub text block that is briefly lit up. */
@Stable
class HubHighlight {
    internal var key by mutableStateOf<String?>(null)
    internal val alpha = Animatable(0f)

    /** Counts the times a block was lit, so each starts its own fade. */
    internal var lit by mutableIntStateOf(0)

    internal suspend fun show(itemKey: String) {
        alpha.snapTo(HIGHLIGHT_ALPHA)
        key = itemKey
        lit++
    }
}

internal fun Modifier.hubHighlight(highlight: HubHighlight, itemKey: String): Modifier = composed {
    val color = MaterialTheme.colorScheme.primary
    drawBehind {
        if (highlight.key == itemKey) drawRect(color, alpha = highlight.alpha.value)
    }
}

/** Scrolls Home to the week that was opened, once its row is on screen. */
@Composable
fun WeekRevealEffect(
    reveal: WeekReveal?,
    state: TodayHubUiState,
    listState: LazyListState,
    highlight: HubHighlight,
    topInset: Dp,
    onRevealed: (Long) -> Unit
) {
    val content = (state as? TodayHubUiState.Content)?.takeIf {
        reveal != null &&
            it.activeHubId == reveal.target.hubId &&
            it.selectedWeekStem == reveal.target.weekStartStem &&
            it.row != null &&
            !it.rowLoading
    }
    val density = LocalDensity.current
    LaunchedEffect(reveal?.requestId, content != null, listState) {
        if (reveal == null || content == null) return@LaunchedEffect
        val location = reveal.anchor?.let { anchor ->
            val columns = content.columns.map { WeekLineLocator.Column(it.source, it.blocks) }
            WeekLineLocator.locate(columns, anchor)
        }
        val position = HubItemPositions.of(content, location)
        val inset = if (location == null) topInset else topInset + BLOCK_CONTEXT
        val offset = -with(density) { inset.roundToPx() }
        listState.scrollToHubItem(position, offset)
        if (location != null) highlight.show(position.key)
        onRevealed(reveal.requestId)
    }
    LaunchedEffect(highlight.lit) {
        if (highlight.key == null) return@LaunchedEffect
        delay(HIGHLIGHT_HOLD_MS)
        highlight.alpha.animateTo(0f, tween(HIGHLIGHT_FADE_MS))
        highlight.key = null
    }
}

/**
 * The hub is the end of Home's list, so its items are counted from the back. A second try covers
 * items above it that arrived during the first.
 */
private suspend fun LazyListState.scrollToHubItem(position: HubItemPositions, offset: Int) {
    for (attempt in 1..2) {
        withFrameNanos { }
        val total = snapshotFlow { layoutInfo.totalItemsCount }.first { it >= position.count }
        scrollToItem(total - position.count + position.index, offset)
        withFrameNanos { }
        if (layoutInfo.visibleItemsInfo.any { it.key == position.key }) return
    }
}
