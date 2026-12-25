package com.eskerra.go.feature.todayhub

import com.eskerra.go.core.markdown.PreparedMarkdown
import com.eskerra.go.core.markdown.SeamlessBlock
import com.eskerra.go.core.markdown.SeamlessBlocks
import com.eskerra.go.core.todayhub.TodayHubRow

/**
 * A hub text, parsed and cut into blocks before it is published. The screen therefore never
 * depends on what the shared parse cache still holds, and paints complete in its first frame.
 *
 * Equality is by [source]: parsing the same text again yields other objects but the same picture,
 * and must not publish a new state.
 */
class HubMarkdown private constructor(val source: String, val blocks: List<SeamlessBlock>) {
    override fun equals(other: Any?): Boolean = other is HubMarkdown && other.source == source

    override fun hashCode(): Int = source.hashCode()

    override fun toString(): String = "HubMarkdown(${source.length} chars, ${blocks.size} blocks)"

    companion object {
        val EMPTY = HubMarkdown("", emptyList())

        suspend fun of(source: String, parse: suspend (String) -> PreparedMarkdown): HubMarkdown =
            if (source.isBlank()) {
                EMPTY
            } else {
                HubMarkdown(source, SeamlessBlocks.split(parse(source)))
            }
    }
}

/** A week row with its columns ready to paint. */
internal data class PreparedRow(val row: TodayHubRow, val columns: List<HubMarkdown>) {
    companion object {
        suspend fun of(row: TodayHubRow, parse: suspend (String) -> PreparedMarkdown) =
            PreparedRow(row, row.columns.map { HubMarkdown.of(it, parse) })
    }
}
