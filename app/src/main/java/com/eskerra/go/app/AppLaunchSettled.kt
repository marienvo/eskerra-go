package com.eskerra.go.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import com.eskerra.go.feature.todayhub.TodayHubUiState
import kotlinx.coroutines.delay

internal const val MIN_SPLASH_HOLD_MS = 150L

/**
 * True when the gate, the first screen, and Today Hub are all ready to reveal the UI.
 *
 * For [AppGateState.Ready], [startSurfaceReady] says the screen the app opened on has its content.
 * That is Home on a cold start, but a note, editor or other route when Android restores the back
 * stack. [todayHubUiState] must be non-null and non-Loading.
 */
internal fun isLaunchSettled(
    gateState: AppGateState,
    startSurfaceReady: Boolean,
    todayHubUiState: TodayHubUiState?
): Boolean = when (gateState) {
    AppGateState.Loading -> false
    is AppGateState.NeedsSetup -> true
    is AppGateState.Ready ->
        startSurfaceReady &&
            todayHubUiState != null &&
            todayHubUiState !is TodayHubUiState.Loading
}

/**
 * Dismisses the splash once [isLaunchSettled] becomes true.
 * Keys on the derived settled flag, not individual state objects, so
 * [InboxUiState.Content.isRefreshing] toggles do not restart the effect.
 */
@Composable
internal fun AppLaunchSettledEffect(
    gateState: AppGateState,
    startSurfaceReady: Boolean,
    todayHubUiState: TodayHubUiState?,
    onLaunchSettled: () -> Unit,
    minSplashHoldMs: Long = MIN_SPLASH_HOLD_MS
) {
    val launchSettled = isLaunchSettled(
        gateState,
        startSurfaceReady,
        todayHubUiState
    )
    LaunchedEffect(gateState, launchSettled) {
        if (!launchSettled) {
            return@LaunchedEffect
        }
        withFrameNanos { }
        if (minSplashHoldMs > 0L) {
            delay(minSplashHoldMs)
        }
        onLaunchSettled()
    }
}

/** Reports the first screen as ready once [ready]. */
@Composable
internal fun StartSurfaceReadyEffect(ready: Boolean, onReady: () -> Unit) {
    LaunchedEffect(ready) {
        if (ready) onReady()
    }
}

/** Routes without content to wait for are ready as soon as they are composed. */
@Composable
internal fun OtherRouteReadyEffect(route: String?, onReady: () -> Unit) {
    StartSurfaceReadyEffect(isReadyOnComposition(route), onReady)
}

/** Home, inbox, reader and editor report their own readiness. */
internal fun isReadyOnComposition(route: String?): Boolean = route != null &&
    route != AppRoute.HOME &&
    route != AppRoute.INBOX &&
    route != AppRoute.NOTE_PATTERN &&
    route != AppRoute.EDITOR_PATTERN
