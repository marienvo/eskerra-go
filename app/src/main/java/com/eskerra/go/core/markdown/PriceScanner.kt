package com.eskerra.go.core.markdown

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/**
 * Finds prices such as `€12,50`, `99 EUR` or `$100 x 3` and totals them, mirroring
 * `packages/eskerra-core/src/money` (spec: notebox `specs/features/price-stickers.md`).
 */
class PriceScanner(private val locale: Locale, enabledCurrencies: List<String> = emptyList()) {

    /** A price at `from until to`; [subtotal] includes its multiplier. */
    data class Price(val from: Int, val to: Int, val currency: String, val subtotal: BigDecimal)

    private val enabled = enabledCurrencies.ifEmpty { Currencies.defaultsFor(locale) }
    private val symbols = DecimalFormatSymbols.getInstance(locale)
    private val decimal = Regex.escape(symbols.monetaryDecimalSeparator.toString())
    private val group = symbols.groupingSeparator.let {
        if (it.isWhitespace() || it == ' ' || it == ' ') SPACES else Regex.escape("$it")
    }

    /** Grouped or plain digits with an optional fraction, as this locale writes them. */
    private val amount = """(?:\d{1,3}(?:$group\d{3})+(?!\d)|\d+)(?:$decimal\d+)?"""

    private val prefix = Regex("""(?<![\p{L}\p{N}_])($PREFIX_SYMBOLS)$SPACES*($amount)""")
    private val suffix = Regex("""(?<![\p{L}\p{N}_])($amount)$SPACES*($SUFFIX_SYMBOLS)""")
    private val multiplier = Regex("""$SPACES*[*x×]$SPACES*($amount)""")
    private val operator = Regex("""$SPACES*[*x×]""")

    fun scan(text: String): List<Price> {
        val found = mutableListOf<Price>()
        var cursor = 0
        while (cursor < text.length) {
            val before = prefix.find(text, cursor)
            val after = suffix.find(text, cursor)
            val match = listOfNotNull(before, after).minByOrNull { it.range.first } ?: break
            val isPrefix = match === before
            val price = price(
                text,
                match,
                symbol = match.groupValues[if (isPrefix) 1 else 2],
                digits = match.groupValues[if (isPrefix) 2 else 1]
            )
            if (price == null) {
                cursor = match.range.first + 1
            } else {
                found += price
                cursor = price.to
            }
        }
        return found
    }

    private fun price(text: String, match: MatchResult, symbol: String, digits: String): Price? {
        val currency = Currencies.resolve(symbol, enabled, locale) ?: return null
        var end = match.range.last + 1
        var quantity = BigDecimal.ONE
        if (operator.matchesAt(text, end)) {
            val times = multiplier.matchAt(text, end) ?: return null
            quantity = number(times.groupValues[1])
            end = times.range.last + 1
            if (quantity.signum() <= 0 || operator.matchesAt(text, end)) return null
        }
        if (end < text.length && text[end].isLetterOrDigit()) return null
        val scale = Currencies.DECIMALS.getValue(currency)
        val subtotal = number(digits).multiply(quantity).setScale(scale, RoundingMode.HALF_UP)
        return Price(match.range.first, end, currency, subtotal)
    }

    private fun number(digits: String): BigDecimal = digits
        .replace(Regex(group), "")
        .replace(symbols.monetaryDecimalSeparator, '.')
        .toBigDecimal()

    /** The sum per currency, in order of first appearance: `€ 25,00 · US$ 10,00`. */
    fun formatTotal(prices: List<Price>): String {
        val totals = LinkedHashMap<String, BigDecimal>()
        prices.forEach { totals.merge(it.currency, it.subtotal, BigDecimal::add) }
        if (totals.isEmpty()) totals[enabled.first()] = BigDecimal.ZERO
        return totals.entries.joinToString(" · ") { (code, sum) ->
            NumberFormat.getCurrencyInstance(locale).run {
                currency = Currency.getInstance(code)
                minimumFractionDigits = Currencies.DECIMALS.getValue(code)
                maximumFractionDigits = Currencies.DECIMALS.getValue(code)
                format(sum)
            }
        }
    }

    private companion object {
        const val SPACES = "[ \\t\\u00a0\\u202f]"
        private val CODES = Currencies.DECIMALS.keys.joinToString("|")
        private val SHARED = """CA\$|AU\$|NZ\$|US\$|HK\$|S\$|R\$|Fr\.|Fr|fr\.|fr|""" +
            """zł|Kč|Rs\.|Rs|元|€|\$|£|¥|₹|₩"""
        val PREFIX_SYMBOLS = """$SHARED|(?:$CODES)(?![\p{L}\p{N}_])"""
        val SUFFIX_SYMBOLS = """(?:$SHARED|kr|$CODES)(?![\p{L}_])"""
    }
}
