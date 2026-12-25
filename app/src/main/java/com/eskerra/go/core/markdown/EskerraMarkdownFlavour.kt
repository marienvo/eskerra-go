package com.eskerra.go.core.markdown

import org.intellij.markdown.IElementType
import org.intellij.markdown.MarkdownElementType
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import org.intellij.markdown.flavours.gfm.StrikeThroughDelimiterParser
import org.intellij.markdown.flavours.gfm.lexer._GFMLexer
import org.intellij.markdown.lexer.GeneratedLexer
import org.intellij.markdown.lexer.MarkdownLexer
import org.intellij.markdown.parser.sequentialparsers.DelimiterParser
import org.intellij.markdown.parser.sequentialparsers.EmphasisLikeParser
import org.intellij.markdown.parser.sequentialparsers.SequentialParser
import org.intellij.markdown.parser.sequentialparsers.SequentialParserManager
import org.intellij.markdown.parser.sequentialparsers.TokensCache
import org.intellij.markdown.parser.sequentialparsers.impl.AutolinkParser
import org.intellij.markdown.parser.sequentialparsers.impl.BacktickParser
import org.intellij.markdown.parser.sequentialparsers.impl.EmphStrongDelimiterParser
import org.intellij.markdown.parser.sequentialparsers.impl.ImageParser
import org.intellij.markdown.parser.sequentialparsers.impl.InlineLinkParser
import org.intellij.markdown.parser.sequentialparsers.impl.ReferenceLinkParser

/** AST types for the Eskerra inline extensions (`==highlight==`, `%%muted%%`). */
object EskerraElementTypes {
    val HIGHLIGHT: IElementType = MarkdownElementType("EQUAL_HIGHLIGHT")
    val MUTED: IElementType = MarkdownElementType("PERCENT_MUTED")
    val HIGHLIGHT_MARK: IElementType = MarkdownElementType("EQUAL_MARK", true)
    val MUTED_MARK: IElementType = MarkdownElementType("PERCENT_MARK", true)
}

/**
 * GFM plus the desktop editor's `==…==` and `%%…%%` spans, parsed with the same flanking rules as
 * emphasis so they never match inside code. Math is left out: desktop has none, and the renderer
 * drops the nodes, which silently ate text such as `$5 and $6`.
 */
class EskerraFlavourDescriptor : GFMFlavourDescriptor() {
    override fun createInlinesLexer(): MarkdownLexer = MarkdownLexer(EskerraLexer(_GFMLexer()))

    override val sequentialParserManager = object : SequentialParserManager() {
        override fun getParserSequence(): List<SequentialParser> = listOf(
            AutolinkParser(listOf(MarkdownTokenTypes.AUTOLINK, GFMTokenTypes.GFM_AUTOLINK)),
            BacktickParser(),
            ImageParser(),
            InlineLinkParser(),
            ReferenceLinkParser(),
            EmphasisLikeParser(
                EmphStrongDelimiterParser(),
                StrikeThroughDelimiterParser(),
                PairedMarkParser(
                    '=',
                    EskerraElementTypes.HIGHLIGHT_MARK,
                    EskerraElementTypes.HIGHLIGHT
                ),
                PairedMarkParser('%', EskerraElementTypes.MUTED_MARK, EskerraElementTypes.MUTED)
            )
        )
    }
}

/**
 * The stock lexer buries `=` and `%` inside text tokens; this splits every run of exactly two into
 * one mark token per character, and turns `$` back into text.
 */
private class EskerraLexer(private val delegate: GeneratedLexer) : GeneratedLexer {
    private var buffer: CharSequence = ""
    private var bufferEnd = 0
    private var pendingFrom = 0
    private var pendingTo = 0

    override var tokenStart = 0
        private set
    override var tokenEnd = 0
        private set
    override val state: Int get() = delegate.state

    override fun reset(buffer: CharSequence, start: Int, end: Int, initialState: Int) {
        this.buffer = buffer
        bufferEnd = end
        pendingFrom = start
        pendingTo = start
        tokenStart = start
        tokenEnd = start
        delegate.reset(buffer, start, end, initialState)
    }

    override fun advance(): IElementType? {
        if (pendingFrom >= pendingTo) {
            val type = delegate.advance() ?: return null
            if (type != MarkdownTokenTypes.TEXT) {
                tokenStart = delegate.tokenStart
                tokenEnd = delegate.tokenEnd
                return if (type == GFMTokenTypes.DOLLAR) MarkdownTokenTypes.TEXT else type
            }
            pendingFrom = delegate.tokenStart
            pendingTo = delegate.tokenEnd
        }
        tokenStart = pendingFrom
        val mark = markAt(tokenStart)
        var end = tokenStart + 1
        if (mark == null) {
            while (end < pendingTo && markAt(end) == null) end++
        }
        tokenEnd = end
        pendingFrom = end
        return mark ?: MarkdownTokenTypes.TEXT
    }

    private fun markAt(index: Int): IElementType? {
        val char = buffer[index]
        val type = when (char) {
            '=' -> EskerraElementTypes.HIGHLIGHT_MARK
            '%' -> EskerraElementTypes.MUTED_MARK
            else -> return null
        }
        var from = index
        while (from > 0 && buffer[from - 1] == char) from--
        var to = index + 1
        while (to < bufferEnd && buffer[to] == char) to++
        val escaped = from > 0 && buffer[from - 1] == '\\'
        return type.takeIf { to - from == 2 && !escaped }
    }
}

/** Pairs two-character delimiters; the shape follows the library's strikethrough parser. */
private class PairedMarkParser(
    private val marker: Char,
    private val markType: IElementType,
    private val nodeType: IElementType
) : DelimiterParser() {
    override fun scan(
        tokens: TokensCache,
        iterator: TokensCache.Iterator,
        delimiters: MutableList<Info>
    ): Int {
        if (iterator.type != markType || iterator.rawLookup(1) != markType) return 0
        val right = iterator.advance()
        val (canOpen, canClose) = canOpenClose(tokens, iterator, right, canSplitText = true)
        for (index in 0 until 2) {
            delimiters.add(
                Info(markType, iterator.index + index, 0, canOpen, canClose, marker)
            )
        }
        return 2
    }

    override fun process(
        tokens: TokensCache,
        iterator: TokensCache.Iterator,
        delimiters: MutableList<Info>,
        result: SequentialParser.ParsingResultBuilder
    ) {
        var skipNext = false
        for (index in delimiters.indices.reversed()) {
            if (skipNext) {
                skipNext = false
                continue
            }
            val opener = delimiters[index]
            if (opener.tokenType != markType || opener.closerIndex == -1) continue
            skipNext = EmphStrongDelimiterParser.areAdjacentSameMarkers(
                delimiters,
                index,
                opener.closerIndex
            )
            if (skipNext) {
                val closer = delimiters[opener.closerIndex]
                result.withNode(
                    SequentialParser.Node(opener.position - 1..closer.position + 2, nodeType)
                )
            }
        }
    }
}
