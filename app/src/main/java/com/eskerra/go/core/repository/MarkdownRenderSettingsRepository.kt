package com.eskerra.go.core.repository

import com.eskerra.go.core.model.MarkdownRenderSettings
import java.io.File

interface MarkdownRenderSettingsRepository {
    suspend fun load(workspaceRoot: File): MarkdownRenderSettings
}
