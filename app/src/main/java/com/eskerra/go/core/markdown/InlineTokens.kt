package com.eskerra.go.core.markdown

import java.text.Normalizer

/**
 * `#tag` and `@[workspace]YYYY-MM-DD_HHMM` grammar, mirroring `markdownTags` and `actionToken` in
 * `packages/eskerra-core`.
 */
object InlineTokens {

    /** A token at `from until to`; [slug] is the tag identity or the action's workspace. */
    data class Tag(val from: Int, val to: Int, val slug: String)

    data class Action(
        val from: Int,
        val to: Int,
        val slug: String,
        val value: DateToken.DateTokenValue
    )

    private val TAG = Regex("""#(\p{L}[\p{L}\p{Nd}-]*)""")
    private val HEX_COLOR = Regex("""[0-9A-Fa-f]{3}|[0-9A-Fa-f]{6}""")
    private val ACTION = Regex(
        """@\[([\p{L}\p{Nd}](?:[\p{L}\p{Nd}-]*[\p{L}\p{Nd}])?)](\d{4}-\d{2}-\d{2}_\d{4})""" +
            """(?![\p{L}\p{Nd}~-])"""
    )
    private const val OPENING_PUNCTUATION = "([{\"'«‹„“‘"

    fun tags(text: String): List<Tag> = TAG.findAll(text).mapNotNull { match ->
        val body = match.groupValues[1]
        val from = match.range.first
        val boundary = from == 0 ||
            text[from - 1].isWhitespace() ||
            text[from - 1] in OPENING_PUNCTUATION
        val canonical = !body.endsWith('-') && "--" !in body && !HEX_COLOR.matches(body)
        if (boundary && canonical) Tag(from, match.range.last + 1, identity(body)) else null
    }.toList()

    fun identity(slug: String): String =
        Normalizer.normalize(slug, Normalizer.Form.NFKC).lowercase()

    fun actions(text: String): List<Action> = ACTION.findAll(text).mapNotNull { match ->
        val from = match.range.first
        if (from > 0 && !text[from - 1].isWhitespace()) return@mapNotNull null
        val slug = match.groupValues[1]
        if ("--" in slug) return@mapNotNull null
        val value = DateToken.parseDateToken("@${match.groupValues[2]}") ?: return@mapNotNull null
        Action(from, match.range.last + 1, slug, value)
    }.toList()
}
