package com.eskerra.go.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
 * - top and bottom edge scrims so content fades under the floating chrome
 * - a bottom new-note input while reading the vault
 * - a top-right hamburger Menu button with a sync dot: none when all is pushed, yellow when that
 *   is not certain, red when the user has to act
 * - an optional top-left floating Back button (note reader) sharing the hamburger's center line
 * - the workspace [title] between them, on the screens that belong to a workspace
 *
 * The shell owns no app state. It reports the menu overlay through [onMenuClick], and renders the
 * active screen edge-to-edge via [content]. Scrollable screens
 * should apply [LocalShellChromeInsets] through [shellScrollContentPadding] so content can pass under
 * the floating chrome while remaining reachable.
 */
@Composable
fun AppShell(
    syncIndicator: ShellSyncIndicatorState?,
    shellInput: ShellInputPresentation? = null,
    onMenuClick: () -> Unit,
    onBack: (() -> Unit)? = null,
    title: ShellTitle? = null,
    content: @Composable (contentModifier: Modifier) -> Unit
) {
    val chromeInsets = rememberShellChromeInsets(
        newNoteInputVisible = shellInput?.visible == true
    )
    val topScrimController = remember { ShellTopScrimController() }

    val cover = remember { ShellChromeCover() }

    CompositionLocalProvider(
        LocalShellChromeCover provides cover,
        LocalShellChromeInsets provides chromeInsets,
        LocalShellTopScrim provides topScrimController
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            content(
                Modifier
                    .fillMaxSize()
                    .shellEdgeScrimOverlay()
            )

            if (title != null && !cover.covered) {
                ShellWorkspaceTitle(
                    title = title,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = ShellChromeCenterFromStatusBar - ShellTopChromeHeight / 2)
                )
            }

            if (onBack != null && !cover.covered) {
                ShellChromeButton(
                    onClick = onBack,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(start = 16.dp, top = ShellChromeButtonTop)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }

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

            if (shellInput?.visible == true && !cover.covered) {
                ShellNewNoteInput(
                    searchMode = shellInput.searchMode,
                    onSearchModeChange = shellInput.onSearchModeChange,
                    value = shellInput.value,
                    onValueChange = shellInput.onValueChange,
                    composeEnabled = shellInput.composeEnabled,
                    onSubmit = shellInput.onSubmit,
                    submitEnabled = shellInput.submitEnabled,
                    isSaving = shellInput.isSaving,
                    errorMessage = shellInput.errorMessage,
                    fieldSignal = shellInput.fieldSignal,
                    onFieldSignalHandled = shellInput.onFieldSignalHandled,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .onGloballyPositioned { ColdStartTrace.markInputReady() }
                        .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 11.dp)
                )
            }
        }
    }
}
