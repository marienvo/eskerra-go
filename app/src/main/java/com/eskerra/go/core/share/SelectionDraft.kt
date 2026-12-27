package com.eskerra.go.core.share

/** Compose-pill text for a piece of text the user selected in the app. */
object SelectionDraft {

    /**
     * Line 1 of the selection becomes line 1 of the draft, so the note's title and filename. A line
     * that cannot be a title (too long, or a bare URL) leaves the title line empty with the caret
     * on it, as a share does. Null when nothing but whitespace was selected.
     */
    fun build(selected: String): ShareDraft? {
        val body = BuildShareDraft.capBody(selected.replace("\r\n", "\n").trim())
        if (body.isEmpty()) return null
        val title = body.substringBefore('\n').trimEnd()
        val usable = title.length <= ShareTitleText.MAX_TITLE_LENGTH &&
            !SharedUrl.looksLikeUrl(title)
        return if (usable) ShareDraft(body, title.length) else ShareDraft("\n\n$body", 0)
    }
}
