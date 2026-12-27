package com.eskerra.go.app

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/** Pull to sync, with the indicator below the floating chrome. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShellPullToRefresh(
    isSyncing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val state = rememberPullToRefreshState()
    val chrome = LocalShellChromeInsets.current
    PullToRefreshBox(
        isRefreshing = isSyncing,
        onRefresh = onRefresh,
        state = state,
        modifier = modifier.fillMaxSize(),
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = state,
                isRefreshing = isSyncing,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = chrome.top)
            )
        },
        content = content
    )
}
