package com.eskerra.go.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.eskerra.go.feature.menu.MenuEntry
import com.eskerra.go.feature.menu.MenuScreen
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Leaves a strip of scrim to tap beside the drawer on a narrow phone. */
private val DrawerWidth = 300.dp

/**
 * Hamburger menu as a drawer from the side of the menu button, over the current screen. It closes on
 * scrim tap, Back and a swipe towards its edge; choosing an item closes it first, then navigates.
 * Opening or closing it never touches the NavHost, so the route underneath is preserved.
 */
@Composable
internal fun AppMenuDrawer(
    items: List<MenuEntry>,
    syncIndicator: ShellSyncIndicatorState?,
    onDismiss: () -> Unit,
    onItemClick: (String) -> Unit
) {
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var chosen by remember { mutableStateOf<String?>(null) }
    val dismiss by rememberUpdatedState(onDismiss)
    val click by rememberUpdatedState(onItemClick)
    fun close() {
        scope.launch { drawerState.close() }
    }

    // Every way of closing ends here, once the drawer is out of sight.
    LaunchedEffect(drawerState) {
        launch { drawerState.open() }
        var opening = false
        snapshotFlow {
            Triple(
                drawerState.currentValue,
                drawerState.targetValue,
                drawerState.isAnimationRunning
            )
        }.first { (current, target, running) ->
            if (target == DrawerValue.Open) opening = true
            opening && current == DrawerValue.Closed && target == DrawerValue.Closed && !running
        }
        dismiss()
        chosen?.let(click)
    }

    // Composed after the NavHost, so Back reaches the menu first.
    BackHandler(onBack = ::close)
    val direction = LocalLayoutDirection.current
    // The drawer only opens at the start side; mirroring puts it at the menu button's side.
    val mirrored = if (direction == LayoutDirection.Ltr) {
        LayoutDirection.Rtl
    } else {
        LayoutDirection.Ltr
    }
    CompositionLocalProvider(LocalLayoutDirection provides mirrored) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ModalDrawerSheet(Modifier.width(DrawerWidth)) {
                    CompositionLocalProvider(LocalLayoutDirection provides direction) {
                        MenuContent(items, syncIndicator) { item ->
                            chosen = item
                            close()
                        }
                    }
                }
            }
        ) {
            Box(Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun MenuContent(
    items: List<MenuEntry>,
    syncIndicator: ShellSyncIndicatorState?,
    onItemClick: (String) -> Unit
) {
    var notes by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(syncIndicator?.situation) {
        notes = syncIndicator?.countNotes?.invoke()
    }
    MenuScreen(
        items = items,
        status = syncIndicator?.let {
            MenuEntry(syncLineMenuTarget(it.situation), syncLineText(it.situation, notes))
        },
        onItemClick = onItemClick
    )
}

/** The app menu: each item leads to a screen. */
@Composable
internal fun AppMenu(
    syncIndicator: ShellSyncIndicatorState?,
    navigate: (String) -> Unit,
    onDismiss: () -> Unit
) = AppMenuDrawer(
    items = buildMenuEntries(),
    syncIndicator = syncIndicator,
    onDismiss = onDismiss,
    onItemClick = { id ->
        when (id) {
            MENU_SYNC_STATUS -> navigate(AppRoute.SYNC)
            MENU_SYNC_SETTINGS -> navigate(AppRoute.SYNC_SETTINGS)
            MENU_REMINDER_SETTINGS -> navigate(AppRoute.REMINDER_SETTINGS)
        }
    }
)
