package com.eskerra.go.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.flow.Flow

/**
 * Handles one-off ViewModel events with the current composition's state. Use this instead of
 * passing a lambda into a ViewModel factory: the ViewModel keeps that lambda across an Activity
 * recreate, where it still writes to the discarded composition.
 */
@Composable
internal fun <T> CollectEvents(events: Flow<T>, onEvent: (T) -> Unit) {
    val latest by rememberUpdatedState(onEvent)
    LaunchedEffect(events) { events.collect { latest(it) } }
}
