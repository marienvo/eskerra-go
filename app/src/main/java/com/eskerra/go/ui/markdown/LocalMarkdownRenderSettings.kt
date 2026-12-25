package com.eskerra.go.ui.markdown

import androidx.compose.runtime.compositionLocalOf
import com.eskerra.go.core.model.MarkdownRenderSettings

/** Provided by the app layer; previews and tests render with the desktop defaults. */
val LocalMarkdownRenderSettings = compositionLocalOf { MarkdownRenderSettings() }
