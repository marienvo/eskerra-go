package com.eskerra.go.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos

@Composable
internal fun NotificationOpenEffect(
    state: NotificationOpenState,
    launchSettled: Boolean,
    navigate: (String) -> Unit
) {
    val request = state.request
    LaunchedEffect(request, launchSettled) {
        // The first screen must be up before a notification can leave it.
        val destination = request.destination(launchSettled) ?: return@LaunchedEffect
        withFrameNanos { }
        navigate(destination)
        state.markHandled(request.requestId)
    }
}
