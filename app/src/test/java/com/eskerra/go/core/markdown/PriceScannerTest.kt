package com.eskerra.go.core.markdown

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class PriceScannerTest {

    private val dutch = PriceScanner(Locale.forLanguageTag("nl-NL"), listOf("EUR", "USD"))

    private fun subtotals(text: String, scanner: PriceScanner = dutch) =
        scanner.scan(text).map { "${it.currency} ${it.subtotal.toPlainString()}" }

    @Test
    fun findsPrefixAndSuffixPrices() {
        assertEquals(listOf("EUR 12.50"), subtotals("kaas €12,50."))
        assertEquals(listOf("EUR 1234.56"), subtotals("1.234,56 €"))
        assertEquals(listOf("EUR 99.00", "USD 5.00"), subtotals("99 EUR en \$ 5"))
    }

    @Test
    fun appliesAMultiplier() {
        assertEquals(listOf("EUR 300.00"), subtotals("€100 * 3"))
        assertEquals(listOf("EUR 250.00"), subtotals("100 EUR × 2,5"))
    }

    @Test
    fun rejectsUnitsWordsAndIdentifiers() {
        listOf("100 km", "€100abc", "MEUR 5", "5 euros", "\$total()", "€", "£5", "€10*").forEach {
            assertEquals(it, emptyList<String>(), subtotals(it))
        }
    }

    @Test
    fun followsTheLocalesSeparators() {
        val american = PriceScanner(Locale.US)

        assertEquals(listOf("USD 1234.56"), subtotals("\$1,234.56", american))
    }
}
