package com.eskerra.go.core.inbox

import org.junit.Assert.assertEquals
import org.junit.Test

class InboxNotePreviewTest {

    private fun preview(markdown: String) = InboxNotePreview.derive(markdown)

    @Test
    fun skipsFrontmatterAndTextBeforeTheTitle() {
        assertEquals(
            InboxNotePreview.Preview("Title", "Body text."),
            preview("---\r\n# comment\r\n---\r\nintro\r\n# Title #\r\n\r\nBody text.")
        )
    }

    @Test
    fun flattensBlockAndInlineSyntax() {
        val markdown = "- [ ] task\n> **quote**\n***\nsee [[Other]] and [a link](https://x.test)"

        assertEquals(
            InboxNotePreview.Preview(null, "task quote see Other and a link"),
            preview(markdown)
        )
    }

    @Test
    fun capsTheSnippet() {
        assertEquals(240, preview("# T\n" + "a".repeat(500)).snippet.length)
    }
}
