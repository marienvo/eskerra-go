package com.eskerra.go.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner

/** Runs [onLeft] when the app as a whole is left or loses focus. */
@Composable
internal fun AppLeftEffect(key: Any, onLeft: () -> Unit) {
    DisposableEffect(key) {
        val observer = LifecycleEventObserver { _, event ->
            if (shouldFlushOnLifecycleEvent(event)) onLeft()
        }
        ProcessLifecycleOwner.get().lifecycle.addObserver(observer)
        onDispose { ProcessLifecycleOwner.get().lifecycle.removeObserver(observer) }
    }
}
