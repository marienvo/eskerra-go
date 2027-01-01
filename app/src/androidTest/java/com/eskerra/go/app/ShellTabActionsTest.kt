package com.eskerra.go.app

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class ShellTabActionsTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var nav: NavHostController
    private lateinit var tabs: ShellTabActions
    private var weekResets = 0

    @Before
    fun setUp() {
        compose.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = AppRoute.HOME) {
                listOf(
                    AppRoute.HOME,
                    AppRoute.INBOX,
                    AppRoute.MORE,
                    AppRoute.SEARCH,
                    AppRoute.SYNC_SETTINGS,
                    AppRoute.NOTE_PATTERN
                ).forEach { route -> composable(route) {} }
            }
        }
        compose.waitForIdle()
        tabs = ShellTabActions(nav, HomeSignals(), isBoard = false) {
            weekResets++
            false
        }
    }

    @Test
    fun homeFromTheSettings_returnsToTheNote_andThenGoesHome() = onUi {
        nav.navigate(NOTE)
        tabs.select(ShellTab.More)
        nav.navigate(AppRoute.SYNC_SETTINGS)

        tabs.select(ShellTab.Home)
        assertEquals(AppRoute.NOTE_PATTERN, route())
        assertEquals(0, weekResets)

        tabs.select(ShellTab.Home)
        assertEquals(AppRoute.HOME, route())
        assertEquals(1, weekResets)
    }

    @Test
    fun homeFromSearchOverANote_returnsToTheNote() = onUi {
        nav.navigate(NOTE)
        nav.navigate(AppRoute.SEARCH)

        tabs.select(ShellTab.Home)

        assertEquals(AppRoute.NOTE_PATTERN, route())
    }

    @Test
    fun homeFromMoreOverHome_goesStraightHome() = onUi {
        tabs.select(ShellTab.More)

        tabs.select(ShellTab.Home)

        assertEquals(AppRoute.HOME, route())
        assertEquals(1, weekResets)
    }

    @Test
    fun inboxFromMore_leavesNothingButHomeBelow() = onUi {
        nav.navigate(NOTE)
        tabs.select(ShellTab.More)

        tabs.select(ShellTab.Inbox)

        assertEquals(AppRoute.INBOX, route())
        nav.popBackStack()
        assertEquals(AppRoute.HOME, route())
    }

    private fun route() = nav.currentDestination?.route

    private fun onUi(block: () -> Unit) = compose.runOnUiThread(block)

    private companion object {
        const val NOTE = "note/a.md"
    }
}
