package com.eskerra.go.data.vault

import com.eskerra.go.core.model.MarkdownRenderSettings
import com.eskerra.go.core.repository.MarkdownRenderSettingsRepository
import com.eskerra.go.core.vault.MarkdownRenderSettingsCodec
import com.eskerra.go.core.vault.VaultLayout
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Reads the shared settings file without the migrations and writes of the settings screen. */
class FileMarkdownRenderSettingsRepository(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : MarkdownRenderSettingsRepository {

    override suspend fun load(workspaceRoot: File): MarkdownRenderSettings =
        withContext(ioDispatcher) {
            val file = File(
                File(workspaceRoot, VaultLayout.ESKERRA_DIR),
                VaultLayout.SHARED_SETTINGS_FILE
            )
            runCatching { file.takeIf { it.isFile }?.readText() }.getOrNull()
                ?.let(MarkdownRenderSettingsCodec::parse)
                ?: MarkdownRenderSettings()
        }
}
