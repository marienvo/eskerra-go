package com.eskerra.go.app

import com.eskerra.go.core.model.SyncError
import com.eskerra.go.core.model.SyncSituation
import org.junit.Assert.assertEquals
import org.junit.Test

class ShellSyncIndicatorMappingTest {

    private val time: (Long) -> String = { "08:41" }

    @Test
    fun menuLine_explainsEachSituation() {
        assertEquals("Synced at 08:41", syncLineText(SyncSituation.Synced(1L), 0, time))
        assertEquals("2 notes not pushed yet", syncLineText(SyncSituation.Overdue(1L), 2, time))
        assertEquals("Offline. 1 note not pushed", syncLineText(SyncSituation.Offline(1L), 1, time))
        assertEquals(
            "Could not check GitHub. Last synced 08:41",
            syncLineText(SyncSituation.Failed(1L), 0, time)
        )
        assertEquals("Syncing…", syncLineText(SyncSituation.Syncing, 3, time))
    }

    @Test
    fun rejectedToken_leadsToSettings() {
        val situation = SyncSituation.ActionRequired(SyncError.AuthenticationFailed.message())

        assertEquals("Access token rejected. Tap to fix", syncLineText(situation, 0, time))
        assertEquals(MENU_SYNC_SETTINGS, syncLineMenuTarget(situation))
    }

    @Test
    fun otherBlockers_leadToTheStatusScreen() {
        val situation = SyncSituation.ActionRequired(SyncError.UnsafeLocalPath.message())

        assertEquals(MENU_SYNC_STATUS, syncLineMenuTarget(situation))
    }
}
