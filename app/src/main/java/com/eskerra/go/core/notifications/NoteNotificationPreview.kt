package com.eskerra.go.core.notifications

import com.eskerra.go.core.markdown.MarkdownFenceTracker
import com.eskerra.go.core.markdown.VaultMarkdownPreprocess

internal object NoteNotificationPreview {
    private val thematicBreak = Regex("""^(?:-(?:\s*-){2,}|\*(?:\s*\*){2,}|_(?:\s*_){2,})$""")
    private const val MAX_LINES = 4
    private const val MAX_CHARACTERS = 500

    fun fromMarkdown(markdown: String): String? {
        val normalized = markdown.removePrefix("\uFEFF")
        val body = VaultMarkdownPreprocess.splitYamlFrontmatter(normalized).body
        var fence: MarkdownFenceTracker.OpenFence? = null
        val lines = body.lineSequence().mapNotNull { line ->
            val open = fence
            if (open != null) {
                if (MarkdownFenceTracker.isClosing(line, open)) fence = null
                return@mapNotNull null
            }
            fence = MarkdownFenceTracker.parseOpening(line)
            if (fence != null || thematicBreak.matches(line.trim())) return@mapNotNull null
            stripNotificationLineMarkers(line).takeIf(String::isNotBlank)
        }
        return limited(lines).takeIf(String::isNotEmpty)
    }

    fun limit(text: String): String = limited(
        text.lineSequence().map(String::trim).filter(String::isNotEmpty)
    )

    private fun limited(lines: Sequence<String>): String = abbreviate(
        lines.take(MAX_LINES).joinToString("\n"),
        MAX_CHARACTERS
    )

    fun abbreviate(text: String, maxCharacters: Int): String {
        if (text.codePointCount(0, text.length) <= maxCharacters) return text
        val end = text.offsetByCodePoints(0, maxCharacters - 1)
        return text.substring(0, end).trimEnd() + "…"
    }
}
