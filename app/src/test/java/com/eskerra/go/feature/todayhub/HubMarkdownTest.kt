package com.eskerra.go.feature.todayhub

import com.eskerra.go.core.markdown.prepareVaultMarkdown
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class HubMarkdownTest {
    private suspend fun parse(markdown: String) = prepareVaultMarkdown(markdown)

    @Test
    fun sameTextParsedAgain_isEqual() = runTest {
        assertEquals(HubMarkdown.of("- a", ::parse), HubMarkdown.of("- a", ::parse))
        assertNotEquals(HubMarkdown.of("- a", ::parse), HubMarkdown.of("- b", ::parse))
    }

    @Test
    fun holdsItsBlocks_andBlankTextHasNone() = runTest {
        assertTrue(HubMarkdown.of("text", ::parse).blocks.isNotEmpty())
        assertSame(HubMarkdown.EMPTY, HubMarkdown.of(" \n", ::parse))
    }
}
