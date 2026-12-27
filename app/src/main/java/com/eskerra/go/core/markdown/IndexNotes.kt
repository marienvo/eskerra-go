package com.eskerra.go.core.markdown

/**
 * Notes with `layout: Visual index` or `layout: Descriptive index` in their frontmatter show each
 * top-level `- [[link]]` line as a card, as desktop's `indexCardCodemirror.ts` does.
 */
object IndexNotes {

    enum class Layout { VISUAL, DESCRIPTIVE }

    /** A run of ordinary markdown, or one line that becomes a card. */
    sealed interface Part {
        data class Text(val markdown: String) : Part

        data class Card(val inner: String, val line: String, val blankLineBefore: Boolean = false) :
            Part
    }

    private val LAYOUT_LINE =
        Regex("""^layout:\s*["']?(Visual|Descriptive) index["']?\s*$""", RegexOption.MULTILINE)
    private val CARD_LINE = Regex("""^[-*+]\s+\[\[([^\[\]]+)]]\s*$""")

    fun layoutOf(frontmatter: String?): Layout? =
        frontmatter?.let(LAYOUT_LINE::find)?.let { Layout.valueOf(it.groupValues[1].uppercase()) }

    /** Lines inside fences, or with indented content below them, stay ordinary markdown. */
    fun split(body: String): List<Part> {
        val lines = body.split("\n")
        val parts = mutableListOf<Part>()
        val text = mutableListOf<String>()
        var fence: MarkdownFenceTracker.OpenFence? = null
        fun flush() {
            if (text.any { it.isNotBlank() }) parts += Part.Text(text.joinToString("\n"))
            text.clear()
        }
        lines.forEachIndexed { index, line ->
            val open = fence
            if (open != null) {
                if (MarkdownFenceTracker.isClosing(line, open)) fence = null
                text += line
                return@forEachIndexed
            }
            fence = MarkdownFenceTracker.parseOpening(line)
            val inner = CARD_LINE.find(line)?.groupValues?.get(1)
            val next = lines.drop(index + 1).firstOrNull { it.isNotBlank() }
            val hasChildren = next?.firstOrNull()?.isWhitespace() == true
            if (inner.isNullOrBlank() || hasChildren) {
                text += line
            } else {
                flush()
                val blankBefore = index > 0 && lines[index - 1].isBlank()
                parts += Part.Card(inner, line, blankBefore)
            }
        }
        flush()
        return parts
    }
}
