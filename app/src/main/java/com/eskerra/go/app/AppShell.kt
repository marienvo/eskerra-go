package com.eskerra.go.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import com.eskerra.go.core.model.SyncDot
import com.eskerra.go.core.model.dot
import com.eskerra.go.data.perf.ColdStartTrace
import com.eskerra.go.ui.theme.EskerraChromeTokens

/**
 * Floating navigation shell. It overlays controls on top of the current screen:
 * - a bottom new-note input while reading the vault
 * - a top-right hamburger Menu button with a sync dot: none when all is pushed, yellow when that
 *   is not certain, red when the user has to act
 *
 * These stay put from screen to screen. What differs per screen (title, Back, scrims) is drawn by
 * [ShellScreen], so that it never runs ahead of the content it belongs to.
 *
 * The shell owns no app state. It reports the menu overlay through [onMenuClick], and renders the
 * active screen edge-to-edge via [content]. Scrollable screens
 * should apply [LocalShellChromeInsets] through [shellScrollContentPadding] so content can pass under
 * the floating chrome while remaining reachable.
 */
@Composable
internal fun AppShell(
    syncIndicator: ShellSyncIndicatorState?,
    shellInput: ShellInputPresentation? = null,
    onMenuClick: () -> Unit,
    screens: ShellScreenChrome,
    content: @Composable (contentModifier: Modifier) -> Unit
) {
    val cover = remember { ShellChromeCover() }

    CompositionLocalProvider(
        LocalShellChromeCover provides cover,
        LocalShellScreenChrome provides screens
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            content(Modifier.fillMaxSize())

            if (!cover.covered) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(
                            start = 16.dp,
                            end = 16.dp,
                            top = ShellChromeButtonTop,
                            bottom = 16.dp
                        ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val dot = syncIndicator?.situation?.dot ?: SyncDot.None
                    BadgedBox(
                        badge = {
                            if (dot != SyncDot.None) {
                                Badge(
                                    containerColor = if (dot == SyncDot.Red) {
                                        EskerraChromeTokens.SyncActionRequired
                                    } else {
                                        EskerraChromeTokens.SyncUncertain
                                    }
                                )
                            }
                        }
                    ) {
                        ShellChromeButton(onClick = onMenuClick) {
                            Icon(
                                Icons.Filled.Menu,
                                contentDescription = when (dot) {
                                    SyncDot.None -> "Menu"
                                    SyncDot.Yellow -> "Menu, not in sync"
                                    SyncDot.Red -> "Menu, sync needs attention"
                                }
                            )
                        }
                    }
                }
            }

            if (shellInput != null && !cover.covered) {
                ShellPill(shellInput, screens, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}

/** Its own composable, so that it alone recomposes, after the screen, when that screen changes. */
@Composable
private fun ShellPill(
    input: ShellInputPresentation,
    screens: ShellScreenChrome,
    modifier: Modifier
) {
    if (!screens.hasPill(screens.shown.route ?: screens.currentRoute)) return
    ShellNewNoteInput(
        searchMode = input.searchMode,
        onSearchModeChange = input.onSearchModeChange,
        value = input.value,
        onValueChange = input.onValueChange,
        composeEnabled = input.composeEnabled,
        onSubmit = input.onSubmit,
        submitEnabled = input.submitEnabled,
        isSaving = input.isSaving,
        errorMessage = input.errorMessage,
        fieldSignal = input.fieldSignal,
        onFieldSignalHandled = input.onFieldSignalHandled,
        modifier = modifier
            .navigationBarsPadding()
            .onGloballyPositioned { ColdStartTrace.markInputReady() }
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 11.dp)
    )
}
