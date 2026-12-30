package com.eskerra.go.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import com.eskerra.go.data.perf.ColdStartTrace

/**
 * Navigation shell around the current screen: the tab bar at the bottom, and above it the new-note
 * input while reading the vault.
 *
 * These stay put from screen to screen. What differs per screen (title, Back, scrims) is drawn by
 * [ShellScreen], so that it never runs ahead of the content it belongs to.
 *
 * The shell owns no app state. It reports taps on the tabs through [onTab], and renders the
 * active screen edge-to-edge via [content]. Scrollable screens
 * should apply [LocalShellChromeInsets] through [shellScrollContentPadding] so content can pass under
 * the floating chrome while remaining reachable.
 */
@Composable
internal fun AppShell(
    syncIndicator: ShellSyncIndicatorState?,
    shellInput: ShellInputPresentation,
    signals: HomeSignals,
    onTab: (ShellTab) -> Unit,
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
            val atBottom = Modifier.align(Alignment.BottomCenter)
            ShellTabs(screens, signals, syncIndicator, onTab, atBottom)
            ShellPill(shellInput, screens, atBottom)
        }
    }
}

/*
 * Both are composables of their own, so that they alone recompose, after the screen, when that
 * screen changes or covers them.
 */

@Composable
private fun ShellTabs(
    screens: ShellScreenChrome,
    signals: HomeSignals,
    syncIndicator: ShellSyncIndicatorState?,
    onTab: (ShellTab) -> Unit,
    modifier: Modifier
) {
    val bottom = screens.shownBottom()
    if (!bottom.hasBar || LocalShellChromeCover.current.covered) return
    ShellTabBar(
        bottom = bottom,
        signals = signals,
        syncIndicator = syncIndicator,
        onSelect = onTab,
        // The splash waits for the first control; without a pill that is this bar.
        modifier = if (bottom.pill == ShellPillKind.None && bottom.tabs.isNotEmpty()) {
            modifier.onGloballyPositioned { ColdStartTrace.markInputReady() }
        } else {
            modifier
        }
    )
}

@Composable
private fun ShellPill(
    input: ShellInputPresentation,
    screens: ShellScreenChrome,
    modifier: Modifier
) {
    val kind = screens.shownBottom().pill
    if (kind == ShellPillKind.None || LocalShellChromeCover.current.covered) return
    val aboveBar = PaddingValues(bottom = shellBottomBarHeight())
    val pillModifier = modifier
        .navigationBarsPadding()
        // Consumed, as the keyboard closes over the bar: the pill rides on the keyboard only.
        .padding(aboveBar)
        .consumeWindowInsets(aboveBar)
        .onGloballyPositioned { ColdStartTrace.markInputReady() }
        .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 11.dp)
    if (kind == ShellPillKind.SearchEntry) {
        ShellSearchEntry(onClick = { input.onSearchModeChange(true) }, modifier = pillModifier)
        return
    }
    // Another draft is another field: typing never goes on in it unnoticed.
    key(input.notePlaceholder) {
        ShellNewNoteInput(
            searchMode = input.searchMode,
            onSearchModeChange = input.onSearchModeChange,
            value = input.value,
            onValueChange = input.onValueChange,
            onSubmit = input.onSubmit,
            submitEnabled = input.submitEnabled,
            isSaving = input.isSaving,
            errorMessage = input.errorMessage,
            fieldSignal = input.fieldSignal,
            onFieldSignalHandled = input.onFieldSignalHandled,
            notePlaceholder = input.notePlaceholder,
            canUndoClear = input.canUndoClear,
            onClear = input.onClear,
            onUndoClear = input.onUndoClear,
            modifier = pillModifier
        )
    }
}
