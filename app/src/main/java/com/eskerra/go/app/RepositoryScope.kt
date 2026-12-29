package com.eskerra.go.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * The ViewModels of [App], one store per repository. Their keys do not name the repository, so in
 * one store those of two repositories would be taken for each other.
 */
internal class RepositoryViewModelStores : ViewModel() {
    private class Owner : ViewModelStoreOwner {
        override val viewModelStore = ViewModelStore()
    }

    private val owners = mutableMapOf<String, Owner>()

    fun ownerOf(relativePath: String): ViewModelStoreOwner = owners.getOrPut(relativePath, ::Owner)

    /** Ends everything that still runs for another repository. */
    fun keepOnly(relativePath: String) {
        (owners.keys - relativePath).forEach { owners.remove(it)?.viewModelStore?.clear() }
    }

    override fun onCleared() {
        owners.values.forEach { it.viewModelStore.clear() }
        owners.clear()
    }
}

/** Everything in [content] is about one repository, and starts over for another. */
@Composable
internal fun RepositoryScope(relativePath: String, content: @Composable () -> Unit) {
    val stores: RepositoryViewModelStores = viewModel { RepositoryViewModelStores() }
    key(relativePath) {
        // Runs after the previous content has left the composition.
        DisposableEffect(Unit) {
            stores.keepOnly(relativePath)
            onDispose { }
        }
        CompositionLocalProvider(
            LocalViewModelStoreOwner provides stores.ownerOf(relativePath),
            content = content
        )
    }
}
