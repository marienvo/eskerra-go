package com.eskerra.go.core.links

import com.eskerra.go.core.model.LinkPreview
import java.net.URI

/** Reads preview metadata from a page's head, as desktop's `link_rich_metadata.rs` does. */
object LinkMetadataParser {

    private const val HEAD_FALLBACK_CHARS = 80_000
    private val META = tag("meta")
    private val LINK = tag("link")
    private val TITLE = Regex("""<title[^>]*>(.*?)</title>""", OPTIONS)
    private val ATTRIBUTE =
        Regex("""([a-zA-Z_:.-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'>]+))""")
    private val ENTITY = Regex("""&(#[xX][0-9a-fA-F]+|#\d+|amp|lt|gt|quot|apos|nbsp);""")
    private val SIZE = Regex("""(\d+)x(\d+)""")

    fun parse(html: String, baseUrl: String): LinkPreview {
        val end = html.indexOf("</head>", ignoreCase = true)
        val head = if (end >= 0) html.substring(0, end) else html.take(HEAD_FALLBACK_CHARS)
        val metas = META.findAll(head).map { attributes(it.groupValues[1]) }.toList()
        val links = LINK.findAll(head).map { attributes(it.groupValues[1]) }.toList()

        fun meta(key: String, value: String): List<String> = metas
            .filter { it[key].equals(value, ignoreCase = true) }
            .mapNotNull { it["content"] }

        fun icons(vararg rels: String): List<String> = links
            .filter { link -> rels.any { link["rel"].equals(it, ignoreCase = true) } }
            .sortedByDescending { iconSize(it["sizes"]) }
            .mapNotNull { it["href"] }

        val images = meta("property", "og:image:secure_url") +
            meta("property", "og:image") +
            meta("property", "og:image:url") +
            meta("name", "twitter:image") +
            meta("name", "twitter:image:src") +
            icons("apple-touch-icon", "apple-touch-icon-precomposed") +
            icons("icon", "shortcut icon") +
            "/favicon.ico"
        val title = meta("property", "og:title").firstOrNull()
            ?: TITLE.find(head)?.let { decode(it.groupValues[1]) }
        val description = meta("property", "og:description").firstOrNull()
            ?: meta("name", "description").firstOrNull()
        val siteName = meta("property", "og:site_name").firstOrNull()
            ?: meta("name", "application-name").firstOrNull()
        return LinkPreview(
            title = clean(title),
            siteName = clean(siteName),
            description = clean(description),
            imageUrls = images.mapNotNull { absolute(baseUrl, it) }.distinct()
        )
    }

    private fun attributes(block: String): Map<String, String> = ATTRIBUTE.findAll(block)
        .associate { match ->
            val value = match.groups[2] ?: match.groups[3] ?: match.groups[4]
            match.groupValues[1].lowercase() to decode(value?.value.orEmpty())
        }

    private fun iconSize(sizes: String?): Int = when {
        sizes == null -> 0
        sizes.trim().equals("any", ignoreCase = true) -> ANY_ICON_SIZE
        else -> SIZE.findAll(sizes.lowercase())
            .mapNotNull { it.groupValues[1].toIntOrNull() }
            .maxOrNull() ?: 0
    }

    private fun decode(text: String): String = ENTITY.replace(text) { match ->
        when (val name = match.groupValues[1]) {
            "amp" -> "&"
            "lt" -> "<"
            "gt" -> ">"
            "quot" -> "\""
            "apos" -> "'"
            "nbsp" -> " "
            else -> {
                val hex = name.startsWith("#x", ignoreCase = true)
                val code = name.drop(if (hex) 2 else 1).toIntOrNull(if (hex) 16 else 10)
                code?.takeIf(Character::isValidCodePoint)
                    ?.let { String(Character.toChars(it)) } ?: match.value
            }
        }
    }

    private fun clean(text: String?): String? =
        text?.replace(Regex("""[\s ]+"""), " ")?.trim()?.ifEmpty { null }

    private fun absolute(base: String, candidate: String): String? = runCatching {
        URI(base).resolve(candidate.trim().replace(" ", "%20")).toString()
    }.getOrNull()?.takeIf { it.startsWith("http://") || it.startsWith("https://") }

    private fun tag(name: String) = Regex("""<$name\b((?:"[^"]*"|'[^']*'|[^"'>])*)>""", OPTIONS)

    private const val ANY_ICON_SIZE = 10_000
}

private val OPTIONS = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
