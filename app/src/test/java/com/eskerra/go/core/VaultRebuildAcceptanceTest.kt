package com.eskerra.go.core

import com.eskerra.go.core.search.SearchCandidate
import com.eskerra.go.core.search.SearchRanker
import com.eskerra.go.core.search.VaultNoteName
import com.eskerra.go.core.search.VaultSearchBestField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Automated coverage for spec §15 scenarios that map to pure core behavior.
 * UI/render/image paths remain manual or covered in feature-specific tests.
 */
class VaultRebuildAcceptanceTest {

    @Test
    fun search_titleMatchRanksAboveBodyOnly() {
        val titleHit = SearchRanker.rank(
            SearchRankerTestSupport.candidate(filename = "Alpha Note.md"),
            "alpha",
            listOf("alpha")
        )
        val bodyOnly = SearchRanker.rank(
            SearchRankerTestSupport.candidate(body = "alpha appears here"),
            "alpha",
            listOf("alpha")
        )
        assertTrue(titleHit.score > bodyOnly.score)
        assertEquals(VaultSearchBestField.TITLE, titleHit.bestField)
    }

    @Test
    fun search_partialFilenameCountsAsTitleMatch() {
        val ranked = SearchRanker.rank(
            SearchRankerTestSupport.candidate(filename = "projectplan.md", title = "Plan"),
            "proj",
            listOf("proj")
        )
        assertEquals(VaultSearchBestField.TITLE, ranked.bestField)
    }
}

/** Shared fixtures for acceptance tests without duplicating SearchRankerTest helpers. */
internal object SearchRankerTestSupport {
    fun candidate(
        filename: String = "u.md",
        folder: String = "Inbox",
        title: String = "Heading",
        body: String = "",
        relevance: Float = 0f
    ): SearchCandidate {
        val path = "$folder/$filename"
        return SearchCandidate(path, VaultNoteName(1, path, filename), title, body, relevance)
    }
}
