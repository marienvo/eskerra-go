package com.eskerra.go.app

import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.data.workspace.WorkspacePaths
import com.eskerra.go.feature.todayhub.TodayHubUiState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLaunchSettledTest {

    private val config = WorkspaceConfig(
        name = "My Notes",
        relativePath = WorkspacePaths.DEFAULT_RELATIVE_PATH,
        remoteUri = null,
        branch = "master",
        setupCompletedAtEpochMs = 1_700_000_000_000L
    )

    @Test
    fun notSettled_whileGateLoading() {
        assertFalse(
            isLaunchSettled(AppGateState.Loading, startSurfaceReady = false, todayHubUiState = null)
        )
    }

    @Test
    fun settled_forNeedsSetup_withoutInbox() {
        assertTrue(
            isLaunchSettled(
                AppGateState.NeedsSetup(recoveryMessage = null),
                startSurfaceReady = false,
                todayHubUiState = null
            )
        )
    }

    @Test
    fun notSettled_whenReadyAndFirstScreenNotReady() {
        assertFalse(
            isLaunchSettled(
                AppGateState.Ready(config),
                startSurfaceReady = false,
                todayHubUiState = TodayHubUiState.Empty
            )
        )
    }

    @Test
    fun notSettled_whenReadyAndTodayHubLoading() {
        assertFalse(
            isLaunchSettled(
                AppGateState.Ready(config),
                startSurfaceReady = true,
                todayHubUiState = TodayHubUiState.Loading
            )
        )
    }

    @Test
    fun notSettled_whenReadyAndTodayHubNull() {
        assertFalse(
            isLaunchSettled(
                AppGateState.Ready(config),
                startSurfaceReady = true,
                todayHubUiState = null
            )
        )
    }

    @Test
    fun settled_whenReadyAndBothEmpty() {
        assertTrue(
            isLaunchSettled(
                AppGateState.Ready(config),
                startSurfaceReady = true,
                todayHubUiState = TodayHubUiState.Empty
            )
        )
    }

    @Test
    fun routesWithoutContentToAwaitAreReadyOnComposition() {
        assertTrue(isReadyOnComposition(AppRoute.SYNC))
        assertTrue(isReadyOnComposition(AppRoute.NOTIFICATION_LIST))
        assertFalse(isReadyOnComposition(AppRoute.INBOX))
        assertFalse(isReadyOnComposition(AppRoute.NOTE_PATTERN))
        assertFalse(isReadyOnComposition(AppRoute.EDITOR_PATTERN))
        assertFalse(isReadyOnComposition(null))
    }

    @Test
    fun settled_whenReadyAndTodayHubError() {
        assertTrue(
            isLaunchSettled(
                AppGateState.Ready(config),
                startSurfaceReady = true,
                todayHubUiState = TodayHubUiState.Error("vault scan failed")
            )
        )
    }
}
