package com.eskerra.go.app

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.eskerra.go.feature.menu.MenuEntry
import com.eskerra.go.feature.menu.MenuScreen
import kotlinx.coroutines.launch

/**
 * Hamburger menu rendered as a [ModalBottomSheet] overlay. It dismisses on scrim tap and Back
 * (handled by [ModalBottomSheet]); selecting an item animates the sheet closed, then navigates.
 * Opening or closing it never touches the NavHost, so the route underneath is preserved.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppMenuSheet(
    items: List<MenuEntry>,
    syncIndicator: ShellSyncIndicatorState?,
    onDismiss: () -> Unit,
    onItemClick: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState()
    val scope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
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
            onItemClick = { item ->
                scope.launch {
                    sheetState.hide()
                    onDismiss()
                    onItemClick(item)
                }
            }
        )
    }
}

/** The app menu: each item leads to a screen. */
@Composable
internal fun AppMenu(
    syncIndicator: ShellSyncIndicatorState?,
    navigate: (String) -> Unit,
    onDismiss: () -> Unit
) = AppMenuSheet(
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
