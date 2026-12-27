package com.eskerra.go.app

import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteRouteCodecTest {

    /** Decoded once as a URI path, which is what Navigation does with a route. */
    private fun decodedOnce(encoded: String): String = URI("x:/$encoded").path.removePrefix("/")

    @Test
    fun anyNameIsOneSegmentThatDecodesOnceToItself() {
        listOf(
            "Inbox/First.md",
            "Inbox/My Note.md",
            "Notes/v1.0 (draft).md",
            "Projects/foo+bar.md",
            "Projects/50% off.md",
            "Projects/a%2Fb.md",
            "../secret.md",
            ""
        ).forEach { value ->
            val encoded = NoteRouteCodec.encode(value)
            assertTrue(encoded, encoded.none { it in "/?#+ " })
            assertEquals(value, decodedOnce(encoded))
        }
    }
}
