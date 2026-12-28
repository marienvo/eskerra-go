package com.eskerra.go.app

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** How far the top scrim reaches below the status bar at rest: to where the content starts. */
internal val ShellTopScrimExtra = ShellTopChromeHeight

/** How much further it reaches once content is under it. Long, so that no edge shows. */
internal val ShellTopScrimFeather = 64.dp

/**
 * How many px the scrim grows per scrolled px. Faster than the content moves, so the fade is
 * already long when the first line reaches the title.
 *
 * [scrolledFromTopPx] can only measure while the workspace header is still laid out, which is until
 * it has scrolled past its own height plus the list's top padding. The scrim must be fully grown,
 * and [ShellTopChromeHeight] scrolled, within that distance, or it jumps over its last part.
 */
internal const val TOP_SCRIM_GROWTH = 2f

/** How far the bottom scrim reaches above the navigation bar, or above the tab bar. */
internal val ShellBottomScrimExtra = 48.dp

private const val SCRIM_MID_ALPHA = 0.6f

/**
 * Where, below the status bar, the fade begins. That is above the title's center: a solid block
 * down to the title's end would show as a bar as soon as content passes under it.
 */
internal val ShellTopScrimSolid = 16.dp

private const val FADE_STEPS = 16

/** Solid down to [solidStop], then one long fade that starts and ends without an edge. */
internal fun topEdgeScrimStops(background: Color, solidStop: Float): Array<Pair<Float, Color>> =
    Array(FADE_STEPS + 2) { index ->
        if (index == 0) {
            0f to background
        } else {
            val t = (index - 1) / FADE_STEPS.toFloat()
            val alpha = 1f - t * t * (3f - 2f * t)
            solidStop + (1f - solidStop) * t to background.copy(alpha = alpha)
        }
    }

internal fun bottomEdgeScrimColors(background: Color): List<Color> = listOf(
    Color.Transparent,
    background.copy(alpha = SCRIM_MID_ALPHA),
    background
)

/**
 * Where the top scrim ends. At rest that is above the content, so nothing on the page is dimmed.
 * Scrolling stretches the fade downwards.
 */
internal fun topScrimBottomPx(scrolledPx: Float, restPx: Float, featherPx: Float): Float =
    restPx + scrolledPx.coerceIn(0f, featherPx / TOP_SCRIM_GROWTH) * TOP_SCRIM_GROWTH

/**
 * How far (px) this list is scrolled from its top, for [ShellEdgeScrimReveal]. Exact until the first
 * item has left the screen, top content padding included; [Float.MAX_VALUE] after that.
 *
 * `firstVisibleItemScrollOffset` cannot do this: it restarts at 0 once the first item is past the
 * content padding, while that item is still on screen.
 */
internal fun LazyListState.scrolledFromTopPx(): Float {
    val info = layoutInfo
    return scrolledFromTopPx(
        firstItemOffsetPx = info.visibleItemsInfo.firstOrNull { it.index == 0 }?.offset,
        isEmpty = info.totalItemsCount == 0
    )
}

/** The same for a staggered grid whose first item is a full-width header. */
internal fun LazyStaggeredGridState.scrolledFromTopPx(): Float {
    val info = layoutInfo
    return scrolledFromTopPx(
        firstItemOffsetPx = info.visibleItemsInfo.firstOrNull { it.index == 0 }?.offset?.y,
        isEmpty = info.totalItemsCount == 0
    )
}

internal fun scrolledFromTopPx(firstItemOffsetPx: Int?, isEmpty: Boolean): Float = when {
    firstItemOffsetPx != null -> (-firstItemOffsetPx).coerceAtLeast(0).toFloat()
    isEmpty -> 0f
    else -> Float.MAX_VALUE
}

/** How far (px) this list can still scroll, for the bottom scrim; unbounded until its last item. */
internal fun LazyListState.leftToScrollPx(): Float {
    val info = layoutInfo
    val last = info.visibleItemsInfo.lastOrNull()
    return leftToScrollPx(
        lastItemEndPx = last?.takeIf { it.index == info.totalItemsCount - 1 }
            ?.let { it.offset + it.size },
        isEmpty = info.totalItemsCount == 0,
        paddingPx = info.afterContentPadding,
        viewportEndPx = info.viewportEndOffset
    )
}

/** The same for a staggered grid, whose longest column decides. */
internal fun LazyStaggeredGridState.leftToScrollPx(): Float {
    val info = layoutInfo
    val items = info.visibleItemsInfo
    return leftToScrollPx(
        lastItemEndPx = items.takeIf { all -> all.any { it.index == info.totalItemsCount - 1 } }
            ?.maxOf { it.offset.y + it.size.height },
        isEmpty = info.totalItemsCount == 0,
        paddingPx = info.afterContentPadding,
        viewportEndPx = info.viewportEndOffset
    )
}

internal fun leftToScrollPx(
    lastItemEndPx: Int?,
    isEmpty: Boolean,
    paddingPx: Int,
    viewportEndPx: Int
): Float = when {
    lastItemEndPx != null ->
        (lastItemEndPx + paddingPx - viewportEndPx).coerceAtLeast(0).toFloat()
    isEmpty -> 0f
    else -> Float.MAX_VALUE
}

