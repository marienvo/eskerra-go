package com.eskerra.go.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepLinkOpenRequestTest {

    @Test
    fun `cold start receives inbound link`() {
        val req = DeepLinkOpenRequest.initial(
            recreated = false,
            saved = null,
            intentUri = SAMPLE_URL,
            fromHistory = false
        )

        assertTrue(req.isPending)
        assertEquals(SAMPLE_URL, req.rawUri)
        assertEquals(1L, req.requestId)
    }

    @Test
    fun `recreation restores saved handled state instead of replaying launch intent`() {
        val saved = DeepLinkOpenRequest(
            rawUri = SAMPLE_URL,
            requestId = 3L,
            handled = true
        )

        val req = DeepLinkOpenRequest.initial(
            recreated = true,
            saved = saved,
            intentUri = SAMPLE_URL,
            fromHistory = false
        )

        assertFalse(req.isPending)
        assertEquals(3L, req.requestId)
        assertTrue(req.handled)
    }

    @Test
    fun `launch from recents ignores historical intent`() {
        val req = DeepLinkOpenRequest.initial(
            recreated = false,
            saved = null,
            intentUri = SAMPLE_URL,
            fromHistory = true
        )

        assertFalse(req.isPending)
        assertNull(req.rawUri)
    }

    @Test
    fun `warm intent supersedes previous request and blank intent does not clear pending`() {
        val first = DeepLinkOpenRequest().receive(SAMPLE_URL)
        val unchanged = first.receive(null)
        assertEquals(first, unchanged)

        val secondUrl = "https://eskerra.com/open/#v=3b7114f54c1912df&p=Inbox%2FOther.md"
        val second = first.receive(secondUrl)
        assertTrue(second.isPending)
        assertEquals(secondUrl, second.rawUri)
        assertEquals(first.requestId + 1L, second.requestId)

        // Marking an older request handled must not clear a newer one.
        val stillPending = second.markHandled(first.requestId)
        assertTrue(stillPending.isPending)

        val done = second.markHandled(second.requestId)
        assertFalse(done.isPending)
    }

    companion object {
        private const val SAMPLE_URL =
            "https://eskerra.com/open/#v=3b7114f54c1912df&p=General%2FPlan.md"
    }
}
