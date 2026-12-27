package com.eskerra.go.core.board

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BoardNoteColorTest {

    @Test
    fun readsAKnownColorIgnoringCaseAndSpace() {
        assertEquals(BoardNoteColor.SAGE, BoardNoteColor.parse("---\ncolor: sage\n---\n# A"))
        assertEquals(BoardNoteColor.SKY, BoardNoteColor.parse("---\ncolor: \" Sky \"\n---\n"))
    }

    @Test
    fun everythingElseHasNoColor() {
        listOf(
            "# No frontmatter\ncolor: sage",
            "---\ntitle: x\n---\n",
            "---\ncolor: teal\n---\n",
            "---\ncolor: 3\n---\n",
            "---\ncolor: [sage]\n---\n",
            "---\ncolor: sage\ncolor: sky\n---\n",
            "---\ncolor: sage\n# never closed",
            "---\ncolor: : sage\n---\n"
        ).forEach { assertNull(it, BoardNoteColor.parse(it)) }
    }
}
