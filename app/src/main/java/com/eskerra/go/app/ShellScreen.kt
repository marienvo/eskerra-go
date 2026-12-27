package com.eskerra.go.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp

/**
 * The screen that is really composed; the back stack is a few frames ahead of it. [ShellScreen]
 * writes this while composing. Only what comes later in that frame reads it: the pill, composed
 * after the screens, and drawing. That way they all change in one frame.
 */
internal class ShownScreen {
    var entryId by mutableStateOf<String?>(null)
    var route by mutableStateOf<String?>(null)
}

/** What a screen needs to draw its own part of the floating chrome, given its route. */
internal class ShellScreenChrome(
    val currentEntryId: String?,
    val currentRoute: String?,
    val shown: ShownScreen,
    val titleOf: (route: String?) -> ShellTitle?,
    val hasPill: (route: String?) -> Boolean,
    val onBack: () -> Unit
)

internal val LocalShellScreenChrome = compositionLocalOf<ShellScreenChrome?> { null }

/**
 * One destination with the chrome that belongs to it: edge scrims, workspace title and Back.
 * Drawn here rather than in [AppShell], they reach the display in the same frame as [content],
 * however long that takes to compose. A screen that is being left keeps the title it had.
 */
@Composable
internal fun ShellScreen(entryId: String, route: String?, content: @Composable () -> Unit) {
    val chrome = LocalShellScreenChrome.current
    if (chrome == null) {
        content()
        return
    }
    val isCurrent = chrome.currentEntryId == entryId
    val cover = LocalShellChromeCover.current
    val scrim = remember { ShellTopScrimController() }
    val kept = remember { KeptTitle() }
    val title = if (isCurrent || !kept.isSet) chrome.titleOf(route) else kept.title
    SideEffect {
        kept.title = title
        kept.isSet = true
    }
    if (isCurrent) {
        chrome.shown.entryId = entryId
        chrome.shown.route = route
    }

    CompositionLocalProvider(
        LocalShellTopScrim provides scrim,
        LocalShellChromeInsets provides rememberShellChromeInsets(chrome.hasPill(route))
    ) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().shellEdgeScrimOverlay()) { content() }

            if (title != null && !cover.covered) {
                ShellWorkspaceTitle(
                    title = title,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = ShellChromeCenterFromStatusBar - ShellTopChromeHeight / 2)
                )
            }
            if (AppRoute.hasBackButton(route) && !cover.covered) {
                ShellChromeButton(
                    // A second tap must not leave the screen below as well.
                    onClick = { if (isCurrent) chrome.onBack() },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(start = 16.dp, top = ShellChromeButtonTop)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }
        }
    }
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

private class KeptTitle {
    var title: ShellTitle? = null
    var isSet = false
}
