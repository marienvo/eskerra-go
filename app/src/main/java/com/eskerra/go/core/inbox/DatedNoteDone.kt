package com.eskerra.go.core.inbox

import com.eskerra.go.core.todayhub.DatedNoteReadStatus

/**
 * Marks a dated note done from the inbox. Mirrors Studio's `markDatedNoteMarkdownDone.ts`: the
 * first H1 gets its mark, and a note without one gets `# <stem> ✅` above its body.
 */
object DatedNoteDone {

    private val setextUnderline = Regex("""(?m)^ {0,3}=+[ \t]*\r?$""")

    private const val BOM = "\uFEFF"

    /** Null when the heading cannot be changed safely. */
    fun apply(markdown: String, stem: String): String? {
        // A byte order mark stays first, and must not hide the frontmatter or the title.
        if (markdown.startsWith(BOM)) {
            return apply(markdown.removePrefix(BOM), stem)?.let {
                BOM + it
            }
        }
        DatedNoteReadStatus.setRead(markdown, read = true)?.let { return it }
        // A Setext title is left to Studio; a second title above it would be wrong.
        if (setextUnderline.containsMatchIn(markdown)) return null
        val newline = if ("\r\n" in markdown) "\r\n" else "\n"
        val heading = "# $stem \u2705"
        if (markdown.isEmpty()) return heading + newline
        val lines = markdown.split('\n')
        val bodyStart = bodyStartLine(lines)
        if (bodyStart >= lines.size) return markdown + newline + heading + newline
        val prefix = lines.take(bodyStart).joinToString("") { "$it\n" }
        val body = lines.drop(bodyStart).joinToString("\n")
        if (body.isEmpty()) return prefix + heading + newline
        return prefix + heading + newline + newline + body
    }

    /** Index of the first line after a well-formed frontmatter block, or 0. */
    private fun bodyStartLine(lines: List<String>): Int {
        val open = lines.indexOfFirst { it.isNotBlank() }
        if (open < 0 || lines[open].trim() != "---") return 0
        val close = (open + 1 until lines.size).firstOrNull { lines[it].trim() == "---" }
        return if (close == null) 0 else close + 1
    }
}
