package com.eskerra.go.app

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

/** Extra fade above the navigation bar inset for the bottom edge scrim. */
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
 * The page behind the title is empty and has the scrim's color, so the scrim can always be there.
 * A screen that put its own bar in the title's place ([titleCovered]) has it under the scrim, which
 * then fades in over the [fadePx] in which that bar scrolls away.
 */
internal fun topScrimAlpha(scrolledPx: Float, titleCovered: Boolean, fadePx: Float): Float =
    if (titleCovered) (scrolledPx / fadePx).coerceIn(0f, 1f) else 1f

/**
 * How far (px) this list is scrolled from its top, for [ShellTopScrimReveal]. Exact until the first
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

/**
 * Knows how far the current screen has scrolled. A screen whose content scrolls under the floating
 * buttons registers a provider via [ShellTopScrimReveal]. Without one nothing can be under the
 * buttons, so there is no scrim. While a screen change keeps two screens composed, the one that
 * arrived last decides.
 */
internal class ShellTopScrimController {
    private var scrollProviders by mutableStateOf(emptyList<Pair<Any, () -> Float>>())

    /** The scrolled distance (px), possibly unbounded; null when no screen is registered. */
    fun scrolledPx(): Float? = scrollProviders.lastOrNull()?.second?.invoke()

    fun register(key: Any, scrolledPx: () -> Float) {
        scrollProviders = scrollProviders.filter { it.first != key } + (key to scrolledPx)
    }

    fun clear(key: Any) {
        scrollProviders = scrollProviders.filter { it.first != key }
    }
}

internal val LocalShellTopScrim = compositionLocalOf { ShellTopScrimController() }

/**
 * Puts the top scrim over this screen and lets its fade follow [scrolledPx]: the distance, in px,
 * this screen has scrolled from rest. It is read during drawing, not composition, so scrolling
 * doesn't trigger recomposition. Unregisters when this composable leaves composition.
 */
@Composable
fun ShellTopScrimReveal(scrolledPx: () -> Float) {
    val controller = LocalShellTopScrim.current
    val currentScrolledPx by rememberUpdatedState(scrolledPx)
    DisposableEffect(controller) {
        val key = Any()
        controller.register(key) { currentScrolledPx() }
        onDispose { controller.clear(key) }
    }
}

/**
 * Draws edge scrims over content without intercepting touch events. [titleCovered] tells whether
 * the screen has its own bar in the title's place; it is read during drawing.
 */
@Composable
internal fun Modifier.shellEdgeScrimOverlay(titleCovered: () -> Boolean): Modifier {
    val background = MaterialTheme.colorScheme.background
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navigationBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomHeight = navigationBarBottom + ShellBottomScrimExtra
    val topScrimController = LocalShellTopScrim.current
    return drawWithContent {
        drawContent()
        topScrimController.scrolledPx()?.let { scrolledPx ->
            drawTopEdgeScrim(
                background = background,
                solidPx = (statusBarTop + ShellTopScrimSolid).toPx(),
                bottomPx = topScrimBottomPx(
                    scrolledPx = scrolledPx,
                    restPx = (statusBarTop + ShellTopScrimExtra).toPx(),
                    featherPx = ShellTopScrimFeather.toPx()
                ),
                alpha = topScrimAlpha(scrolledPx, titleCovered(), ShellTopChromeHeight.toPx())
            )
        }
        drawBottomEdgeScrim(background, bottomHeight)
    }
}

private fun DrawScope.drawTopEdgeScrim(
    background: Color,
    solidPx: Float,
    bottomPx: Float,
    alpha: Float
) {
    if (alpha <= 0f) return
    drawRect(
        brush = Brush.verticalGradient(
            colorStops = topEdgeScrimStops(background, solidPx / bottomPx),
            startY = 0f,
            endY = bottomPx
        ),
        size = Size(size.width, bottomPx),
        alpha = alpha
    )
}

internal fun DrawScope.drawBottomEdgeScrim(background: Color, height: Dp) {
    val heightPx = height.toPx()
    if (heightPx <= 0f) return
    val topY = size.height - heightPx
    drawRect(
        brush = Brush.verticalGradient(
            colors = bottomEdgeScrimColors(background),
            startY = topY,
            endY = size.height
        ),
        topLeft = Offset(0f, topY),
        size = Size(size.width, heightPx)
    )
}
