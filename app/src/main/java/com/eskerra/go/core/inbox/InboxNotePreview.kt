package com.eskerra.go.core.inbox

import com.eskerra.go.core.markdown.VaultMarkdownPreprocess

/** Display-only title and snippet of a note. Mirrors Studio's `inboxNotePreview.ts`. */
object InboxNotePreview {

    data class Preview(val title: String?, val snippet: String)

    private const val MAX_SNIPPET = 240
    private const val SCAN_LINES = 60
    private const val SCAN_CHARS = 4000

    private val markerLine = Regex("""^(?:-{3,}|\*{3,}|_{3,})$|^(?:```|~~~)""")
    private val leadingMarkers = listOf(
        "^ {0,3}",
        """^#{1,6}\s+""",
        """^>\s?""",
        """^\d+[.)]\s+""",
        """^[-*+]\s+""",
        """^\[[ xX]]\s+"""
    ).map(::Regex)
    private val inlineSyntax = listOf(
        """!\[([^\]]*)]\([^)]*\)""",
        """\[([^\]]*)]\([^)]*\)""",
        """\*\*([^*]+)\*\*""",
        """__([^_]+)__""",
        """~~([^~]+)~~""",
        """`([^`]+)`"""
    ).map(::Regex)
    private val closingHashes = Regex("""\s+#+\s*$""")
    private val whitespace = Regex("""[\s\p{Z}]+""")

    fun derive(markdown: String): Preview {
        val normalized = markdown.removePrefix("\uFEFF").replace("\r\n", "\n")
        val lines = VaultMarkdownPreprocess.splitYamlFrontmatter(normalized).body
            .split('\n')
            .take(SCAN_LINES)
            .joinToString("\n")
            .take(SCAN_CHARS)
            .split('\n')
        val h1 = lines.indexOfFirst { line ->
            val trimmed = line.trim()
            trimmed.startsWith("#") && !trimmed.startsWith("##") && trimmed.drop(1).isNotBlank()
        }
        if (h1 < 0) return Preview(null, snippet(lines))
        val title = lines[h1].trim().drop(1).trimStart().replace(closingHashes, "")
        return Preview(title.ifEmpty { null }, snippet(lines.drop(h1 + 1)))
    }

    private fun snippet(lines: List<String>): String {
        var text = lines
            .filterNot { markerLine.containsMatchIn(it.trim()) }
            .joinToString(" ") { line ->
                leadingMarkers.fold(line) { rest, marker -> marker.replaceFirst(rest, "") }
            }
            .replace("[[", "")
            .replace("]]", "")
        for (syntax in inlineSyntax) {
            text = syntax.replace(text) { it.groupValues[1] }
        }
        return text.replace(whitespace, " ").trim().take(MAX_SNIPPET)
    }
}
