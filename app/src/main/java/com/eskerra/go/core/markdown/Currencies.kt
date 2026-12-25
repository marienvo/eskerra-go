package com.eskerra.go.core.markdown

import java.util.Locale

/** The currency catalog of `packages/eskerra-core/src/money/currencyCatalog.ts`. */
object Currencies {

    val DECIMALS: Map<String, Int> = listOf(
        "EUR", "USD", "GBP", "JPY", "CHF", "CAD", "AUD", "CNY", "SEK", "NOK", "DKK", "PLN", "CZK",
        "NZD", "BRL", "INR", "KRW", "SGD", "HKD"
    ).associateWith { if (it == "JPY" || it == "KRW") 0 else 2 }

    private val SYMBOLS = mapOf(
        "€" to "EUR", "£" to "GBP", "₹" to "INR", "Rs" to "INR", "Rs." to "INR", "₩" to "KRW",
        "zł" to "PLN", "Kč" to "CZK", "R$" to "BRL", "CA$" to "CAD", "C$" to "CAD",
        "AU$" to "AUD", "A$" to "AUD", "NZ$" to "NZD", "S$" to "SGD", "HK$" to "HKD",
        "US$" to "USD", "Fr." to "CHF", "Fr" to "CHF", "fr." to "CHF", "fr" to "CHF",
        "元" to "CNY"
    )

    private val REGIONS = mapOf(
        "US" to "USD", "GB" to "GBP", "JP" to "JPY", "CH" to "CHF", "LI" to "CHF", "CA" to "CAD",
        "AU" to "AUD", "CN" to "CNY", "SE" to "SEK", "NO" to "NOK", "DK" to "DKK", "PL" to "PLN",
        "CZ" to "CZK", "NZ" to "NZD", "BR" to "BRL", "IN" to "INR", "KR" to "KRW", "SG" to "SGD",
        "HK" to "HKD"
    )

    private val EUROZONE = setOf(
        "AT", "BE", "CY", "EE", "FI", "FR", "DE", "GR", "IE", "IT", "LV", "LT", "LU", "MT",
        "NL", "PT", "SK", "SI", "ES", "HR", "ME", "XK", "AD", "MC", "SM", "VA"
    )

    fun defaultsFor(locale: Locale): List<String> = listOf(
        REGIONS[locale.country] ?: when {
            locale.country in EUROZONE -> "EUR"
            locale.language == "en" -> "USD"
            locale.language == "ja" -> "JPY"
            locale.language == "zh" -> "CNY"
            else -> "EUR"
        }
    )

    /** The enabled currency a symbol or ISO code stands for, or `null`. */
    fun resolve(symbolOrCode: String, enabled: List<String>, locale: Locale): String? {
        val upper = symbolOrCode.uppercase(Locale.ROOT)
        if (upper in DECIMALS) return upper.takeIf { it in enabled }
        val shared = when (symbolOrCode) {
            "$" -> listOf("USD", "CAD", "AUD", "NZD", "SGD", "HKD")
            "kr" -> listOf("SEK", "NOK", "DKK")
            "¥" -> listOf("JPY", "CNY")
            else -> return SYMBOLS[symbolOrCode]?.takeIf { it in enabled }
        }
        val candidates = shared.filter { it in enabled }
        val regional = REGIONS[locale.country]
        return candidates.firstOrNull { it == regional } ?: candidates.firstOrNull()
    }
}
