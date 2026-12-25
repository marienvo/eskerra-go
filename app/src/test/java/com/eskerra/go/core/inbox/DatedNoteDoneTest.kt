package com.eskerra.go.core.inbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DatedNoteDoneTest {

    private fun done(markdown: String) = DatedNoteDone.apply(markdown, "2026-10-29")

    @Test
    fun marksTheExistingTitleOnly() {
        assertEquals("a\r\n# Log \u2705\r\nbody", done("a\r\n# Log\r\nbody"))
    }

    @Test
    fun addsAMissingTitleBelowFrontmatter() {
        val front = "---\r\nk: v\r\n---"

        assertEquals(
            "$front\r\n# 2026-10-29 \u2705\r\n\r\nBody",
            done("$front\r\nBody")
        )
        assertEquals("$front\r\n# 2026-10-29 \u2705\r\n", done(front))
        assertEquals("# 2026-10-29 \u2705\n", done(""))
    }

    @Test
    fun leavesASetextTitleAlone() {
        assertNull(done("Journal\n=======\nBody"))
    }

    @Test
    fun keepsAByteOrderMarkFirst() {
        assertEquals("\uFEFF# T \u2705\n", DatedNoteDone.apply("\uFEFF# T\n", "s"))
        assertEquals(
            "\uFEFF---\na: 1\n---\n# s \u2705\n\nbody",
            DatedNoteDone.apply("\uFEFF---\na: 1\n---\nbody", "s")
        )
    }
}
