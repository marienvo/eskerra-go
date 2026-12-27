package com.eskerra.go.app

import androidx.lifecycle.Lifecycle
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.feature.todayhub.TodayHubUiState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppBootEffectsTest {

    @Test
    fun onStart_beforeAccepting_doesNotAutoSync() {
        assertFalse(
            shouldAutoSyncOnLifecycleEvent(
                event = Lifecycle.Event.ON_START,
                accepting = false
            )
        )
    }

    @Test
    fun onStart_afterAccepting_autoSyncs() {
        assertTrue(
            shouldAutoSyncOnLifecycleEvent(
                event = Lifecycle.Event.ON_START,
                accepting = true
            )
        )
    }

    @Test
    fun nonStartEvent_doesNotAutoSync() {
        assertFalse(
            shouldAutoSyncOnLifecycleEvent(
                event = Lifecycle.Event.ON_RESUME,
                accepting = true
            )
        )
    }

    @Test
    fun bootSync_doesNotFireBeforeLaunchSettles() {
        assertFalse(shouldTriggerBootSync(launchSettled = false, alreadyRequested = false))
    }

    @Test
    fun bootSync_firesOnceLaunchSettles() {
        assertTrue(shouldTriggerBootSync(launchSettled = true, alreadyRequested = false))
    }

    @Test
    fun bootSync_doesNotFireAgainOnceAlreadyRequested() {
        assertFalse(shouldTriggerBootSync(launchSettled = true, alreadyRequested = true))
    }

    @Test
    fun bootSync_mayFireAgainForNewViewModelInstanceAfterSettle() {
        // A recreated AppSyncViewModel starts with alreadyRequested = false even when
        // launchSettled is already true; the composition-lifetime flag must not block it.
        assertTrue(shouldTriggerBootSync(launchSettled = true, alreadyRequested = false))
    }

    @Test
    fun branchReconcile_doesNotRunBeforeLaunchSettles() {
        assertFalse(shouldReconcileAfterLaunchSettled(launchSettled = false))
    }

    @Test
    fun branchReconcile_runsAfterLaunchSettles() {
        assertTrue(shouldReconcileAfterLaunchSettled(launchSettled = true))
    }

    @Test
    fun searchIndexMaintenance_doesNotRunBeforeLaunchSettles() {
        assertFalse(shouldMaintainSearchIndex(launchSettled = false))
    }

    @Test
    fun searchIndexMaintenance_runsAfterLaunchSettles() {
        assertTrue(shouldMaintainSearchIndex(launchSettled = true))
    }

    private fun content() = TodayHubUiState.Content(
        hubs = emptyList(),
        activeHubId = NoteId("Today.md"),
        folderLabel = "",
        registry = NoteRegistry.fromNotes(emptyList()),
        columnHeaders = emptyList(),
        selectedWeekStem = "2026-W01",
        weekTitle = "",
        isCurrentWeek = true,
        weekRangeLabel = "",
        canGoPrev = false,
        canGoNext = false,
        progressSegments = emptyList(),
        row = null,
        rowLoading = false
    )

    @Test
    fun homePrefetch_doesNotSubmitBeforeLaunchSettles() {
        assertFalse(shouldSubmitHomePrefetch(launchSettled = false, todayHubContent = content()))
    }

    @Test
    fun homePrefetch_doesNotSubmitWithoutTodayHubContent() {
        assertFalse(shouldSubmitHomePrefetch(launchSettled = true, todayHubContent = null))
    }

    @Test
    fun homePrefetch_submitsOnceSettledWithContent() {
        assertTrue(shouldSubmitHomePrefetch(launchSettled = true, todayHubContent = content()))
    }
}