/**
 * Knows how far the current screen has scrolled. A screen whose content scrolls under the floating
 * buttons registers a provider via [ShellEdgeScrimReveal]. Without one nothing can be under the
 * buttons or the bar, so there is no scrim. While a screen change keeps two screens composed, the
 * one that arrived last decides.
 */
internal class ShellEdgeScrimController {
    private class Provider(
        val key: Any,
        val leftToScrollPx: () -> Float,
        val scrolledPx: () -> Float
    )

    private var providers by mutableStateOf(emptyList<Provider>())

    /** The scrolled distance (px), possibly unbounded; null when no screen is registered. */
    fun scrolledPx(): Float? = providers.lastOrNull()?.scrolledPx?.invoke()

    /** The distance (px) to the end of the page, possibly unbounded. */
    fun leftToScrollPx(): Float = providers.lastOrNull()?.leftToScrollPx?.invoke() ?: 0f

    fun register(key: Any, leftToScrollPx: () -> Float = { 0f }, scrolledPx: () -> Float) {
        providers = providers.filter { it.key != key } + Provider(key, leftToScrollPx, scrolledPx)
    }

    fun clear(key: Any) {
        providers = providers.filter { it.key != key }
    }
}

internal val LocalShellEdgeScrim = compositionLocalOf { ShellEdgeScrimController() }

@Composable
fun ShellEdgeScrimReveal(state: LazyListState) =
    ShellEdgeScrimReveal(state::scrolledFromTopPx, state::leftToScrollPx)

@Composable
fun ShellEdgeScrimReveal(state: LazyStaggeredGridState) =
    ShellEdgeScrimReveal(state::scrolledFromTopPx, state::leftToScrollPx)

@Composable
fun ShellEdgeScrimReveal(state: ScrollState) = ShellEdgeScrimReveal(
    scrolledPx = { state.value.toFloat() },
    leftToScrollPx = { (state.maxValue - state.value).toFloat() }
)

/**
 * Puts the scrims over this screen and lets them follow the distance, in px, that it has scrolled
 * and can still scroll. Both are read during drawing, not composition, so scrolling doesn't
 * trigger recomposition. Unregisters when this composable leaves composition.
 */
@Composable
private fun ShellEdgeScrimReveal(scrolledPx: () -> Float, leftToScrollPx: () -> Float) {
    val controller = LocalShellEdgeScrim.current
    val currentScrolledPx by rememberUpdatedState(scrolledPx)
    val currentLeftToScrollPx by rememberUpdatedState(leftToScrollPx)
    DisposableEffect(controller) {
        val key = Any()
        controller.register(key, { currentLeftToScrollPx() }) { currentScrolledPx() }
        onDispose { controller.clear(key) }
    }
}

/** Draws edge scrims over content without intercepting touch events. */
@Composable
internal fun Modifier.shellEdgeScrimOverlay(bottom: ShellBottom): Modifier {
    val background = MaterialTheme.colorScheme.background
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navigationBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // The tab bar has the page's color, so content fades out above it.
    val fadeEnd = if (bottom.hasBar) navigationBarBottom + shellBottomBarHeight() else 0.dp
    val fadeHeight =
        if (bottom.hasBar) ShellBottomScrimExtra else navigationBarBottom + ShellBottomScrimExtra
    val scrimController = LocalShellEdgeScrim.current
    val cover = LocalShellChromeCover.current
    return drawWithContent {
        drawContent()
        // A screen that covers the chrome brings solid bars of its own.
        if (cover.covered) return@drawWithContent
        scrimController.scrolledPx()?.let { scrolledPx ->
            drawTopEdgeScrim(
                background = background,
                solidPx = (statusBarTop + ShellTopScrimSolid).toPx(),
                bottomPx = topScrimBottomPx(
                    scrolledPx = scrolledPx,
                    restPx = (statusBarTop + ShellTopScrimExtra).toPx(),
                    featherPx = ShellTopScrimFeather.toPx()
                )
            )
        }
        drawBottomEdgeScrim(background, fadeHeight, fadeEnd, scrimController.leftToScrollPx())
    }
}

private fun DrawScope.drawTopEdgeScrim(background: Color, solidPx: Float, bottomPx: Float) {
    drawRect(
        brush = Brush.verticalGradient(
            colorStops = topEdgeScrimStops(background, solidPx / bottomPx),
            startY = 0f,
            endY = bottomPx
        ),
        size = Size(size.width, bottomPx)
    )
}

/**
 * How much of the bottom scrim shows. Over the last bit of the page it moves down as far as the
 * content moves up, so that nothing is dimmed at the end.
 */
internal fun bottomScrimShownPx(heightPx: Float, leftToScrollPx: Float): Float =
    leftToScrollPx.coerceIn(0f, heightPx)

private fun DrawScope.drawBottomEdgeScrim(
    background: Color,
    height: Dp,
    fromBottom: Dp,
    leftToScrollPx: Float
) {
    val heightPx = height.toPx()
    val shownPx = bottomScrimShownPx(heightPx, leftToScrollPx)
    if (shownPx <= 0f) return
    val topY = size.height - fromBottom.toPx() - shownPx
    drawRect(
        brush = Brush.verticalGradient(
            colors = bottomEdgeScrimColors(background),
            startY = topY,
            endY = topY + heightPx
        ),
        topLeft = Offset(0f, topY),
        size = Size(size.width, shownPx)
    )
}
