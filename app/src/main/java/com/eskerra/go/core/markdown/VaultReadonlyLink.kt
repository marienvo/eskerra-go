package com.eskerra.go.core.markdown

import com.eskerra.go.core.model.AmbiguousWikiLink
import com.eskerra.go.core.model.MissingWikiLink
import com.eskerra.go.core.model.MissingWikiLinkReason
import com.eskerra.go.core.model.NoteId
import com.eskerra.go.core.model.NoteRegistry
import com.eskerra.go.core.model.ResolvedWikiLink
import com.eskerra.go.core.wikilink.WikiLinkParser
import com.eskerra.go.core.wikilink.WikiLinkResolver
import java.net.URLDecoder

/**
 * Pure classification of vault readonly markdown links into tone (spec §8.3) and tap target.
 *
 * Mirrors the link-colour decision in
 * `apps/mobile/src/features/vault/markdown/vaultReadonlyMarkdownRules.tsx`. Relative `.md` href
 * resolution (`./`, `../`, vault-root rules) is deferred to Phase 4; here a non-wiki, non-external
 * href is treated optimistically while the index is not ready and muted once it is.
 */
object VaultReadonlyLink {

    /** Vault markdown index readiness for wiki / relative link resolution. */
    enum class IndexStatus { LOADING, READY, ERROR }

    /** Link colour bucket (spec §8.3). */
    enum class LinkTone { INTERNAL, EXTERNAL, MUTED }

    /** What a tapped link resolves to. */
    sealed interface LinkTarget {
        data class Internal(val noteId: NoteId) : LinkTarget

        data class External(val url: String) : LinkTarget

        data class Ambiguous(val candidates: List<NoteId>, val inner: String) : LinkTarget

        /** A link to a note that does not exist yet; [title] is what the new note is called. */
        data class Missing(val title: String) : LinkTarget

        data object Unresolved : LinkTarget
    }

    /** Decodes a synthetic `eskerra-wiki:` href back to its inner `[[...]]` text, or null. */
    fun decodeWikiHref(href: String): String? {
        if (!href.startsWith(VaultMarkdownPreprocess.VAULT_READONLY_WIKI_LINK_SCHEME)) {
            return null
        }
        val raw = href.substring(VaultMarkdownPreprocess.VAULT_READONLY_WIKI_LINK_SCHEME.length)
        return try {
            URLDecoder.decode(raw, Charsets.UTF_8.name())
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /** True for browser-openable schemes (http, https, mailto). */
    fun isExternalHref(href: String): Boolean {
        val lower = href.trim().lowercase()
        return lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            lower.startsWith("mailto:")
    }

    /** Resolves a decoded wiki inner (`target` or `target|alias`) against the registry. */
    fun resolveWikiInner(inner: String, registry: NoteRegistry) =
        WikiLinkParser.parse("[[$inner]]").firstOrNull()?.let {
            WikiLinkResolver.resolve(it, registry)
        }

    /**
     * Colour bucket for a link href under the current index [status] (spec §8.3).
     *
     * When [sourceNoteId] is provided, relative `.md` hrefs are resolved against the source note
     * via [VaultLink] (Phase 4). Pass `null` for contexts where relative link resolution is not
     * available (e.g. inbox detail renderer).
     */
    fun toneFor(
        href: String,
        registry: NoteRegistry,
        status: IndexStatus,
        sourceNoteId: NoteId? = null
    ): LinkTone {
        val inner = decodeWikiHref(href)
        if (inner != null) {
            if (isExternalHref(inner)) return LinkTone.EXTERNAL
            return when (resolveWikiInner(inner, registry)) {
                is ResolvedWikiLink, is AmbiguousWikiLink -> LinkTone.INTERNAL
                else -> if (status != IndexStatus.READY) LinkTone.INTERNAL else LinkTone.MUTED
            }
        }
        if (isExternalHref(href)) return LinkTone.EXTERNAL
        if (sourceNoteId != null &&
            VaultLink.resolveVaultRelativeMarkdownHref(
                sourceNoteId,
                href,
                registry
            ) != null
        ) {
            return LinkTone.INTERNAL
        }
        return if (status != IndexStatus.READY) LinkTone.INTERNAL else LinkTone.MUTED
    }

    /**
     * Resolves a tapped link href to a navigation target.
     *
     * When [sourceNoteId] is provided, relative `.md` hrefs are resolved against the source note
     * via [VaultLink].
     */
    fun targetFor(href: String, registry: NoteRegistry, sourceNoteId: NoteId? = null): LinkTarget {
        val inner = decodeWikiHref(href)
        if (inner != null) {
            if (isExternalHref(inner)) return LinkTarget.External(inner.trim())
            return when (val res = resolveWikiInner(inner, registry)) {
                is ResolvedWikiLink -> LinkTarget.Internal(res.note.id)
                is AmbiguousWikiLink ->
                    LinkTarget.Ambiguous(res.candidates.map { it.id }, inner)
                is MissingWikiLink ->
                    if (res.reason == MissingWikiLinkReason.NoMatch) {
                        missing(res.link.target)
                    } else {
                        LinkTarget.Unresolved
                    }
                null -> LinkTarget.Unresolved
            }
        }
        if (isExternalHref(href)) return LinkTarget.External(href.trim())
        if (sourceNoteId != null) {
            val relTarget = VaultLink.resolveVaultRelativeMarkdownHref(sourceNoteId, href, registry)
            if (relTarget != null) return LinkTarget.Internal(relTarget)
        }
        val path = VaultLink.stripMarkdownLinkHrefToPathPart(href)
        if (path.endsWith(".md", ignoreCase = true) && !VaultLink.isExternalMarkdownHref(path)) {
            return missing(decodePath(path))
        }
        return LinkTarget.Unresolved
    }

    /** The new note lands in the inbox, so only the last path segment names it. */
    private fun missing(target: String): LinkTarget {
        val name = target.replace('\\', '/').trimEnd('/').substringAfterLast('/')
        val title = name.replace(MARKDOWN_EXTENSION, "").trim()
        return if (title.isEmpty()) LinkTarget.Unresolved else LinkTarget.Missing(title)
    }

    /** Percent-decodes a path, in which "+" is a literal plus. */
    private fun decodePath(path: String): String = try {
        URLDecoder.decode(path.replace("+", "%2B"), Charsets.UTF_8.name())
    } catch (_: IllegalArgumentException) {
        path
    }

    private val MARKDOWN_EXTENSION = Regex("""\.(md|markdown)$""", RegexOption.IGNORE_CASE)
}
