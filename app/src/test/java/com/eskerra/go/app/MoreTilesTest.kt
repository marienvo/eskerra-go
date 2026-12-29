package com.eskerra.go.app

import com.eskerra.go.core.model.SyncSituation
import com.eskerra.go.data.workspace.repositoryB
import com.eskerra.go.feature.repositories.RepositoryStatus
import com.eskerra.go.ui.theme.EskerraChromeTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoreTilesTest {
    private val settings = listOf("Repositories", "Sync settings", "Reminder settings")
    private val settingsRoutes =
        listOf(AppRoute.REPOSITORIES, AppRoute.SYNC_SETTINGS, AppRoute.REMINDER_SETTINGS)

    @Test
    fun theFirstTileTellsHowTheSyncStands() {
        val tiles = moreTiles(SyncSituation.Synced(5L), notes = 0, formatTime = { "20:04" })

        assertEquals(listOf("Synced at 20:04") + settings, tiles.map { it.title })
        assertEquals(listOf(AppRoute.SYNC) + settingsRoutes, tiles.map { it.route })
        assertNull(tiles.first().tint)
    }

    @Test
    fun aSyncThatIsNotSetUpLeadsToItsSettings() {
        assertEquals(AppRoute.SYNC_SETTINGS, moreTiles(SyncSituation.NotSetUp, null).first().route)
    }

    @Test
    fun aProblemColorsTheFirstTileLikeTheDot() {
        val tile = moreTiles(SyncSituation.ActionRequired("Broken."), null).first()

        assertEquals(EskerraChromeTokens.SyncActionRequired, tile.tint)
    }

    @Test
    fun whileTheSyncIsUnknownItsTileKeepsItsPlace() {
        val tiles = moreTiles(situation = null, notes = null)

        assertEquals(listOf("Sync status") + settings, tiles.map { it.title })
        assertEquals(listOf(AppRoute.SYNC) + settingsRoutes, tiles.map { it.route })
    }

    @Test
    fun theRepositoriesTileTellsHowManyOthersHaveAProblem() {
        val problem = RepositoryStatus(repositoryB, false, SyncSituation.ActionRequired("Broken."))
        val tile = moreTiles(SyncSituation.Synced(5L), 0, listOf(problem))[1]

        assertEquals("Repositories. 1 not synced", tile.title)
        assertEquals(EskerraChromeTokens.SyncActionRequired, tile.tint)
    }
}
