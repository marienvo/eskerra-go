package com.eskerra.go.feature.inbox

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.eskerra.go.app.HomeSignals
import com.eskerra.go.app.ShellBottom
import com.eskerra.go.app.ShellPillKind
import com.eskerra.go.app.ShellTab
import com.eskerra.go.app.ShellTabBar
import com.eskerra.go.ui.theme.EskerraGoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The actions for a selection stand exactly where the tabs were. */
@RunWith(AndroidJUnit4::class)
class InboxSelectionBarTest {
    @get:Rule
    val compose = createComposeRule()

    private var selecting by mutableStateOf(false)
    private var fontScale by mutableFloatStateOf(1f)

    @Test
    fun theActionsTakeTheExactPlaceOfTheTabs() {
        show()
        listOf(1f, 1.3f, 2f).forEach { scale ->
            fontScale = scale
            selecting = false
            val tabBar = compose.onNodeWithTag(BAR).getUnclippedBoundsInRoot()
            val tabs = listOf("Home", "Inbox", "More").map(::boundsOf)
            selecting = true
            val actionBar = compose.onNodeWithTag(BAR).getUnclippedBoundsInRoot()
            val actions = listOf("Move", "Snooze", "Delete").map(::boundsOf)

            assertEquals("Bar at $scale", tabBar, actionBar)
            assertEquals("Items at $scale", tabs, actions)
        }
    }

    private fun boundsOf(label: String) = compose.onNodeWithText(label).getUnclippedBoundsInRoot()

    private fun show() = compose.setContent {
        val density = LocalDensity.current.density
        CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
            EskerraGoTheme {
                Box(Modifier.width(360.dp).testTag(BAR)) {
                    if (selecting) {
                        InboxSelectionActionBar(
                            selectedCount = 1,
                            holdsNotes = true,
                            canSnooze = true,
                            isBusy = false,
                            error = null,
                            onDelete = {},
                            onSnooze = {},
                            moveTargets = listOf(InboxMoveTarget("Other", "Other")),
                            onMove = {},
                            onMarkDone = {}
                        )
                    } else {
                        ShellTabBar(
                            bottom = ShellBottom(
                                hasBar = true,
                                tabs = listOf(ShellTab.Home, ShellTab.Inbox, ShellTab.More),
                                selected = ShellTab.Inbox,
                                pill = ShellPillKind.Field
                            ),
                            signals = HomeSignals(),
                            syncIndicator = null,
                            onSelect = {}
                        )
                    }
                }
            }
        }
    }

    private companion object {
        const val BAR = "bar"
    }
}
