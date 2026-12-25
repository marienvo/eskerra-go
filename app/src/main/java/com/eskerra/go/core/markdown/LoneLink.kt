package com.eskerra.go.core.markdown

/** A line that holds only a bare URL, as desktop's `parseLoneLinkLine.ts` recognises it. */
object LoneLink {

    private val URL = Regex("""https?://\S+""")
    private val DOTTED = Regex("""^https?://\S+\.\S""")
    private const val TRAILING_PUNCTUATION = "),.;!?"

    /** The URL when [text] is nothing but one; list markers are already outside [text]. */
    fun urlOf(text: String): String? {
        val trimmed = text.trim()
        if (!URL.matches(trimmed)) return null
        return trimmed.trimEnd { it in TRAILING_PUNCTUATION }
            .takeIf { DOTTED.containsMatchIn(it) }
    }
}
