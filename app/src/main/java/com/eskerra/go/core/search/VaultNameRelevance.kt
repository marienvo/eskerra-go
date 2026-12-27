package com.eskerra.go.core.search

import kotlin.math.ln

/** The names a note can be found by, without its body. */
data class VaultNoteName(val rowId: Long, val relPath: String, val filename: String) {
    /** Studio's note title: the file name without its extension. */
    val stem: String get() = filename.substringBeforeLast('.')
}

/**
 * Relevance of a query for note names, as Studio's Tantivy query scores them: BM25 per field plus
 * a fixed boost for each field holding a word close to a query token.
 *
 * SQLite's own `bm25()` normalizes by the length of the whole row, so a long note named exactly
 * like the query would lose to a short note that merely mentions it in its name.
 */
object VaultNameRelevance {
    private const val K1 = 1.2
    private const val B = 0.75

    private class Field(val fuzzyBoost: Float, val text: (VaultNoteName) -> String)

    private val fields = listOf(
        Field(fuzzyBoost = 5f) { it.stem },
        Field(fuzzyBoost = 4f) { it.filename },
        Field(fuzzyBoost = 3.5f) { it.relPath }
    )

    /** Relevance by row id; notes whose names do not match are absent. */
    fun score(names: List<VaultNoteName>, tokens: List<String>): Map<Long, Float> {
        val tokensLower = tokens.map { it.lowercase() }
        val phrases = tokensLower.map(::terms).filter { it.isNotEmpty() }
        val scores = HashMap<Long, Float>()
        for (field in fields) {
            val fieldTerms = names.map { terms(field.text(it).lowercase()) }
            val averageLength =
                fieldTerms.sumOf { it.size }.toDouble() / names.size.coerceAtLeast(1)
            fun add(index: Int, value: Float) {
                scores.merge(names[index].rowId, value, Float::plus)
            }
            for (phrase in phrases) {
                val counts = fieldTerms.map { countPhrase(it, phrase) }
                val matching = counts.count { it > 0 }
                val idf = ln(1 + (names.size - matching + 0.5) / (matching + 0.5))
                counts.forEachIndexed { index, count ->
                    if (count > 0) {
                        val length = fieldTerms[index].size / averageLength
                        val frequency = count * (K1 + 1) / (count + K1 * (1 - B + B * length))
                        add(index, (idf * frequency).toFloat())
                    }
                }
            }
            for (token in tokensLower) {
                if (token.length < VAULT_SEARCH_FUZZY_MIN_TOKEN_CHARS) continue
                val maxDistance = maxNameEditDistance(token.length)
                fieldTerms.forEachIndexed { index, terms ->
                    val close = terms.any {
                        boundedEditDistance(it, token, maxDistance, transpositions = true) != null
                    }
                    if (close) add(index, field.fuzzyBoost)
                }
            }
        }
        return scores
    }

    private fun terms(textLower: String): List<String> {
        val out = mutableListOf<String>()
        var start = -1
        for (index in 0..textLower.length) {
            val inTerm = index < textLower.length && textLower[index].isLetterOrDigit()
            if (inTerm && start < 0) start = index
            if (!inTerm && start >= 0) {
                out += textLower.substring(start, index)
                start = -1
            }
        }
        return out
    }

    private fun countPhrase(terms: List<String>, phrase: List<String>): Int =
        (0..terms.size - phrase.size).count { start ->
            phrase.indices.all { terms[start + it] == phrase[it] }
        }
}
