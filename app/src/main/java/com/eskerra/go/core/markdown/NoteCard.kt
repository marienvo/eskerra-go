package com.eskerra.go.core.markdown

import com.eskerra.go.core.attachments.AttachmentPaths

/**
 * What an index card shows of a note: a port of `deriveInboxNoteCard` in
 * `packages/eskerra-core`. Display only.
 */
data class NoteCard(val title: String?, val description: String, val imageSrc: String?) {

    companion object {
        private const val MAX_CHARS = 600

        private val H1 = Regex("""^#\s+(.+?)(?:\s+#+)?\s*$""")
        private val HEADING = Regex("""^ {0,3}#{1,6}\s+.*""")
        private val BREAK_OR_FENCE = Regex("""^(?:-{3,}|\*{3,}|_{3,}|(?:```|~~~).*)$""")
        private val LONE_IMAGE = Regex("""^(?:!\[\[[^\[\]]+]]|!\[[^\]]*]\([^)]+\))$""")
        private val IMAGE =
            Regex("""!\[\[([^\[\]]+)]]|!\[[^\]]*]\(\s*<?([^)>\s]+)>?(?:\s+"[^"]*")?\s*\)""")
        private val LEADING_MARKERS = listOf(
            Regex("""^ {0,3}"""),
            Regex("""^#{1,6}\s+"""),
            Regex("""^>\s?"""),
            Regex("""^\d+[.)]\s+"""),
            Regex("""^[-*+]\s+"""),
            Regex("""^\[[ xX]]\s+""")
        )
        private val INLINE_SYNTAX = listOf(
            Regex("""!?\[([^\]]*)]\([^)]*\)"""),
            Regex("""\*\*([^*]+)\*\*"""),
            Regex("""__([^_]+)__"""),
            Regex("""~~([^~]+)~~"""),
            Regex("""==([^=]+)=="""),
            Regex("""`([^`]+)`""")
        )

        fun derive(markdown: String): NoteCard {
            val lines = VaultMarkdownPreprocess.splitYamlFrontmatter(markdown).body.split("\n")
            val prose = outsideFences(lines)
            val h1 = prose.indexOfFirst { it != null && H1.matches(it) }
            return NoteCard(
                title = prose.getOrNull(h1)?.let { H1.find(it)?.groupValues?.get(1) },
                description = firstParagraph(prose.drop(h1 + 1)),
                imageSrc = prose.firstNotNullOfOrNull { it?.let(::image) }
            )
        }

        /** Fence markers and fenced lines become `null`. */
        private fun outsideFences(lines: List<String>): List<String?> {
            var fence: MarkdownFenceTracker.OpenFence? = null
            return lines.map { line ->
                val open = fence
                if (open != null) {
                    if (MarkdownFenceTracker.isClosing(line, open)) fence = null
                    null
                } else {
                    fence = MarkdownFenceTracker.parseOpening(line)
                    line.takeIf { fence == null }
                }
            }
        }

        private fun image(line: String): String? = IMAGE.findAll(line).firstNotNullOfOrNull {
            val embed = it.groupValues[1].substringBefore('|').trim()
            val src = it.groupValues[2]
            when {
                AttachmentPaths.hasAllowedImageExtension(embed) ->
                    VaultMarkdownPreprocess.embedSrc(embed)
                src.startsWith("http://") || src.startsWith("https://") -> src
                AttachmentPaths.hasAllowedImageExtension(src) -> src
                else -> null
            }
        }

        private fun isSkipped(line: String?): Boolean {
            val trimmed = line?.trim() ?: return true
            return trimmed.isEmpty() ||
                BREAK_OR_FENCE.matches(trimmed) ||
                LONE_IMAGE.matches(trimmed)
        }

        private fun firstParagraph(lines: List<String?>): String {
            val paragraph = lines.dropWhile(::isSkipped)
            val kept = paragraph.takeWhile { !isSkipped(it) }.filterNotNull()
                .filterIndexed { index, line -> index == 0 || !HEADING.matches(line) }
            var text = kept.joinToString(" ") { line ->
                LEADING_MARKERS.fold(line) { rest, marker -> marker.replaceFirst(rest, "") }
            }.replace("[[", "").replace("]]", "")
            INLINE_SYNTAX.forEach { syntax -> text = syntax.replace(text) { it.groupValues[1] } }
            return text.replace(Regex("""\s+"""), " ").trim().take(MAX_CHARS)
        }
    }
}
