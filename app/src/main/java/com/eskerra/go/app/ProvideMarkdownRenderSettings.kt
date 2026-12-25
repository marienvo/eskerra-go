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
import com.eskerra.go.core.repository.LinkPreviewRepository
import com.eskerra.go.core.repository.MarkdownRenderSettingsRepository
import com.eskerra.go.data.notes.FileNoteCardSource
import com.eskerra.go.data.workspace.WorkspacePaths
import com.eskerra.go.ui.markdown.LocalLinkPreviewRepository
import com.eskerra.go.ui.markdown.LocalMarkdownRenderSettings
import com.eskerra.go.ui.markdown.LocalNoteCardSource
import java.io.File
import kotlinx.coroutines.launch

/** Reads the vault's display settings off the startup path, and again on each resume. */
@Composable
internal fun ProvideMarkdownRenderSettings(
    repository: MarkdownRenderSettingsRepository,
    config: WorkspaceConfig,
    filesDir: File,
    linkPreviews: LinkPreviewRepository?,
    content: @Composable () -> Unit
) {
    var loaded by remember(config) { mutableStateOf<MarkdownRenderSettings?>(null) }
    val scope = rememberCoroutineScope()
    LifecycleResumeEffect(config, repository) {
        val job = scope.launch {
            WorkspacePaths.resolve(filesDir, config.relativePath).getOrNull()?.let {
                loaded = repository.load(it)
            }
        }
        onPauseOrDispose { job.cancel() }
    }
    val cards = remember(config, filesDir) { FileNoteCardSource(config, filesDir) }
    CompositionLocalProvider(
        LocalMarkdownRenderSettings provides (loaded ?: MarkdownRenderSettings()),
        // Held back until the settings are read, so a disabled vault never fetches anything.
        LocalLinkPreviewRepository provides linkPreviews.takeIf { loaded != null },
        LocalNoteCardSource provides cards,
        content = content
    )
}
