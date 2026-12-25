package com.eskerra.go.ui.markdown

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import com.eskerra.go.core.markdown.ParagraphLines
import com.eskerra.go.core.model.MarkdownRenderSettings
import java.net.URI
import org.intellij.markdown.ast.ASTNode

/** A paragraph; a line that is only a URL becomes a preview card when previews are on. */
@Composable
internal fun EskerraParagraph(
    content: String,
    node: ASTNode,
    style: TextStyle,
    decorator: TokenDecorator,
    settings: MarkdownRenderSettings
) {
    val repository = LocalLinkPreviewRepository.current
    val parts = if (repository != null && settings.linkPreviewsEnabled) {
        ParagraphLines.split(content, node) { !isBlocked(it, settings) }
    } else {
        null
    }
    if (repository == null || parts == null) {
        EskerraText(content, node, style, decorator)
        return
    }
    Column {
        parts.forEach { part ->
            when (part) {
                is ParagraphLines.Part.Text ->
                    EskerraText(content, node, style, decorator, textNode = part.node)
                is ParagraphLines.Part.Link -> LinkPreviewCard(part.url, repository)
            }
        }
    }
}

private fun isBlocked(url: String, settings: MarkdownRenderSettings): Boolean {
    val blocked = settings.linkPreviewBlockedDomains
    return "*" in blocked || runCatching { URI(url).host }.getOrNull() in blocked
}
