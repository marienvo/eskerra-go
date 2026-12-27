package com.eskerra.go.core.todayhub

import com.eskerra.go.core.inbox.NoteTokens
import com.eskerra.go.core.markdown.CalloutHeader
import com.eskerra.go.core.markdown.PreparedSegment
import com.eskerra.go.core.markdown.SeamlessBlock
import com.eskerra.go.core.markdown.VaultMarkdownPreprocess
import com.eskerra.go.core.search.SearchRanker
import com.mikepenz.markdown.model.State

/** The line of a week that whoever opened it was after. */
sealed interface WeekLineAnchor {
    /** A search snippet. */
    data class Text(val snippet: String) : WeekLineAnchor

    /** The anchor of an action or reminder token; see [NoteTokens]. */
    data class Token(val hash: String) : WeekLineAnchor
}

/** Finds the text block of a week column that shows an anchored line. */
object WeekLineLocator {

    data class Column(val source: String, val blocks: List<SeamlessBlock>)

    data class Location(val column: Int, val block: Int)

    private val QUOTE_MARKERS = Regex("""^(?:\s*>)+""")

    /** Null when no column holds the line any more. */
    fun locate(columns: List<Column>, anchor: WeekLineAnchor): Location? {
        columns.forEachIndexed { index, column ->
            val lines = column.source.split('\n')
            val target = lineIndex(column.source, lines, anchor) ?: return@forEachIndexed
            val block = blockOf(column.blocks, lines, target) ?: return@forEachIndexed
            return Location(index, block)
        }
        return null
    }

    private fun lineIndex(source: String, lines: List<String>, anchor: WeekLineAnchor): Int? =
        when (anchor) {
            is WeekLineAnchor.Text -> lines.indexOfFirst {
                SearchRanker.snippetOf(it) == anchor.snippet
            }.takeIf { it >= 0 }
            is WeekLineAnchor.Token -> NoteTokens.scan(source)
                .firstOrNull { it.anchor == anchor.hash }
                ?.let { token -> source.take(token.position).count { it == '\n' } }
        }

    /** Equal lines are told apart by their order, which blocks and source share. */
    private fun blockOf(blocks: List<SeamlessBlock>, lines: List<String>, target: Int): Int? {
        val header = CalloutHeader.matchCalloutHeader(lines[target])
        if (header != null) {
            return blocks.indexOfFirst {
                val callout = it.segment as? PreparedSegment.Callout
                callout != null && (header.title.isEmpty() || callout.title == header.title)
            }.takeIf { it >= 0 }
        }
        val wanted = shown(lines[target])
        if (wanted.isEmpty()) return null
        var before = lines.take(target).count { shown(it) == wanted }
        blocks.forEachIndexed { index, block ->
            val matches = textOf(block).split('\n').count { normalize(it) == wanted }
            if (before < matches) return index
            before -= matches
        }
        return null
    }

    /** A source line the way the parsed blocks hold it. */
    private fun shown(line: String): String =
        normalize(VaultMarkdownPreprocess.preprocessVaultReadonlyMarkdownBody(line))

    private fun normalize(line: String): String = line.replace(QUOTE_MARKERS, "").trim()

    private fun textOf(block: SeamlessBlock): String = when (val segment = block.segment) {
        is PreparedSegment.Markdown -> textOf(segment.state)
        is PreparedSegment.Callout -> segment.body?.let(::textOf).orEmpty()
        is PreparedSegment.IndexCard -> textOf(segment.fallback)
    }

    private fun textOf(state: State): String {
        val success = state as? State.Success ?: return ""
        val nodes = success.node.children
        if (nodes.isEmpty()) return ""
        return success.content.substring(nodes.first().startOffset, nodes.last().endOffset)
    }
}
