package com.eskerra.go.ui.markdown

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import com.eskerra.go.core.markdown.DateToken
import com.eskerra.go.core.markdown.InlineTokens
import com.eskerra.go.core.markdown.ListTotal
import com.eskerra.go.core.markdown.PriceScanner
import com.eskerra.go.core.model.MarkdownRenderSettings
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.Locale
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode

/**
 * Turns the tokens in one rendered text block into pills: date and action tokens, `#tags`, price
 * stickers and `$total()`. Runs over the finished text because a token can span several parser
 * nodes. Code spans are left alone.
 */
internal class TokenDecorator(
    private val settings: MarkdownRenderSettings,
    private val now: LocalDateTime
) {

    private val scanner = PriceScanner(
        settings.locale.takeIf { it.isNotEmpty() }?.let(Locale::forLanguageTag)
            ?: Locale.getDefault(),
        settings.priceCurrencies
    )

    /** `from until to` becomes [label]; a `null` label only styles the existing text. */
    private data class Mark(val from: Int, val to: Int, val label: String?, val style: SpanStyle)

    fun decorate(
        text: AnnotatedString,
        content: String,
        node: ASTNode,
        codeStyles: Set<SpanStyle>
    ): AnnotatedString {
        val code = text.spanStyles.filter { it.item in codeStyles }
        val struck = text.spanStyles.filter {
            it.item.textDecoration == TextDecoration.LineThrough
        }
        val candidates = dateMarks(text.text) { at -> struck.any { at in it.start until it.end } } +
            actionMarks(text.text) { at -> struck.any { at in it.start until it.end } } +
            tagMarks(text) +
            totalMarks(text.text, content, node) +
            priceMarks(text.text, node)

        val marks = mutableListOf<Mark>()
        candidates.forEach { mark ->
            val inCode = code.any { mark.from < it.end && it.start < mark.to }
            val overlaps = marks.any { mark.from < it.to && it.from < mark.to }
            if (!inCode && !overlaps) marks += mark
        }
        return if (marks.isEmpty()) text else rebuild(text, marks.sortedBy { it.from })
    }

    private fun rebuild(text: AnnotatedString, marks: List<Mark>): AnnotatedString {
        val out = AnnotatedString.Builder()
        var cursor = 0
        for (mark in marks) {
            out.append(text.subSequence(cursor, mark.from))
            out.withStyle(mark.style) {
                if (mark.label == null) {
                    append(text.subSequence(mark.from, mark.to))
                } else {
                    append(mark.label)
                }
            }
            cursor = mark.to
        }
        out.append(text.subSequence(cursor, text.length))
        return out.toAnnotatedString()
    }

    private fun dateMarks(text: String, isStruck: (Int) -> Boolean): List<Mark> =
        DateToken.collectTokenSpansInLine(text).map { span ->
            val from = span.tokenStartInLine
            val value = span.value.copy(struck = span.value.struck || isStruck(from + 1))
            pill(
                from,
                from + span.token.length,
                DateToken.formatDateTokenPretty(value, now),
                DateToken.pillTone(value, now)
            )
        }

    private fun actionMarks(text: String, isStruck: (Int) -> Boolean): List<Mark> =
        InlineTokens.actions(text).map { action ->
            val done = isStruck(action.from + 1)
            val emoji = if (done) "✔️" else "📌"
            pill(
                action.from,
                action.to,
                "$emoji ${action.slug} · ${actionDate(action.value)}",
                if (done) DateToken.PillTone.COMPLETED else DateToken.PillTone.NEUTRAL
            )
        }

    /** Like a reminder pill, but also relative for the recent past. */
    private fun actionDate(value: DateToken.DateTokenValue): String {
        val date = LocalDate.of(value.year, value.month, value.day)
        return when (val days = ChronoUnit.DAYS.between(date, now.toLocalDate())) {
            1L -> "Yesterday"
            in 2L..13L -> "$days days ago"
            else -> DateToken.formatDateTokenPretty(value.copy(hour = null, minute = null), now)
        }
    }

    private fun pill(from: Int, to: Int, label: String, tone: DateToken.PillTone): Mark {
        val colors = VaultMarkdownTokens.pillColors(tone)
        val style = SpanStyle(background = colors.background, color = colors.foreground)
        return Mark(from, to, " $label ", style)
    }

    private fun tagMarks(text: AnnotatedString): List<Mark> = InlineTokens.tags(text.text)
        .filter { !text.hasLinkAnnotations(it.from, it.to) }
        .map { tag ->
            val definition = settings.tags[tag.slug]
            val label = definition?.displayName
                ?: tag.slug.replace('-', ' ').replaceFirstChar { it.uppercase() }
            val color = VaultMarkdownTokens.tagColor(definition?.color)
            val style = SpanStyle(color = color, background = color.copy(alpha = TAG_FILL))
            Mark(tag.from, tag.to, " $label ", style)
        }

    private fun priceMarks(text: String, node: ASTNode): List<Mark> {
        if (!settings.priceStickers || !node.isInListItem()) return emptyList()
        val style = SpanStyle(background = VaultMarkdownTokens.CodeBorder, color = PRICE_COLOR)
        return scanner.scan(text).map { Mark(it.from, it.to, null, style) }
    }

    private fun totalMarks(text: String, content: String, node: ASTNode): List<Mark> {
        if (!settings.priceStickers) return emptyList()
        val at = text.indexOf(ListTotal.TOKEN)
        if (at < 0) return emptyList()
        val source = content.indexOf(ListTotal.TOKEN, node.startOffset)
        val prices = ListTotal.pricesAbove(content, node, source, scanner)
        val style = SpanStyle(
            background = VaultMarkdownTokens.CodeBorder,
            color = PRICE_COLOR,
            fontWeight = FontWeight.Bold
        )
        val label = " ${scanner.formatTotal(prices)} "
        return listOf(Mark(at, at + ListTotal.TOKEN.length, label, style))
    }

    private fun ASTNode.isInListItem(): Boolean =
        generateSequence(this) { it.parent }.any { it.type == MarkdownElementTypes.LIST_ITEM }

    private companion object {
        const val TAG_FILL = 0.16f
        val PRICE_COLOR = Color(0xFFF2D750)
    }
}
