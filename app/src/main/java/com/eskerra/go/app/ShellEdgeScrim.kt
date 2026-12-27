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
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * How far the top scrim reaches below the status bar: just past the floating buttons.
 *
 * [scrolledFromTopPx] can only measure while the workspace header is still laid out, which is until
 * it has scrolled past its own height plus the list's top padding. Keep this within that distance,
 * or the scrim jumps over its last part.
 */
internal val ShellTopScrimExtra = ShellTopChromeHeight

/** Extra fade above the navigation bar inset for the bottom edge scrim. */
internal val ShellBottomScrimExtra = 48.dp

private const val SCRIM_MID_ALPHA = 0.6f

/** The top scrim also carries the workspace title, so it stays nearly solid behind it. */
private const val TOP_SCRIM_MID_ALPHA = 0.92f

/** How far below the floating buttons' center line the title's text ends. */
private val TitleBelowCenter = 16.dp

/** Gradient stops for the top scrim; [midStop] is where it is still nearly opaque. */
internal fun topEdgeScrimStops(background: Color, midStop: Float): Array<Pair<Float, Color>> =
    arrayOf(
        0f to background,
        midStop to background.copy(alpha = TOP_SCRIM_MID_ALPHA),
        1f to Color.Transparent
    )

internal fun bottomEdgeScrimColors(background: Color): List<Color> = listOf(
    Color.Transparent,
    background.copy(alpha = SCRIM_MID_ALPHA),
    background
)

/**
 * Vertical offset (in px, `<= 0`) to apply to the top scrim so that [revealedPx] of its
 * [fullPx]-tall height is on screen, with the rest translated up above the top edge. Clamps
 * [revealedPx] to `[0, fullPx]` so callers can pass raw, unclamped scroll offsets.
 */
internal fun topScrimTranslationPx(revealedPx: Float, fullPx: Float): Float =
    revealedPx.coerceIn(0f, fullPx) - fullPx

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
 * Tracks how far the floating top scrim should be revealed, driven by scroll position rather
 * than time. A screen whose content scrolls under the floating buttons registers a provider via
 * [ShellTopScrimReveal]. Without one nothing can be under the buttons, so the scrim stays hidden.
 * While a screen change keeps two screens composed, the one that arrived last decides.
 */
internal class ShellTopScrimController {
    private var revealProviders by mutableStateOf(emptyList<Pair<Any, () -> Float>>())

    /** The revealed distance (px), clamped to `[0, fullPx]`; 0 when no screen is registered. */
    fun revealedPx(fullPx: Float): Float {
        val provider = revealProviders.lastOrNull()?.second ?: return 0f
        return provider().coerceIn(0f, fullPx)
    }

    fun register(key: Any, revealedPx: () -> Float) {
        revealProviders = revealProviders.filter { it.first != key } + (key to revealedPx)
    }

    fun clear(key: Any) {
        revealProviders = revealProviders.filter { it.first != key }
    }
}

internal val LocalShellTopScrim = compositionLocalOf { ShellTopScrimController() }

/**
 * Reveals the floating top scrim by [revealedPx]: the distance, in px, this screen has scrolled
 * from rest. The scrim tracks it 1:1, so it slides into place at exactly the speed the user
 * scrolls. [revealedPx] is read during drawing, not composition, so scrolling doesn't trigger
 * recomposition. Unregisters when this composable leaves composition.
 */
@Composable
fun ShellTopScrimReveal(revealedPx: () -> Float) {
    val controller = LocalShellTopScrim.current
    val currentRevealedPx by rememberUpdatedState(revealedPx)
    DisposableEffect(controller) {
        val key = Any()
        controller.register(key) { currentRevealedPx() }
        onDispose { controller.clear(key) }
    }
}

/** Draws edge scrims over content without intercepting touch events. */
@Composable
fun Modifier.shellEdgeScrimOverlay(): Modifier {
    val background = MaterialTheme.colorScheme.background
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navigationBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val topHeight = statusBarTop + ShellTopScrimExtra
    val topMidStop = (statusBarTop + ShellChromeCenterFromStatusBar + TitleBelowCenter) / topHeight
    val bottomHeight = navigationBarBottom + ShellBottomScrimExtra
    val topScrimController = LocalShellTopScrim.current
    val cover = LocalShellChromeCover.current
    return drawWithContent {
        drawContent()
        // A screen that covers the chrome brings solid bars of its own.
        if (cover.covered) return@drawWithContent
        val topHeightPx = topHeight.toPx()
        val revealedPx = topScrimController.revealedPx(topHeightPx)
        translate(top = topScrimTranslationPx(revealedPx, topHeightPx)) {
            drawTopEdgeScrim(background, topHeight, topMidStop)
        }
        drawBottomEdgeScrim(background, bottomHeight)
    }
}

internal fun DrawScope.drawTopEdgeScrim(background: Color, height: Dp, midStop: Float) {
    val heightPx = height.toPx()
    if (heightPx <= 0f) return
    drawRect(
        brush = Brush.verticalGradient(
            colorStops = topEdgeScrimStops(background, midStop),
            startY = 0f,
            endY = heightPx
        ),
        size = Size(size.width, heightPx)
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
