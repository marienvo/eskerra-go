package com.eskerra.go.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.eskerra.go.core.model.NoteId
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Real navigation, because it decodes route arguments itself. */
@RunWith(AndroidJUnit4::class)
class RouteArgumentTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var navController: NavHostController

    private val names = listOf("50% off + more", "a%2Fb", "C++ & c?d#e", "Één plan")

    private fun showRoutes() = compose.setContent {
        navController = rememberNavController()
        NavHost(navController, startDestination = "start") {
            composable("start") { }
            composable(AppRoute.NOTE_PATTERN) { }
            composable(AppRoute.EDITOR_PATTERN) { }
            composable(
                AppRoute.SEARCH_PATTERN,
                listOf(
                    navArgument(AppRoute.SEARCH_QUERY_ARG) {
                        type = NavType.StringType
                        defaultValue = ""
                    }
                )
            ) { }
        }
    }

    private fun argumentAt(route: String, name: String): String {
        compose.runOnUiThread { navController.navigate(route) }
        compose.waitForIdle()
        return compose.runOnUiThread<String> {
            navController.currentBackStackEntry?.arguments?.getString(name).orEmpty()
        }
    }

    @Test
    fun readerAndEditorGetTheNoteThatWasOpened() {
        showRoutes()
        names.map { NoteId("Folder/$it.md") }.forEach { id ->
            val note = argumentAt(AppRoute.note(id), AppRoute.NOTE_ARG)
            assertEquals(id, AppRoute.noteIdOf(note))
            val editor = argumentAt(AppRoute.editor(id), AppRoute.EDITOR_ARG)
            assertEquals(id, AppRoute.noteIdOf(editor))
        }
    }

    @Test
    fun searchGetsTheTextThatWasTyped() {
        showRoutes()
        names.forEach { query ->
            assertEquals(query, argumentAt(AppRoute.search(query), AppRoute.SEARCH_QUERY_ARG))
        }
    }
}
