package com.eskerra.go.ui.selection

import androidx.compose.ui.text.AnnotatedString
import com.eskerra.go.core.markdown.ShortUrl

private const val BLOCK_TAG = "eskerra.block"
private const val LIST_BLOCK = "list"
private const val TEXT_BLOCK = "text"

/** Marks a shortened URL with the whole one, which a copy of it gives back. */
internal const val SELECTION_URL_TAG = "eskerra.url"

/** Stands in the text for an inline image. */
private const val OBJECT_PLACEHOLDER = "\uFFFD"

/** A bullet or number as the list renderer draws it: a text of its own. */
private val LIST_MARKER = Regex("""\s*([•◦▪]|\d+[.)])\s*""")

/** Marks a whole rendered text as one block, so a selection across blocks keeps them apart. */
internal fun AnnotatedString.asSelectionBlock(inList: Boolean = false): AnnotatedString =
    AnnotatedString.Builder(this).apply {
        addStringAnnotation(BLOCK_TAG, if (inList) LIST_BLOCK else TEXT_BLOCK, 0, length)
    }.toAnnotatedString()

/**
 * The text of a selection. Compose joins the selected pieces of different texts without anything
 * in between; this puts the lines back: one between list items, a blank one elsewhere.
 * A shortened URL that is selected in full is given whole.
 */
internal fun selectedPlainText(selected: AnnotatedString): String {
    val blocks = selected.getStringAnnotations(BLOCK_TAG, 0, selected.length)
        .filter { it.start < it.end }
        .sortedBy { it.start }
    val pieces = mutableListOf<Pair<String, Boolean>>()
    var cursor = 0

    fun add(text: String, inList: Boolean) {
        val clean = text.replace(OBJECT_PLACEHOLDER, "").trim('\n').trimEnd()
        if (clean.isNotBlank()) pieces += clean to inList
    }

    fun addUnmarked(until: Int) {
        val text = selected.textWithWholeUrls(cursor, until)
        if (!LIST_MARKER.matches(text)) add(text, inList = false)
    }

    blocks.forEach { block ->
        if (block.start > cursor) addUnmarked(block.start)
        add(selected.textWithWholeUrls(block.start, block.end), block.item == LIST_BLOCK)
        cursor = block.end
    }
    if (cursor < selected.length) addUnmarked(selected.length)

    return buildString {
        pieces.forEachIndexed { index, (text, inList) ->
            if (index > 0) append(if (inList && pieces[index - 1].second) "\n" else "\n\n")
            append(text)
        }
    }
}

private fun AnnotatedString.textWithWholeUrls(from: Int, to: Int): String = buildString {
    var cursor = from
    getStringAnnotations(SELECTION_URL_TAG, from, to)
        .filter { it.start >= from && it.end <= to }
        // A selection can cut a label in two; that part stays as it reads on screen.
        .filter { text.substring(it.start, it.end) == ShortUrl.of(it.item) }
        .sortedBy { it.start }
        .forEach { url ->
            append(text, cursor, url.start)
            append(url.item)
            cursor = url.end
        }
    append(text, cursor, to)
}
