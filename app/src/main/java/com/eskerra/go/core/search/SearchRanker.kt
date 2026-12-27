package com.eskerra.go.core.search

private const val SNIPPET_MAX_CHARS = 160
private const val BODY_RANK_MAX_CHARS = 12_000

/**
 * Orders hits as Studio does (notebox `crates/eskerra-vault-search/src/ranking.rs`): title before
 * path before body, closer words first, relevance last. Keep the weights identical to Studio's.
 *
 * As in Studio, the file name is the title that counts; a note's H1 ranks as body text.
 */
object SearchRanker {
    private const val TITLE_TIER = 10_000f
    private const val PATH_TIER = 5_000f
    private const val RELEVANCE_WEIGHT = 0.02f

    fun rank(candidate: SearchCandidate, fullQuery: String, tokens: List<String>): RankedNote {
        val qLower = fullQuery.lowercase()
        val tokensLower = tokens.map { it.lowercase() }
        val name = candidate.name
        val nameMatch = matchName(name, qLower, tokensLower)
        val tierScore = nameMatch?.tierScore ?: distanceBoost(
            minWordDistance(
                "${candidate.title}\n${candidate.body}".take(BODY_RANK_MAX_CHARS).lowercase(),
                tokensLower,
                ::maxEditDistance
            )
        )
        val snippet = firstBodySnippetLine(candidate.body, qLower, tokens)
        return RankedNote(
            uri = candidate.uri,
            relPath = name.relPath,
            title = candidate.title,
            bestField = nameMatch?.field ?: VaultSearchBestField.BODY,
            matchCount = countTokenMatches(candidate, tokensLower),
            score = tierScore + candidate.relevance * RELEVANCE_WEIGHT,
            snippetText = snippet?.second,
            snippetLine = snippet?.first
        )
    }

    /**
     * Row ids of the [limit] strongest hits, judged without reading bodies. Every name match goes
     * before every body match, so a common word in many bodies never crowds out a note's name.
     */
    fun shortlist(
        names: List<VaultNoteName>,
        relevance: Map<Long, Float>,
        fullQuery: String,
        tokens: List<String>,
        limit: Int
    ): List<Long> {
        val qLower = fullQuery.lowercase()
        val tokensLower = tokens.map { it.lowercase() }
        return names.mapNotNull { name ->
            val score = relevance[name.rowId] ?: return@mapNotNull null
            val tierScore = matchName(name, qLower, tokensLower)?.tierScore ?: 0f
            name to tierScore + score * RELEVANCE_WEIGHT
        }
            .sortedWith(
                compareByDescending<Pair<VaultNoteName, Float>> { it.second }
                    .thenBy { it.first.relPath }
            )
            .take(limit)
            .map { it.first.rowId }
    }

    /** A body line as a search snippet shows it. */
    fun snippetOf(line: String): String = line.trim().take(SNIPPET_MAX_CHARS)

    private class NameMatch(val field: VaultSearchBestField, val tierScore: Float)

    private fun matchName(
        name: VaultNoteName,
        qLower: String,
        tokensLower: List<String>
    ): NameMatch? {
        val stemL = name.stem.lowercase()
        val fileL = name.filename.lowercase()
        val relL = name.relPath.lowercase()
        fun near(text: String) = minWordDistance(text, tokensLower, ::maxNameEditDistance) != null
        fun distance(text: String) = minWordDistance(text, tokensLower, ::maxEditDistance)
        return when {
            stemL.contains(qLower) || near(stemL) -> NameMatch(
                VaultSearchBestField.TITLE,
                TITLE_TIER + distanceBoost(distance(stemL))
            )
            fileL.contains(qLower) || relL.contains(qLower) || near(fileL) || near(relL) ->
                NameMatch(
                    VaultSearchBestField.PATH,
                    PATH_TIER + distanceBoost(
                        listOfNotNull(distance(fileL), distance(relL), distance(stemL)).minOrNull()
                    )
                )
            else -> null
        }
    }

    private fun distanceBoost(distance: Int?): Float = when (distance) {
        0 -> 5_000f
        1 -> 3_200f
        2 -> 1_400f
        else -> 0f
    }

    private fun countTokenMatches(candidate: SearchCandidate, tokensLower: List<String>): Int {
        val texts = listOf(
            candidate.title,
            candidate.name.relPath,
            candidate.body
        ).map { it.lowercase() }
        return tokensLower
            .count { token -> token.length >= 2 && texts.any { it.contains(token) } }
            .coerceAtLeast(1)
    }

    private fun firstBodySnippetLine(
        body: String,
        fullLower: String,
        tokens: List<String>
    ): Pair<Int, String>? {
        var lineNumber = 0
        for (line in body.lineSequence()) {
            lineNumber++
            val lowered = line.lowercase()
            if (fullLower.isNotEmpty() && lowered.contains(fullLower)) {
                return lineNumber to snippetOf(line)
            }
            for (token in tokens) {
                if (token.length >= 3 && lowered.contains(token.lowercase())) {
                    return lineNumber to snippetOf(line)
                }
            }
        }
        return null
    }
}
