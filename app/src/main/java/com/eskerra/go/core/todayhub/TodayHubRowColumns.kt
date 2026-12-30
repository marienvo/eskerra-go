package com.eskerra.go.core.todayhub

/**
 * Today hub row column split/merge (spec §11.3). Mirrors
 * `packages/eskerra-core/src/noteflow/splitMergeTodayRowColumns.ts` of Studio.
 */
object TodayHubRowColumns {

    /** Canonical merge delimiter (blank line required above and below). */
    const val SECTION_DELIMITER = "\n\n::today-section::\n\n"

    /**
     * Paragraph break before the marker (`\n\n` preferred, `\n` allowed), optional horizontal
     * spaces on the marker line (`[ \t]*` only — never `\s*`), then a break after: full blank line,
     * single newline before non-newline content, or end of input. `\z` (not `$`) matches only the
     * true end of input, mirroring JavaScript's `$` without the multiline flag.
     */
    private val SPLIT_RX =
        Regex("""(?:\n\n|\n)[ \t]*::today-section::[ \t]*(?:\n\n|\n(?=[^\n])|\z)""")

    private val SECTION_MARKER_ONLY_LINE = Regex("""^\s*::today-section::\s*$""")

    /** Removes stray `::today-section::`-only lines from a column body. */
    fun stripDelimiterOnlyLines(body: String): String = body.replace("\r\n", "\n")
        .split("\n")
        .filterNot { SECTION_MARKER_ONLY_LINE.matches(it) }
        .joinToString("\n")

    private fun sanitize(chunks: List<String>): List<String> = chunks.map(::stripDelimiterOnlyLines)

    /**
     * Splits a row file body into [columnCount] segments. Single column: the whole text.
     * `columnCount > 1` with no delimiter: segment 0 holds the whole text, the rest are empty.
     * Extra delimited chunks are merged into the last column.
     */
    fun split(fullText: String, columnCount: Int): List<String> {
        require(columnCount >= 1) { "columnCount must be at least 1" }
        val normalized = fullText.replace("\r\n", "\n")
        if (columnCount == 1) {
            return sanitize(listOf(normalized))
        }
        val chunks = SPLIT_RX.split(normalized)
        if (chunks.size == 1) {
            return sanitize(listOf(chunks[0]) + List(columnCount - 1) { "" })
        }
        val head = chunks.take(columnCount - 1)
        val tail = chunks.drop(columnCount - 1).joinToString(SECTION_DELIMITER)
        return sanitize(head + tail)
    }

    fun merge(sections: List<String>): String = when {
        sections.isEmpty() -> ""
        sections.size == 1 -> sections[0]
        else -> sections.joinToString(SECTION_DELIMITER)
    }

    /**
     * How many sections [fullText] has to be edited in: one per column, and one for each section
     * beyond those, so that editing never joins sections.
     */
    fun sectionCount(fullText: String, columnCount: Int): Int =
        maxOf(columnCount, SPLIT_RX.split(fullText.replace("\r\n", "\n")).size)

    /**
     * The row as Studio stores it: lines of only spaces or tabs are empty, no blank lines at the
     * edges of a section, and the canonical delimiter. Empty when every section is blank.
     */
    fun normalizeForDisk(fullText: String, columnCount: Int): String {
        val cleaned = fullText.replace("\r\n", "\n").split("\n")
            .joinToString("\n") { line -> if (line.all { it == ' ' || it == '\t' }) "" else line }
        val sections = split(cleaned, columnCount).map { it.trim('\n') }
        return if (allBlank(sections)) "" else merge(sections)
    }

    /** [fullText] with the section at [index] replaced; [text] cannot add a section. */
    fun replaceSection(fullText: String, columnCount: Int, index: Int, text: String): String {
        val sections = split(fullText, columnCount).toMutableList()
        sections[index] = stripDelimiterOnlyLines(text)
        return merge(sections)
    }

    /** True if every section is empty or whitespace-only. */
    fun allBlank(sections: List<String>): Boolean = sections.all { it.isBlank() }
}
