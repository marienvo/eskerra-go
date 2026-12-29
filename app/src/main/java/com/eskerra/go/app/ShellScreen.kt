package com.eskerra.go.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent

/**
 * The screen that is really composed; the back stack is a few frames ahead of it. [ShellScreen]
 * writes this while composing. Only what comes later in that frame reads it: the tab bar and pill,
 * composed after the screens, and drawing. That way they all change in one frame.
 */
internal class ShownScreen {
    var entryId by mutableStateOf<String?>(null)
    var bottom by mutableStateOf<ShellBottom?>(null)
}

/** What a screen needs to draw its own part of the floating chrome, given its route. */
internal class ShellScreenChrome(
    val currentEntryId: String?,
    val currentRoute: String?,
    val shown: ShownScreen,
    val titleOf: (route: String?) -> ShellTitle?,
    val bottomOf: (route: String?) -> ShellBottom,
    val onBack: () -> Unit
) {
    fun shownBottom(): ShellBottom = shown.bottom ?: bottomOf(currentRoute)
}

internal val LocalShellScreenChrome = compositionLocalOf<ShellScreenChrome?> { null }

/**
 * One destination with the chrome that belongs to it: edge scrims, workspace title, Back and the
 * screen's own [ShellTopAction].
 * Drawn here rather than in [AppShell], they reach the display in the same frame as [content],
 * however long that takes to compose. A screen that is being left keeps what it had.
 */
@Composable
internal fun ShellScreen(entryId: String, route: String?, content: @Composable () -> Unit) {
    val chrome = LocalShellScreenChrome.current
    if (chrome == null) {
        content()
        return
    }
    val isCurrent = chrome.currentEntryId == entryId
    val scrim = remember { ShellEdgeScrimController() }
    val actions = remember { ShellTopActions() }
    val kept = remember { KeptChrome() }
    val title = if (isCurrent || !kept.isSet) chrome.titleOf(route) else kept.title
    val bottom = kept.bottom.takeUnless { isCurrent } ?: chrome.bottomOf(route)
    SideEffect {
        kept.title = title
        kept.bottom = bottom
        kept.isSet = true
    }
    if (isCurrent) {
        chrome.shown.entryId = entryId
        chrome.shown.bottom = bottom
    }

    CompositionLocalProvider(
        LocalShellEdgeScrim provides scrim,
        LocalShellTopActions provides actions,
        LocalShellChromeInsets provides rememberShellChromeInsets(bottom)
    ) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().shellEdgeScrimOverlay(bottom)) { content() }
            ShellTopChrome(
                title = title,
                // A second tap must not leave the screen below as well.
                onBack = { if (isCurrent) chrome.onBack() }
                    .takeIf { AppRoute.hasBackButton(route) },
                actions = actions,
                onAction = { if (isCurrent) actions.onClick() }
            )
        }
    }
}

/** Composed after the content, so that a selection there replaces it in the same frame. */
@Composable
private fun BoxScope.ShellTopChrome(
    title: ShellTitle?,
    onBack: (() -> Unit)?,
    actions: ShellTopActions,
    onAction: () -> Unit
) {
    if (LocalShellChromeCover.current.covered) return
    val action = actions.shown
    if (title != null) {
        ShellWorkspaceTitle(
            title = title,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = ShellChromeCenterFromStatusBar - ShellTopChromeHeight / 2)
        )
    }
    if (onBack != null) {
        ShellCornerButton(
            Alignment.TopStart,
            Icons.AutoMirrored.Filled.ArrowBack,
            "Back",
            onBack
        )
    }
    action?.let { ShellCornerButton(Alignment.TopEnd, it.icon, it.description, onAction) }
}

/**
 * Stops drawing a screen from the frame its successor is there. On the way back the NavHost keeps
 * the old screen on top for one frame more, under chrome that already belongs to the new one.
 */
@Composable
internal fun Modifier.hideOnceReplaced(entryId: String): Modifier {
    val chrome = LocalShellScreenChrome.current ?: return this
    val current = chrome.currentEntryId
    // Unknown while the app starts: then this is the first screen.
    val replaced = current != null && current != entryId
    return drawWithContent {
        if (!replaced || chrome.shown.entryId != current) drawContent()
    }
}

private class KeptChrome {
    var title: ShellTitle? = null
    var bottom: ShellBottom? = null
    var isSet = false
}
