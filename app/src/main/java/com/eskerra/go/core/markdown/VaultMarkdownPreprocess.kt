package com.eskerra.go.core.markdown

import com.eskerra.go.core.attachments.AttachmentPaths

/**
 * Pure preprocessing for the read-only vault markdown renderer (spec §8.1).
 *
 * Mirrors `packages/eskerra-core/src/markdown/splitYamlFrontmatter.ts` and
 * `apps/mobile/src/features/vault/markdown/vaultWikiLinkPreprocess.ts`.
 */
object VaultMarkdownPreprocess {

    /** Synthetic scheme consumed by the vault readonly markdown link rules (not a real URL). */
    const val VAULT_READONLY_WIKI_LINK_SCHEME = "eskerra-wiki:"

    private val WIKI_LINK_RE = Regex("""(!?)\[\[([^\[\]]+)\]\]""")
    private val FENCE_RE = Regex("""```[\s\S]*?```""")

    /** A code span: a backtick run up to the next run of equal length, within one paragraph. */
    private val CODE_SPAN_RE = Regex("""(?<!`)(`+)(?!`)(?:(?!\n[ \t]*\n)[\s\S])*?(?<!`)\1(?!`)""")

    const val TODAY_SECTION_MARKER = "::today-section::"

    /** Result of [splitYamlFrontmatter]. */
    data class FrontmatterSplit(
        val frontmatter: String?,
        val body: String,
        /** Normalized text before the opening `---` line (non-empty only when not the first line). */
        val leadingBeforeFrontmatter: String
    )

    /**
     * Detects a well-formed YAML frontmatter block at the start of [markdown] (after optional
     * blank lines): first non-empty line is exactly `---`, later a closing line is exactly `---`.
     * If not well-formed (including a missing closing delimiter), returns `frontmatter = null` and
     * `body` is the full normalized text unchanged.
     */
    fun splitYamlFrontmatter(markdown: String): FrontmatterSplit {
        val normalized = markdown.replace("\r\n", "\n")
        val lines = normalized.split("\n")

        var i = 0
        while (i < lines.size && lines[i].trim().isEmpty()) {
            i += 1
        }

        if (i >= lines.size || lines[i].trim() != "---") {
            return FrontmatterSplit(
                frontmatter = null,
                body = normalized,
                leadingBeforeFrontmatter = ""
            )
        }

        val openLine = i
        var off = 0
        for (j in 0 until openLine) {
            off += lines[j].length + 1
        }
        val leadingBeforeFrontmatter = normalized.substring(0, off)

        i = openLine + 1
        while (i < lines.size && lines[i].trim() != "---") {
            i += 1
        }

        if (i >= lines.size) {
            return FrontmatterSplit(
                frontmatter = null,
                body = normalized,
                leadingBeforeFrontmatter = ""
            )
        }

        val closeLine = i
        val frontmatter = lines.subList(openLine, closeLine + 1).joinToString("\n")
        val body = lines.subList(closeLine + 1, lines.size).joinToString("\n")
        return FrontmatterSplit(frontmatter, body, leadingBeforeFrontmatter)
    }

    /** Applies [transform] only to segments outside ` ``` `-fenced blocks (non-overlapping, greedy). */
    fun transformOutsideTripleBacktickFences(
        markdown: String,
        transform: (String) -> String
    ): String = transformOutsideMatches(markdown, FENCE_RE, transform)

    /** Rewrites `[[inner]]` to a markdown inline link so the parser produces a link node. */
    fun wikiLinksToSyntheticMarkdownLinks(chunk: String): String =
        WIKI_LINK_RE.replace(chunk) { match ->
            val embed = match.groupValues[1].isNotEmpty()
            val inner = match.groupValues[2]
            val label = escapeMarkdownLinkText(wikiLinkMarkdownLabel(inner))
            val target = inner.substringBefore('|').trim()
            if (embed && AttachmentPaths.hasAllowedImageExtension(target)) {
                "![$label](${embedSrc(target)})"
            } else {
                val href = VAULT_READONLY_WIKI_LINK_SCHEME + encodeUriComponent(inner.trim())
                // A note embed is not supported: keep its "!" as text instead of a broken image.
                (if (embed) "\\!" else "") + "[$label]($href)"
            }
        }

    /** The image `src` for a `![[target]]` embed, resolved by [AttachmentPaths]. */
    fun embedSrc(target: String): String = AttachmentPaths.EMBED_SCHEME + encodeUriComponent(target)

