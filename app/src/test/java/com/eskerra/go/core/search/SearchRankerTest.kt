package com.eskerra.go.core.search

import com.eskerra.go.core.SearchRankerTestSupport.candidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchRankerTest {

    private fun rank(candidate: SearchCandidate, query: String) =
        SearchRanker.rank(candidate, query, Fts5Query.tokenizeQuery(query))

    @Test
    fun rank_filenameBeatsFolderBeatsBody() {
        val filename = rank(candidate(filename = "Lisanne.md"), "lisanne")
        val folder = rank(candidate(folder = "Lisanne", relevance = 50f), "lisanne")
        val body = rank(candidate(body = "lisanne", relevance = 50f), "lisanne")

        assertEquals(VaultSearchBestField.TITLE, filename.bestField)
        assertEquals(VaultSearchBestField.PATH, folder.bestField)
        assertEquals(VaultSearchBestField.BODY, body.bestField)
        val ordered = listOf(body, folder, filename)
            .map(::rankedNoteToResult)
            .sortedWith(::compareVaultSearchNotes)
            .map { it.bestField }
        assertEquals(VaultSearchBestField.entries, ordered)
    }

    @Test
    fun rank_filenameCountsWhenHeadingDiffers() {
        val ranked = rank(candidate(filename = "Lisanne.md", title = "Contact"), "lisanne")

        assertEquals(VaultSearchBestField.TITLE, ranked.bestField)
        assertEquals("Contact", ranked.title)
    }

    @Test
    fun rank_headingOnlyMatchRanksAsBody() {
        val heading = rank(candidate(title = "Lisanne"), "lisanne")

        assertEquals(VaultSearchBestField.BODY, heading.bestField)
        assertEquals(5_000f, heading.score)
    }

    @Test
    fun rank_wholeWordBeatsTypoBeatsPartOfWord() {
        val exact = rank(candidate(filename = "Lisanne.md"), "lisanne")
        val typo = rank(candidate(filename = "Lisane.md"), "lisanne")
        val part = rank(candidate(filename = "Lisannedag.md"), "lisanne")

        assertTrue(exact.score > typo.score)
        assertTrue(typo.score > part.score)
    }

    @Test
    fun rank_higherRelevanceWinsWithinSameTier() {
        val better = rank(candidate(filename = "alpha note.md", relevance = 10f), "alpha")
        val worse = rank(candidate(filename = "alpha note.md", relevance = 5f), "alpha")

        assertTrue(better.score > worse.score)
    }

    @Test
    fun rank_matchCountCountsMultipleTokens() {
        val ranked = rank(candidate(title = "foo bar note", body = "foo and bar"), "foo bar")

        assertEquals(2, ranked.matchCount)
    }

    @Test
    fun rank_snippetPrefersFullQueryLine() {
        val ranked = rank(candidate(body = "intro\nalpha beta line\noutro"), "alpha beta")

        assertEquals(2, ranked.snippetLine)
        assertEquals("alpha beta line", ranked.snippetText)
    }

    @Test
    fun shortlist_keepsNameMatchWhenBodiesFillTheLimit() {
        val named = VaultNoteName(1, "z/Lisanne.md", "Lisanne.md")
        val mentions = (2L..50L).map { VaultNoteName(it, "a/$it.md", "$it.md") }
        val relevance = mentions.associate { it.rowId to 30f } + (named.rowId to 1f)

        val shortlist = SearchRanker.shortlist(
            mentions + named,
            relevance,
            "lisanne",
            listOf("lisanne"),
            limit = 10
        )

        assertEquals(10, shortlist.size)
        assertEquals(named.rowId, shortlist.first())
    }
}
