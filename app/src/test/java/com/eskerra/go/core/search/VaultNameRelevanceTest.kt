package com.eskerra.go.core.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultNameRelevanceTest {

    private val lisanne = name(1, "People/Lisanne.md")
    private val family = name(2, "People/Familie Lisanne.md")
    private val lisa = name(3, "People/Call Lisa.md")
    private val other = name(4, "People/Agenda.md")
    private val names = listOf(lisanne, family, lisa, other)

    private fun name(rowId: Long, path: String) =
        VaultNoteName(rowId, path, path.substringAfterLast('/'))

    private fun score(vararg tokens: String) = VaultNameRelevance.score(names, tokens.toList())

    @Test
    fun exactNameBeatsLongerNameWithTheSameWord() {
        val scores = score("lisanne")

        assertTrue(scores.getValue(lisanne.rowId) > scores.getValue(family.rowId))
    }

    @Test
    fun typoFindsCloseNamesOnly() {
        assertEquals(setOf(lisanne.rowId, family.rowId), score("lisane").keys)
        assertEquals(setOf(lisanne.rowId, family.rowId), score("lisnane").keys)
    }

    @Test
    fun moreMatchingTokensScoreHigher() {
        val scores = score("familie", "lisanne")

        assertTrue(scores.getValue(family.rowId) > scores.getValue(lisanne.rowId))
    }

    @Test
    fun unrelatedNamesAreAbsent() {
        assertNull(score("lisanne")[other.rowId])
        assertTrue(VaultNameRelevance.score(emptyList(), listOf("lisanne")).isEmpty())
    }
}
