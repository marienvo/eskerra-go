package com.eskerra.go.core.search

import kotlin.math.abs

/** Studio's `FUZZY_MIN_QUERY_CHARS`: shorter tokens only match exactly. */
internal const val VAULT_SEARCH_FUZZY_MIN_TOKEN_CHARS = 3

private const val LONG_TOKEN_CHARS = 9
private val whitespace = Regex("\\s+")

internal fun maxEditDistance(tokenLength: Int): Int = when {
    tokenLength <= 2 -> 0
    tokenLength <= 5 -> 1
    else -> 2
}

/** Names allow fewer typos than bodies, so `lisane` finds `Lisanne` and not `Lisa`. */
internal fun maxNameEditDistance(tokenLength: Int): Int = if (tokenLength >= LONG_TOKEN_CHARS) {
    maxEditDistance(tokenLength)
} else {
    maxEditDistance(tokenLength).coerceAtMost(1)
}

/**
 * Edit distance between [a] and [b], or null above [maxDistance]. With [transpositions], swapping
 * two neighbouring characters counts as one edit.
 */
internal fun boundedEditDistance(
    a: String,
    b: String,
    maxDistance: Int,
    transpositions: Boolean = false
): Int? {
    if (a == b) return 0
    if (maxDistance == 0 || abs(a.length - b.length) > maxDistance) return null
    var beforePrevious = IntArray(b.length + 1)
    var previous = IntArray(b.length + 1) { it }
    var current = IntArray(b.length + 1)
    for (i in 1..a.length) {
        current[0] = i
        for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            var best = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
            if (transpositions && i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                best = minOf(best, beforePrevious[j - 2] + 1)
            }
            current[j] = best
        }
        val recycled = beforePrevious
        beforePrevious = previous
        previous = current
        current = recycled
    }
    return previous[b.length].takeIf { it <= maxDistance }
}

/** Smallest distance from any token to any whitespace-separated word, or null without a match. */
internal fun minWordDistance(
    textLower: String,
    tokensLower: List<String>,
    maxDistance: (tokenLength: Int) -> Int
): Int? {
    val tokens = tokensLower.filter { it.length >= VAULT_SEARCH_FUZZY_MIN_TOKEN_CHARS }
    if (tokens.isEmpty()) return null
    var best: Int? = null
    for (raw in textLower.splitToSequence(whitespace)) {
        val word = raw.trim { !it.isLetterOrDigit() }
        if (word.isEmpty()) continue
        for (token in tokens) {
            val distance = boundedEditDistance(word, token, maxDistance(token.length)) ?: continue
            if (distance == 0) return 0
            best = minOf(best ?: distance, distance)
        }
    }
    return best
}
