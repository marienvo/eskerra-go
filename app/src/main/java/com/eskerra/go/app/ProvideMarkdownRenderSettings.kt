package com.eskerra.go.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.eskerra.go.core.model.MarkdownRenderSettings
import com.eskerra.go.core.model.WorkspaceConfig
import com.eskerra.go.core.repository.MarkdownRenderSettingsRepository
import com.eskerra.go.data.workspace.WorkspacePaths
import com.eskerra.go.ui.markdown.LocalMarkdownRenderSettings
import java.io.File
import kotlinx.coroutines.launch

/** Reads the vault's display settings off the startup path, and again on each resume. */
@Composable
internal fun ProvideMarkdownRenderSettings(
    repository: MarkdownRenderSettingsRepository,
    config: WorkspaceConfig,
    filesDir: File,
    content: @Composable () -> Unit
) {
    var settings by remember { mutableStateOf(MarkdownRenderSettings()) }
    val scope = rememberCoroutineScope()
    LifecycleResumeEffect(config, repository) {
        val job = scope.launch {
            WorkspacePaths.resolve(filesDir, config.relativePath).getOrNull()?.let {
                settings = repository.load(it)
            }
        }
        onPauseOrDispose { job.cancel() }
    }
    CompositionLocalProvider(LocalMarkdownRenderSettings provides settings, content = content)
}