    /** Full §8.1 step 3: rewrite wiki links outside fenced blocks and code spans. */
    fun preprocessVaultReadonlyMarkdownBody(markdown: String): String =
        transformOutsideFencedBlocks(markdown) { chunk ->
            transformOutsideMatches(chunk, CODE_SPAN_RE, ::wikiLinksToSyntheticMarkdownLinks)
        }

    /** Puts each today-section marker line in its own paragraph so it renders as a divider. */
    fun isolateTodaySectionMarkers(markdown: String): String {
        if (TODAY_SECTION_MARKER !in markdown) return markdown
        return transformOutsideFencedBlocks(markdown) { chunk ->
            chunk.split("\n").joinToString("\n") { line ->
                if (line.trim() == TODAY_SECTION_MARKER) "\n$TODAY_SECTION_MARKER\n" else line
            }
        }
    }

    /** Applies [transform] to each run of lines outside backtick and tilde fences. */
    private fun transformOutsideFencedBlocks(
        markdown: String,
        transform: (String) -> String
    ): String {
        val out = mutableListOf<String>()
        val open = mutableListOf<String>()
        var fence: MarkdownFenceTracker.OpenFence? = null
        fun flush() {
            if (open.isNotEmpty()) out += transform(open.joinToString("\n"))
            open.clear()
        }
        for (line in markdown.split("\n")) {
            val current = fence
            if (current != null) {
                out += line
                if (MarkdownFenceTracker.isClosing(line, current)) fence = null
                continue
            }
            fence = MarkdownFenceTracker.parseOpening(line)
            if (fence == null) {
                open += line
            } else {
                flush()
                out += line
            }
        }
        flush()
        return out.joinToString("\n")
    }

    private fun transformOutsideMatches(
        text: String,
        keep: Regex,
        transform: (String) -> String
    ): String {
        val out = StringBuilder()
        var last = 0
        for (match in keep.findAll(text)) {
            out.append(transform(text.substring(last, match.range.first)))
            out.append(match.value)
            last = match.range.last + 1
        }
        out.append(transform(text.substring(last)))
        return out.toString()
    }

    /**
     * Removes the leading `# ` heading line that the note reader already renders as its title
     * (mirrors `MarkdownNoteScanner`'s title extraction: the first line whose trimmed form starts
     * with `# `), plus any blank lines directly following it. Returns [markdown] unchanged when no
     * such line exists, since the title then came from the filename rather than the body.
     */
    fun stripTitleHeading(markdown: String): String {
        val normalized = markdown.replace("\r\n", "\n")
        val lines = normalized.split("\n")
        val titleIndex = lines.indexOfFirst(::isTitleHeadingLine)
        if (titleIndex < 0) return markdown

        var bodyStart = titleIndex + 1
        while (bodyStart < lines.size && lines[bodyStart].isBlank()) {
            bodyStart += 1
        }
        return (lines.subList(0, titleIndex) + lines.subList(bodyStart, lines.size))
            .joinToString("\n")
    }

    private fun isTitleHeadingLine(line: String): Boolean {
        val trimmed = line.trim()
        return trimmed.startsWith(H1_LINE_PREFIX) && trimmed.length > H1_LINE_PREFIX.length
    }

    private fun wikiLinkMarkdownLabel(inner: String): String {
        val raw = inner.trim()
        val pipeAt = raw.indexOf('|')
        if (pipeAt < 0) {
            return raw
        }
        val display = raw.substring(pipeAt + 1).trim()
        return if (display.isEmpty()) raw.substring(0, pipeAt).trim() else display
    }

    private fun escapeMarkdownLinkText(text: String): String =
        text.replace("\\", "\\\\").replace("[", "\\[").replace("]", "\\]")

    /** Matches JavaScript `encodeURIComponent`: unreserved set `A-Za-z0-9-_.!~*'()` pass through. */
    private fun encodeUriComponent(value: String): String {
        val out = StringBuilder()
        for (byte in value.toByteArray(Charsets.UTF_8)) {
            val ch = byte.toInt().toChar()
            if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch in UNRESERVED) {
                out.append(ch)
            } else {
                out.append('%')
                out.append("0123456789ABCDEF"[(byte.toInt() ushr 4) and 0xF])
                out.append("0123456789ABCDEF"[byte.toInt() and 0xF])
            }
        }
        return out.toString()
    }

    private const val UNRESERVED = "-_.!~*'()"
    private const val H1_LINE_PREFIX = "# "
}
