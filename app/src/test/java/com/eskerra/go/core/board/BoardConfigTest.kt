package com.eskerra.go.core.board

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardConfigTest {

    @Test
    fun readsTheOrderAsStems() {
        val order = BoardConfig.parse("""{"version":1,"customOrder":["b.md","A.MD","c"]}""")

        assertEquals(BoardOrder(listOf("b", "A", "c")), order)
    }

    @Test
    fun anEmptyMarkerIsValidAndHasNoOrder() {
        assertEquals(BoardOrder(), BoardConfig.parse(""))
        assertEquals(BoardOrder(), BoardConfig.parse(" \n"))
        assertFalse(BoardConfig.parse("").isUnreadable)
    }

    @Test
    fun anythingElseIsUnreadable() {
        listOf(
            "not json",
            "[]",
            """{"customOrder":[]}""",
            """{"version":2,"customOrder":[]}""",
            """{"version":"1","customOrder":[]}""",
            """{"version":1}""",
            """{"version":1,"customOrder":["a.md",3]}"""
        ).forEach { assertTrue(it, BoardConfig.parse(it).isUnreadable) }
    }

    @Test
    fun arrangeSkipsStaleAndRepeatedNamesAndAppendsTheRest() {
        val arranged = BoardConfig.arrange(
            items = listOf("zeta", "alpha", "Beta", "last"),
            stems = listOf("last", "gone", "alpha", "last"),
            stemOf = { it }
        )

        assertEquals(listOf("last", "alpha", "Beta", "zeta"), arranged)
    }
}
